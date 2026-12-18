package jp.ojimalab.kebbi.core;

import com.google.gson.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CancellationException;
import javax.net.ssl.HttpsURLConnection;

/** One turn's HTTPS transport. Never return response bodies or transport messages as UI errors. */
final class ChatCompletionsClient implements ConversationPlanner.Completions {
  private final String endpoint, key;
  private volatile HttpsURLConnection active;
  private volatile boolean cancelled;

  ChatCompletionsClient(String baseUrl, String key) {
    this.endpoint = endpoint(baseUrl);
    this.key = key;
  }

  static String endpoint(String baseUrl) {
    URI uri = URI.create(baseUrl);
    if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
        || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
        || uri.getPort() == 0 || uri.getPort() > 65535)
      throw new IllegalArgumentException("invalid_llm_url");
    return baseUrl.replaceAll("/+$", "") + "/chat/completions";
  }

  @Override public void cancel() {
    cancelled = true;
    HttpsURLConnection connection = active;
    if (connection != null) new Thread(connection::disconnect, "kebbi-disconnect").start();
  }

  @Override public JsonObject complete(JsonObject payload) throws IOException {
    if (cancelled) throw new CancellationException();
    HttpsURLConnection connection = (HttpsURLConnection) new URL(endpoint).openConnection();
    active = connection;
    try {
      if (cancelled) throw new CancellationException();
      connection.setConnectTimeout(5000);
      connection.setReadTimeout(20000);
      connection.setUseCaches(false);
      connection.setInstanceFollowRedirects(false);
      connection.setRequestMethod("POST");
      connection.setRequestProperty("Authorization", "Bearer " + key);
      connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
      connection.setDoOutput(true);
      byte[] data = payload.toString().getBytes(StandardCharsets.UTF_8);
      connection.setFixedLengthStreamingMode(data.length);
      try (OutputStream out = connection.getOutputStream()) {
        out.write(data);
      }
      int status = connection.getResponseCode();
      if (status != 200) throw new HttpError(status);
      try (InputStream in = connection.getInputStream()) {
        return read(in);
      }
    } finally {
      active = null;
      connection.disconnect();
    }
  }

  static final class HttpError extends IOException {
    final int status;
    HttpError(int status) { this.status = status; }
  }

  static JsonObject read(InputStream input) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    byte[] buffer = new byte[4096];
    int count;
    while ((count = input.read(buffer)) != -1) {
      if (bytes.size() + count > 128 * 1024) throw new IOException();
      bytes.write(buffer, 0, count);
    }
    JsonObject choice = JsonParser.parseString(bytes.toString("UTF-8")).getAsJsonObject()
        .getAsJsonArray("choices").get(0).getAsJsonObject();
    if (!"stop".equals(choice.get("finish_reason").getAsString()))
      throw new IllegalArgumentException("incomplete_reply");
    JsonElement content = choice.getAsJsonObject("message").get("content");
    if (!content.isJsonPrimitive() || !content.getAsJsonPrimitive().isString())
      throw new IllegalArgumentException("invalid_content");
    return JsonParser.parseString(content.getAsString()).getAsJsonObject();
  }
}
