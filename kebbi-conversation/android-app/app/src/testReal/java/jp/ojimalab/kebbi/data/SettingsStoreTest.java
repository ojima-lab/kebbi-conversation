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
  public void localByDefaultAndNeverReusesLegacyCredentials() {
    SettingsStore settings = new SettingsStore(RuntimeEnvironment.getApplication());
    assertEquals(false, settings.connection().live);

    settings.preferences().edit().putString("url", "https://example.org")
        .putString("token", "saved-token").commit();
    SettingsStore restored = new SettingsStore(RuntimeEnvironment.getApplication());
    assertEquals(SettingsStore.DEFAULT_URL, restored.connection().url);
    assertEquals(false, restored.connection().live);
  }
}
