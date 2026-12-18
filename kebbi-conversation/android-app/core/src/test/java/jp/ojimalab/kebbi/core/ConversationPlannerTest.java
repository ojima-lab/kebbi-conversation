package jp.ojimalab.kebbi.core;

import static org.junit.Assert.*;
import static jp.ojimalab.kebbi.core.ConversationPlanner.*;
import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import jp.ojimalab.kebbi.core.SelectionOptions.Candidate;
import org.junit.Test;

public class ConversationPlannerTest {
  private final List<JsonObject> requests = new ArrayList<>();
  private final Queue<JsonObject> outputs = new ArrayDeque<>();
  private final ConversationPlanner planner = new ConversationPlanner(request -> {
    requests.add(request);
    return outputs.remove();
  }, "motion-model");
  private final List<Candidate> motions = Arrays.asList(
      new Candidate("wave", "say hello", Arrays.asList("greet")),
      new Candidate("dance1", "dance", Arrays.asList("dance")),
      new Candidate("dance2", "spin", Arrays.asList("dance")));
  private final SelectionOptions expanded = new SelectionOptions("category", "expanded",
      Arrays.asList("none", "greet", "dance"), motions, SelectionOptions.REPLY_MODELS.get(2));

  private static JsonObject response(String language, String... sentences) {
    return object("language", language, "sentences", sentences);
  }

  private JsonObject input(int request) {
    JsonArray messages = requests.get(request).getAsJsonArray("messages");
    return JsonParser.parseString(messages.get(messages.size() - 1).getAsJsonObject()
        .get("content").getAsString()).getAsJsonObject();
  }

  @Test public void categoryPassUsesOnlySpeechAndIdPassIsScopedToEachSentence() throws Exception {
    outputs.add(response("ja", "こんにちは！踊ろうね。"));
    outputs.add(object("sentence_0", "greet", "sentence_1", "dance"));
    outputs.add(object("sentence_0", 0, "sentence_1", 1));
    Reply reply = planner.plan("今の入力", "ja", expanded,
        Arrays.asList(message("user", "前の入力"), message("assistant", "前の応答")));
    assertEquals(3, requests.size());
    assertEquals(4, requests.get(0).getAsJsonArray("messages").size());
    assertEquals("low", requests.get(0).get("reasoning_effort").getAsString());
    assertEquals(expanded.replyModel, requests.get(0).get("model").getAsString());
    for (JsonObject request : requests) {
      assertFalse(request.get("store").getAsBoolean());
      JsonObject schema = request.getAsJsonObject("response_format").getAsJsonObject("json_schema")
          .getAsJsonObject("schema");
      assertEquals(schema.getAsJsonObject("properties").size(), schema.getAsJsonArray("required").size());
    }
    for (JsonObject request : requests.subList(1, 3)) {
      assertFalse(request.toString().contains("前の入力"));
      assertFalse(request.toString().contains("今の入力"));
      assertEquals("motion-model", request.get("model").getAsString());
    }
    assertFalse(input(2).getAsJsonObject("sentence_0").toString().contains("dance1"));
    assertEquals("wave", reply.sentences.get(0).motionId);
    assertEquals("dance2", reply.sentences.get(1).motionId);
    assertEquals(Gesture.dance, reply.sentences.get(1).gesture);
    assertEquals("こんにちは！踊ろうね。", reply.speech);
    assertEquals("llm", reply.generation.get("motion_id_selection"));
    assertTrue(reply.generation.containsKey("category_selection_ms"));
    assertTrue(reply.generation.containsKey("id_selection_ms"));
  }

  @Test public void directModeOffersFullCatalogOnceAndAllowsNoMotion() throws Exception {
    outputs.add(response("en", "It's 1.5. Hello!"));
    outputs.add(object("sentence_0", 2, "sentence_1", null));
    Reply reply = planner.plan("hi", "en", new SelectionOptions("direct", "basic",
        Arrays.asList("none"), motions, SelectionOptions.REPLY_MODELS.get(0)), Collections.emptyList());
    assertEquals(2, requests.size());
    assertEquals(3, input(1).getAsJsonArray("available_motions").size());
    assertEquals("It's 1.5.", reply.sentences.get(0).speech);
    assertEquals("dance2", reply.sentences.get(0).motionId);
    assertEquals(Gesture.none, reply.sentences.get(0).gesture);
    assertNull(reply.sentences.get(1).motionId);
  }

  @Test public void speechOnlyMakesOneRequest() throws Exception {
    outputs.add(response("en", "Welcome!"));
    Reply reply = planner.plan("hi", "en", new SelectionOptions("category", "basic",
        Arrays.asList("none"), Collections.emptyList(), expanded.replyModel), Collections.emptyList());
    assertEquals(1, requests.size());
    assertNull(reply.motionId);
    assertEquals(Gesture.none, reply.gesture);
  }

  @Test public void invalidOutputNeverProducesAPlan() {
    for (JsonObject invalid : Arrays.asList(response("en", "wrong"), response("ja", ""),
        response("ja", "1。2。3。4。5。6。7。"), response("ja", new String(new char[401]).replace('\0','x')),
        object("language", "ja", "sentences", Arrays.asList(12)))) {
      outputs.add(invalid);
      assertThrows(IllegalArgumentException.class,
          () -> planner.plan("test", "ja", expanded, Collections.emptyList()));
    }
    outputs.add(response("ja", "はい。"));
    outputs.add(object("sentence_0", "praise"));
    assertThrows(IllegalArgumentException.class,
        () -> planner.plan("test", "ja", expanded, Collections.emptyList()));
    for (Object choice : Arrays.asList(-1, 1, "0", 0.5, true, "dance2")) {
      outputs.add(response("ja", "はい。"));
      outputs.add(object("sentence_0", "greet"));
      outputs.add(object("sentence_0", choice));
      assertThrows(IllegalArgumentException.class,
          () -> planner.plan("test", "ja", expanded, Collections.emptyList()));
    }
  }

  @Test public void validationAndWireResponseLimits() throws Exception {
    assertEquals("https://example.org/v1/chat/completions", ChatCompletionsClient.endpoint("https://example.org/v1/"));
    for (String url : Arrays.asList("http://localhost", "https://user@example.org", "https://example.org?key=x",
        "https://example.org#test", "example.org", "https://example.org:65536"))
      assertThrows(IllegalArgumentException.class, () -> LocalConversationService.validate(url, "key", "model"));
    for (String key : Arrays.asList("", "bad\nkey"))
      assertThrows(IllegalArgumentException.class,
          () -> LocalConversationService.validate("https://example.org", key, "model"));
    JsonObject content = response("ja", "はい！");
    JsonObject envelope = object("choices", Arrays.asList(object("finish_reason", "stop",
        "message", message("assistant", content.toString()))));
    assertEquals(content, ChatCompletionsClient.read(new ByteArrayInputStream(
        envelope.toString().getBytes(StandardCharsets.UTF_8))));
    assertThrows(IOException.class, () -> ChatCompletionsClient.read(new ByteArrayInputStream(new byte[131073])));
  }
}
