package local.arcfoxt1.navigation;

import android.content.Context;
import android.content.Intent;
import android.util.Log;

public final class ArcfoxGuidanceBridge {
    private static final String DESTINATION = "com.adayo.service.cluster";
    private static final String MESSAGE = "AUTONAVI_STANDARD_BROADCAST_SEND";
    private static final String TYPE = "KEY_TYPE";
    private static final String NAV_TYPE = "TYPE";
    private static final String STATE = "EXTRA_STATE";
    private static final int TURN_DETAILS = 10001;
    private static final int NAV_STATE = 10019;
    private static final int REAL_NAVIGATION = 0;
    private static final int NAV_STARTED = 8;
    private static final int NAV_ENDED = 9;
    private static boolean realRouteShown;

    private ArcfoxGuidanceBridge() {}

    public static synchronized void sendGuide(Context context, Intent original) {
        context.sendBroadcast(original);
        if (!MESSAGE.equals(original.getAction()) || original.getIntExtra(TYPE, -1) != TURN_DETAILS) {
            return;
        }
        try {
            if (original.getIntExtra(NAV_TYPE, -1) != REAL_NAVIGATION) {
                endRealRoute(context);
                return;
            }
            if (!realRouteShown) {
                context.sendBroadcast(lifecycle(NAV_STARTED));
                realRouteShown = true;
                Log.i("ArcfoxGuidance", "Real route started");
            }
            context.sendBroadcast(new Intent(original).setPackage(DESTINATION));
        } catch (RuntimeException error) {
            Log.w("ArcfoxGuidance", "Instrument guidance unavailable", error);
        }
    }

    public static synchronized void sendStop(Context context, Intent original) {
        context.sendBroadcast(original);
        try {
            endRealRoute(context);
        } catch (RuntimeException error) {
            Log.w("ArcfoxGuidance", "Could not send route end", error);
        }
    }

    private static void endRealRoute(Context context) {
        if (realRouteShown) {
            context.sendBroadcast(lifecycle(NAV_ENDED));
            realRouteShown = false;
            Log.i("ArcfoxGuidance", "Real route ended");
        }
    }

    private static Intent lifecycle(int state) {
        return new Intent(MESSAGE).setPackage(DESTINATION)
                .putExtra(TYPE, NAV_STATE).putExtra(STATE, state)
                .putExtra("EXTRA_IS_NAVI_LIFECYCLE", true);
    }
}
