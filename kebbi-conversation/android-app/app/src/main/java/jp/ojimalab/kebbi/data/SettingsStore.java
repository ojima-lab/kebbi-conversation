package jp.ojimalab.kebbi.data;

import android.content.Context;
import android.content.SharedPreferences;
import jp.ojimalab.kebbi.core.SelectionOptions;

/** Persists the settings used by the existing app installations. */
public final class SettingsStore {
  public static final String DEFAULT_URL = "https://api.openai.com/v1";
  public static final String DEFAULT_MOTION_MODEL = SelectionOptions.REPLY_MODELS.get(0);

  public static final class ConnectionSettings {
    public final String url, motionModel, language, mockFault;
    public final boolean live, motion, log, persist, content;

    public ConnectionSettings(boolean live, String url, String motionModel, String language, boolean motion,
        boolean log, boolean persist, boolean content, String mockFault) {
      this.url = url;
      this.live = live;
      this.motionModel = motionModel;
      this.language = language;
      this.motion = motion;
      this.log = log;
      this.persist = persist;
      this.content = content;
      this.mockFault = mockFault;
    }
  }

  private final SharedPreferences prefs;

  public SettingsStore(Context context) {
    prefs = context.getSharedPreferences("kebbi", Context.MODE_PRIVATE);
  }

  public ConnectionSettings connection() {
    return new ConnectionSettings(prefs.getBoolean("llm_live", false),
        prefs.getString("llm_url", DEFAULT_URL), prefs.getString("motion_model", DEFAULT_MOTION_MODEL),
        language(),
        prefs.getBoolean("motion", true), prefs.getBoolean("log", true),
        prefs.getBoolean("persist", false), prefs.getBoolean("content", false),
        prefs.getString("mock_fault", "none"));
  }

  public void saveConnection(ConnectionSettings settings) {
    prefs.edit().putBoolean("llm_live", settings.live).putString("llm_url", settings.url)
        .putString("motion_model", settings.motionModel)
        .putString("language", settings.language).putBoolean("motion", settings.motion)
        .putBoolean("log", settings.log).putBoolean("persist", settings.persist)
        .putBoolean("content", settings.content).putString("mock_fault", settings.mockFault).apply();
  }

  public void setLanguage(String language) {
    prefs.edit().putString("language", language).apply();
  }

  public String language() {
    return "ja".equals(prefs.getString("language", "en")) ? "ja" : "en";
  }

  public int experiment() {
    int value = prefs.getInt("experiment", 0);
    return value >= 0 && value <= 2 ? value : 0;
  }

  public void setExperiment(int index) {
    prefs.edit().putInt("experiment", index).apply();
  }

  public String replyModel() {
    String defaultModel = SelectionOptions.REPLY_MODELS.get(0);
    String value = prefs.getString("reply_model", defaultModel);
    return SelectionOptions.REPLY_MODELS.contains(value) ? value : defaultModel;
  }

  public void setReplyModel(String model) {
    prefs.edit().putString("reply_model", model).apply();
  }

  SharedPreferences preferences() {
    return prefs;
  }
}
