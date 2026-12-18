package jp.ojimalab.kebbi.ui.view;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.AlertDialog;
import android.net.Uri;
import android.widget.CheckBox;
import java.io.File;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import org.robolectric.shadows.ShadowAlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import androidx.lifecycle.ViewModelProvider;
import java.time.Duration;
import java.util.Collections;
import jp.ojimalab.kebbi.core.MotionRegistry;
import jp.ojimalab.kebbi.data.MotionStore;
import jp.ojimalab.kebbi.core.SelectionOptions;
import jp.ojimalab.kebbi.data.SettingsStore;
import jp.ojimalab.kebbi.ui.viewmodel.ConversationViewModel;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@LooperMode(LooperMode.Mode.PAUSED)
public class ConversationActivityTest {
  private Application app;
  private SharedPreferences prefs;

  @Before
  public void setup() {
    app = RuntimeEnvironment.getApplication();
    prefs = app.getSharedPreferences("kebbi", Context.MODE_PRIVATE);
    prefs.edit().clear().putString("url", "http://127.0.0.1:1").commit();
  }

  @Test
  public void newMockInstallationDoesNotNeedAnEmulatorHost() {
    prefs.edit().remove("url").commit();
    assertFalse(new SettingsStore(app).connection().live);
  }

  @Test
  public void existingLauncherAndStoredSettingsReachTheConversationScreen() throws Exception {
    assertEquals(ConversationActivity.class.getName(), app.getPackageManager().getActivityInfo(
        new ComponentName(app, "jp.ojimalab.kebbi.MainActivity"), 0).targetActivity);
    prefs.edit().putString("language", "ja").putInt("experiment", 1)
        .putString("reply_model", SelectionOptions.REPLY_MODELS.get(2)).commit();
    try (ActivityController<ConversationActivity> lifecycle =
        Robolectric.buildActivity(ConversationActivity.class).setup()) {
      ConversationActivity activity = lifecycle.get();
      ConversationViewModel model = new ViewModelProvider(activity).get(ConversationViewModel.class);
      assertEquals(1, model.screen().getValue().languageIndex);
      assertEquals(1, model.screen().getValue().experimentIndex);
      Spinner modelPicker = activity.findViewById(1010);
      assertEquals(2, modelPicker.getSelectedItemPosition());
      assertTrue(activity.findViewById(1003).isEnabled());
    }
  }

  @Test
  public void mockSpeechAndGestureUpdateTheScreenAndTimingExport() {
    try (ActivityController<ConversationActivity> lifecycle =
        Robolectric.buildActivity(ConversationActivity.class).setup()) {
      ConversationActivity activity = lifecycle.get();
      EditText input = activity.findViewById(1002);
      input.setText("こんにちは");
      Button play = findButton(activity.findViewById(android.R.id.content), "TTS + ジェスチャー");
      assertNotNull(play);
      play.performClick();
      assertTrue(text(activity, 1007).contains("SPEAKING"));
      assertTrue(text(activity, 1005).contains("こんにちは"));
      assertTrue(text(activity, 1006).contains("mock_wave"));

      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
      assertTrue(text(activity, 1007).contains("IDLE"));
      assertTrue(text(activity, 1008).contains("completed"));
      ConversationViewModel model = new ViewModelProvider(activity).get(ConversationViewModel.class);
      String csv = model.latencyCsv();
      assertTrue(csv.contains("completed"));
      assertTrue(csv.contains("mock_wave"));
      assertFalse(csv.contains("こんにちは"));
    }
  }

  @Test public void manualConversationNeedsNeitherServerNorApiKey() throws Exception {
    try (ActivityController<ConversationActivity> lifecycle =
        Robolectric.buildActivity(ConversationActivity.class).setup()) {
      ConversationActivity activity = lifecycle.get();
      ConversationViewModel model = new ViewModelProvider(activity).get(ConversationViewModel.class);
      assertTrue(model.screen().getValue().responseStatus.contains("モック"));
      ((EditText) activity.findViewById(1002)).setText("Hello");
      activity.findViewById(1003).performClick();
      for (int attempt = 0; attempt < 300 && text(activity, 1007).contains("PROCESSING"); attempt++) {
        Thread.sleep(10);
        shadowOf(Looper.getMainLooper()).idle();
      }
      assertTrue(text(activity, 1005), text(activity, 1005).contains("Hello!"));
      assertTrue(text(activity, 1006), text(activity, 1006).contains("mock_wave"));
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(8));
      assertTrue(text(activity, 1007).contains("IDLE"));
      assertTrue(model.latencyCsv().contains("completed"));
      assertTrue(model.latencyCsv().contains("\"mock\",\"mock\""));
    }
  }

  private SettingsStore.ConnectionSettings config(boolean live, String url) {
    return new SettingsStore.ConnectionSettings(live, url, SettingsStore.DEFAULT_MOTION_MODEL,
        "en", true, true, false, false, "none");
  }

  @Test public void llmKeyIsTransientAndBoundToOneEndpoint() {
    prefs.edit().putString("token", "old-token").commit();
    ConversationViewModel model = new ConversationViewModel(app);
    String url = SettingsStore.DEFAULT_URL;
    assertFalse(model.saveSettings(config(true, url), ""));
    assertTrue(model.saveSettings(config(true, url), "transient-key"));
    assertTrue(model.saveSettings(config(true, url), ""));
    assertFalse(model.saveSettings(config(true, "https://example.org"), ""));
    assertFalse(prefs.getAll().toString().contains("transient-key"));
    ConversationViewModel restarted = new ConversationViewModel(app);
    restarted.onStart();
    assertFalse(restarted.hasKey());
    assertTrue(restarted.screen().getValue().responseStatus.contains("設定待ち"));
    assertTrue(model.saveSettings(config(false, url), ""));
    assertFalse(model.hasKey());
    restarted.onStop();
    prefs.edit().clear().commit();
  }

  @Test public void invalidMappingDoesNotOverwriteExistingAssignments() {
    SettingsStore settings = new SettingsStore(app);
    MotionStore store = new MotionStore(app, settings);
    MotionRegistry original = store.load();
    String before = original.json();
    MotionRegistry invalid = MotionRegistry.parse(
        "{\"greet\":[\"mock_wave\",\"unknown\"]}");
    assertThrows(IllegalArgumentException.class,
        () -> store.installMapping(invalid, Collections.singleton("mock_wave"), original));
    assertEquals(before, original.json());
    assertEquals(before, store.load().json());
  }

  @Test public void settingsDialogCanEnableLiveModeWithoutPersistingTheKey() {
    try (ActivityController<ConversationActivity> lifecycle =
        Robolectric.buildActivity(ConversationActivity.class).setup()) {
      ConversationActivity activity = lifecycle.get();
      findButton(activity.findViewById(android.R.id.content), "設定").performClick();
      shadowOf(Looper.getMainLooper()).idle();
      AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
      View root = dialog.findViewById(android.R.id.content);
      CheckBox live = (CheckBox) findButton(root, "外部LLMを使う（オフでアプリ内モック）");
      assertFalse(live.isChecked());
      live.performClick();
      EditText key = findKey(root);
      assertFalse(key.isSaveEnabled());
      key.setText("session-only");
      dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
      shadowOf(Looper.getMainLooper()).idle();
      assertFalse(dialog.isShowing());
      assertTrue(new SettingsStore(app).connection().live);
      assertFalse(prefs.getAll().toString().contains("session-only"));
      assertEquals("", key.getText().toString());
    }
  }

  private static EditText findKey(View root) {
    if (root instanceof EditText && "APIキー".contentEquals(((EditText) root).getHint()))
      return (EditText) root;
    if (root instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) root;
      for (int i = 0; i < group.getChildCount(); i++) {
        EditText key = findKey(group.getChildAt(i));
        if (key != null) return key;
      }
    }
    return null;
  }

  @Test public void classifierFileCanBeInstalledWithoutBackend() throws Exception {
    MotionStore store = new MotionStore(app, new SettingsStore(app));
    File file = new File(app.getCacheDir(), "motion-mapping.json");
    Files.write(file.toPath(), "{\"mapping\":{\"greet\":[\"mock_wave\"]}}".getBytes(StandardCharsets.UTF_8));
    MotionRegistry mapping = store.readMapping(Uri.fromFile(file));
    store.installMapping(mapping, Collections.singleton("mock_wave"), store.load());
    assertEquals(mapping.json(), store.load().json());
  }

  private static String text(ConversationActivity activity, int id) {
    return ((TextView) activity.findViewById(id)).getText().toString();
  }

  private static Button findButton(View root, String label) {
    if (root instanceof Button && label.contentEquals(((Button) root).getText())) return (Button) root;
    if (root instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) root;
      for (int i = 0; i < group.getChildCount(); i++) {
        Button found = findButton(group.getChildAt(i), label);
        if (found != null) return found;
      }
    }
    return null;
  }
}
