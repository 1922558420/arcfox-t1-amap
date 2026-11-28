package local.arcfoxt1.amapshortcut;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;

public final class EnableActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Settings.canDrawOverlays(this)) {
            startForegroundService(new Intent(this, HomeShortcutService.class));
        }
        finish();
    }
}
