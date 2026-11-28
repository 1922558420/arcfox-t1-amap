package local.arcfoxt1.amapshortcut;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

public final class HomeShortcutService extends Service {
    private static final String HOME_PACKAGE = "com.adayo.app.launcher3";
    private static final String HOME_ACTIVITY = "com.adayo.launcher3.HomeActivity";
    private static final String MAP_PACKAGE = "com.autonavi.amapautp";
    private static final String MAP_ACTIVITY = "com.byd.automap.activity.MainActivity";
    private static final String CHANNEL = "home_shortcut";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager windows;
    private UsageStatsManager usage;
    private PowerManager power;
    private View button;
    private boolean homeVisible;
    private long lastQuery;
    private long hiddenUntil;

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (!Settings.canDrawOverlays(HomeShortcutService.this)) {
                stopSelf();
                return;
            }
            boolean interactive = power.isInteractive();
            if (interactive) {
                updateHomeState();
            }
            setButtonVisible(interactive && homeVisible && SystemClock.uptimeMillis() >= hiddenUntil);
            handler.postDelayed(this, interactive ? 800 : 3000);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        windows = getSystemService(WindowManager.class);
        usage = getSystemService(UsageStatsManager.class);
        power = getSystemService(PowerManager.class);
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(
                CHANNEL, "高德桌面入口", NotificationManager.IMPORTANCE_LOW));
        PendingIntent openMap = PendingIntent.getActivity(this, 0, mapIntent(), PendingIntent.FLAG_IMMUTABLE);
        Notification status = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_directions)
                .setContentTitle("高德桌面入口")
                .setContentText("点按打开高德车道级")
                .setContentIntent(openMap)
                .setShowWhen(false)
                .setOngoing(true)
                .build();
        startForeground(1, status);
        handler.post(refresh);
    }

    private void updateHomeState() {
        long now = System.currentTimeMillis();
        long from = lastQuery == 0 || now < lastQuery ? now - 15 * 60 * 1000 : lastQuery - 1000;
        UsageEvents events = usage.queryEvents(from, now + 1);
        lastQuery = now;
        if (events == null) {
            homeVisible = false;
            return;
        }
        UsageEvents.Event event = new UsageEvents.Event();
        while (events.hasNextEvent()) {
            events.getNextEvent(event);
            boolean isHome = HOME_PACKAGE.equals(event.getPackageName())
                    && HOME_ACTIVITY.equals(event.getClassName());
            if (event.getEventType() == UsageEvents.Event.ACTIVITY_RESUMED) {
                homeVisible = isHome;
            } else if (isHome && (event.getEventType() == UsageEvents.Event.ACTIVITY_PAUSED
                    || event.getEventType() == UsageEvents.Event.ACTIVITY_STOPPED)) {
                homeVisible = false;
            }
        }
    }

    private void setButtonVisible(boolean visible) {
        if (visible && button == null) {
            addButton();
        } else if (!visible && button != null) {
            windows.removeViewImmediate(button);
            button = null;
        }
    }

    private void addButton() {
        TextView shortcut = new TextView(this);
        shortcut.setText("➤  高德车道级");
        shortcut.setContentDescription("打开高德车道级");
        shortcut.setTextColor(Color.rgb(27, 65, 116));
        shortcut.setTextSize(25);
        shortcut.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        shortcut.setGravity(Gravity.CENTER);
        GradientDrawable base = new GradientDrawable();
        base.setColor(Color.argb(238, 249, 252, 255));
        base.setCornerRadius(21);
        shortcut.setBackground(new RippleDrawable(ColorStateList.valueOf(0x304c83ce), base, null));
        shortcut.setElevation(5);
        shortcut.setOnClickListener(view -> openMap());
        WindowManager.LayoutParams layout = new WindowManager.LayoutParams(
                210, 68, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        layout.gravity = Gravity.TOP | Gravity.LEFT;
        android.graphics.Point display = new android.graphics.Point();
        windows.getDefaultDisplay().getRealSize(display);
        layout.x = Math.round(display.x * 0.052f);
        layout.y = Math.round(display.y * 0.49f);
        layout.setTitle("AmapHomeShortcut");
        try {
            windows.addView(shortcut, layout);
            button = shortcut;
        } catch (WindowManager.BadTokenException denied) {
            stopSelf();
        }
    }

    private Intent mapIntent() {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(MAP_PACKAGE, MAP_ACTIVITY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    private void openMap() {
        updateHomeState();
        if (!homeVisible) {
            setButtonVisible(false);
            return;
        }
        hiddenUntil = SystemClock.uptimeMillis() + 2000;
        try {
            startActivity(mapIntent());
        } catch (ActivityNotFoundException missingApp) {
            Toast.makeText(this, "找不到高德车道级", Toast.LENGTH_SHORT).show();
        }
        setButtonVisible(false);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(refresh);
        setButtonVisible(false);
        super.onDestroy();
    }
}
