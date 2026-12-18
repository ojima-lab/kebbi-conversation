package jp.ojimalab.kebbi.core;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import jp.ojimalab.kebbi.core.ConversationPlanner.Completions;
import jp.ojimalab.kebbi.core.RuntimePorts.*;

/** Owned by one controller. History, cancellation and result delivery run on its scheduler thread. */
public final class LocalConversationService implements Backend, AutoCloseable {
  private static final int HISTORY_TURNS = 6;
  private static final long EXPIRE_MS = 15 * 60_000L;
  private final List<JsonObject> history = new ArrayList<>();
  private final Scheduler scheduler;
  private final Supplier<Completions> clients;
  private final String motionModel;
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private String currentSession;
  private Job active;
  private Cancel expiry = () -> {};
  private long lastUpdate;

  public static LocalConversationService mock(Scheduler scheduler) {
    return new LocalConversationService(scheduler, null, "mock");
  }

  public static void validate(String url, String key, String motionModel) {
    ChatCompletionsClient.endpoint(url);
    if (!key.matches("[!-~]{1,4096}")) throw new IllegalArgumentException("invalid_key");
    if (!motionModel.matches("[A-Za-z0-9._-]{1,100}")) throw new IllegalArgumentException("invalid_model");
  }

  public static LocalConversationService live(Scheduler scheduler, String url, String key, String motionModel) {
    validate(url, key, motionModel);
    return new LocalConversationService(scheduler, () -> new ChatCompletionsClient(url, key), motionModel);
  }

  LocalConversationService(Scheduler scheduler, Supplier<Completions> clients, String motionModel) {
    this.scheduler = scheduler;
    this.clients = clients;
    this.motionModel = motionModel;
  }

  @Override public boolean isMock() { return clients == null; }

  private final class Job implements Cancel {
    final Completions client = isMock() ? null : clients.get();
    Future<?> future;

    @Override public void cancel() {
      if (active != this) return;
      active = null;
      future.cancel(true);
      if (client != null) client.cancel();
    }
  }

  @Override public Cancel respond(String session, String turn, String text, String language,
      List<String> gestures, Result result) {
    return respond(session, turn, text, language,
        new SelectionOptions("category", "basic", gestures, Collections.emptyList()), result);
  }

  @Override public Cancel respond(String session, String turn, String text, String language,
      SelectionOptions options, Result result) {
    if (active != null) active.cancel();
    if (!session.equals(currentSession) || scheduler.now() - lastUpdate >= EXPIRE_MS) clearHistory();
    currentSession = session;
    List<JsonObject> context = new ArrayList<>(history);
    Job job = new Job();
    active = job;
    job.future = worker.submit(() -> {
      Reply reply;
      try {
        reply = isMock() ? ConversationPlanner.mock(text, language, options)
            : new ConversationPlanner(job.client, motionModel).plan(text, language, options, context);
      } catch (IOException | RuntimeException error) {
        String code = errorCode(error);
        scheduler.execute(() -> {
          if (active != job) return;
          active = null;
          result.failure(code);
        });
        return;
      }
      scheduler.execute(() -> {
        if (active != job) return;
        active = null;
        if (!isMock()) {
          history.add(ConversationPlanner.message("user", text));
          history.add(ConversationPlanner.message("assistant", reply.speech));
          if (history.size() > 2 * HISTORY_TURNS) history.subList(0, 2).clear();
          lastUpdate = scheduler.now();
          expiry.cancel();
          expiry = scheduler.later(EXPIRE_MS, history::clear);
        }
        result.success(reply);
      });
    });
    return job;
  }

  private static String errorCode(Exception error) {
    if (error instanceof ChatCompletionsClient.HttpError)
      return "llm_http_" + ((ChatCompletionsClient.HttpError) error).status;
    if (error instanceof SocketTimeoutException) return "llm_timeout";
    return error instanceof IOException ? "llm_network_error" : "invalid_llm_response";
  }

  private void clearHistory() {
    expiry.cancel();
    history.clear();
  }

  @Override public void forget(String session) {
    if (!session.equals(currentSession)) return;
    if (active != null) active.cancel();
    currentSession = null;
    clearHistory();
  }

  @Override public void close() {
    if (active != null) active.cancel();
    clearHistory();
    worker.shutdownNow();
  }
}
