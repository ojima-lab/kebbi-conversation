package jp.ojimalab.kebbi.data;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SettingsStoreTest {
  @Test
  public void newInstallationUsesLocalhostAndExistingConnectionWinsOnUpgrade() {
    SettingsStore settings = new SettingsStore(RuntimeEnvironment.getApplication());
    assertEquals("http://127.0.0.1:8000", settings.connection().url);

    settings.preferences().edit().putString("url", "https://example.org")
        .putString("token", "saved-token").commit();
    SettingsStore restored = new SettingsStore(RuntimeEnvironment.getApplication());
    assertEquals("https://example.org", restored.connection().url);
    assertEquals("saved-token", restored.connection().token);
  }
}
