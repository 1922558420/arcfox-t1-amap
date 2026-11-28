package local.arcfoxt1.amapshortcut;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

public final class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (Settings.canDrawOverlays(context)) {
            context.startForegroundService(new Intent(context, HomeShortcutService.class));
        }
    }
}
