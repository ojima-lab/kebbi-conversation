package jp.ojimalab.kebbi.core;

import static org.junit.Assert.*;
import static jp.ojimalab.kebbi.core.ConversationPlanner.object;
import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import jp.ojimalab.kebbi.core.RuntimePorts.*;
import org.junit.*;

public class LocalConversationServiceTest implements Scheduler, Backend.Result {
  private final BlockingQueue<Runnable> callbacks = new LinkedBlockingQueue<>();
  private final List<JsonArray> contexts = new ArrayList<>();
  private final LocalConversationService service = new LocalConversationService(this, () -> payload -> {
    JsonArray messages = payload.getAsJsonArray("messages");
    contexts.add(messages);
    if (messages.toString().contains("network-failure")) throw new IOException("never disclose this");
    return object("language", "en", "sentences", Arrays.asList("Good!"));
  }, "test");
  private long time;
  private int successes;
  private String failure;

  @After public void close() { service.close(); }
  @Override public long now() { return time; }
  @Override public void execute(Runnable action) { callbacks.add(action); }
  @Override public Cancel later(long ms, Runnable action) { return () -> {}; }
  @Override public void success(Reply reply) { successes++; }
  @Override public void failure(String code) { failure = code; }

  private Cancel send(String text) {
    return service.respond("session", "turn", text, "en", Arrays.asList("none"), this);
  }

  private Runnable pending() throws Exception {
    Runnable action = callbacks.poll(3, TimeUnit.SECONDS);
    assertNotNull(action);
    return action;
  }

  @Test public void keepsSixSuccessfulTurnsOnlyAndExpiresHistory() throws Exception {
    for (int i = 0; i < 8; i++) {
      send("turn" + i);
      pending().run();
    }
    JsonArray last = contexts.get(7);
    assertEquals(14, last.size()); // system, six pairs, current input
    assertFalse(last.toString().contains("turn0"));
    assertEquals("turn1", last.get(1).getAsJsonObject().get("content").getAsString());
    assertEquals("assistant", last.get(2).getAsJsonObject().get("role").getAsString());
    time = 900000;
    send("fresh");
    pending().run();
    assertEquals(2, contexts.get(8).size());
    service.forget("session");
    send("restart");
    pending().run();
    assertEquals(2, contexts.get(9).size());
  }

  @Test public void lateResultsAndFailureNeverEnterHistory() throws Exception {
    Cancel cancel = send("cancelled");
    Runnable stale = pending();
    cancel.cancel();
    stale.run();
    send("forgotten");
    stale = pending();
    service.forget("session");
    stale.run();
    send("network-failure");
    pending().run();
    assertEquals("llm_network_error", failure);
    send("fresh");
    pending().run();
    assertEquals(2, contexts.get(3).size());
    assertEquals(1, successes);
  }
}
