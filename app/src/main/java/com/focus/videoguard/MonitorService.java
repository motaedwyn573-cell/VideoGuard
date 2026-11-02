package com.focus.videoguard;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Set;

public class MonitorService extends Service {
    private static final String MONITOR_CHANNEL = "video_guard_monitor";
    private static final String ALERT_CHANNEL = "video_guard_alerts";
    private static final int ONGOING_ID = 1101;
    private static final int ALERT_ID = 1102;
    private static final long FIVE_MINUTES = 300_000L;
    private static final long GRACE_PERIOD = 30_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private NotificationManager notifications;
    private UsageTracker tracker;
    private WindowManager windows;
    private View overlayView;
    private boolean active = false;
    private long lastElapsed, inactiveSince, snoozeUntil, lastStatusUpdate;
    private int sessionBucket, dayBucket;
    private boolean warnedSession;

    private final Runnable loop = new Runnable() {
        @Override public void run() {
            if (!active) return;
            sample();
            handler.postDelayed(this, 5000L);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        notifications = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        tracker = new UsageTracker(this);
        windows = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        NotificationChannel monitor = new NotificationChannel(MONITOR_CHANNEL,
                "监督运行状态", NotificationManager.IMPORTANCE_LOW);
        monitor.setDescription("显示监督服务持续运行的状态");
        monitor.setSound(null, null);
        notifications.createNotificationChannel(monitor);
        NotificationChannel alerts = new NotificationChannel(ALERT_CHANNEL,
                "超时与休息提醒", NotificationManager.IMPORTANCE_HIGH);
        alerts.setDescription("连续观看与每日限额提醒");
        alerts.enableVibration(true);
        notifications.createNotificationChannel(alerts);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? Config.ACTION_START : intent.getAction();
        if (Config.ACTION_STOP.equals(action)) {
            stopMonitoring();
            return START_NOT_STICKY;
        }
        if (Config.ACTION_SNOOZE.equals(action)) {
            snooze();
            return START_STICKY;
        }
        if (Config.ACTION_HOME.equals(action)) {
            goHome();
            return START_STICKY;
        }
        if (!Config.usageGranted(this)) {
            stopMonitoring();
            return START_NOT_STICKY;
        }
        if (!active) {
            // Starting a new monitoring session must not carry stale session time.
            Config.prefs(this).edit().putLong("session_ms", 0).apply();
            active = true;
            sessionBucket = 0;
            dayBucket = 0;
            warnedSession = false;
            snoozeUntil = 0;
            lastElapsed = SystemClock.elapsedRealtime();
            inactiveSince = 0;
            try {
                if (Build.VERSION.SDK_INT >= 34) {
                    startForeground(ONGOING_ID, statusNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
                } else {
                    startForeground(ONGOING_ID, statusNotification());
                }
            } catch (Exception e) {
                stopMonitoring();
                return START_NOT_STICKY;
            }
            handler.removeCallbacks(loop);
            handler.post(loop);
        }
        return START_STICKY;
    }

    private Notification statusNotification() {
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent open = PendingIntent.getActivity(this, 0, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, MonitorService.class).setAction(Config.ACTION_STOP);
        PendingIntent stopAction = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, MONITOR_CHANNEL)
                .setContentTitle("刷视频监督进行中")
                .setContentText("今日 " + Config.fmt(Config.todayMs(this)) + " · 连续 " + Config.fmt(Config.sessionMs(this)))
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentIntent(open)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "停止监督", stopAction)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }

    private void sample() {
        long elapsed = SystemClock.elapsedRealtime();
        long delta = Math.max(0L, Math.min(10_000L, elapsed - lastElapsed));
        lastElapsed = elapsed;
        SharedPreferences p = Config.prefs(this);
        String day = Config.today();
        String priorDay = p.getString("date", "");
        long total = day.equals(priorDay) ? p.getLong("today_ms", 0) : 0;
        long session = day.equals(priorDay) ? p.getLong("session_ms", 0) : 0;
        if (!day.equals(priorDay)) {
            sessionBucket = 0;
            dayBucket = 0;
            warnedSession = false;
            inactiveSince = 0;
        }

        PowerManager power = (PowerManager) getSystemService(Context.POWER_SERVICE);
        KeyguardManager keyguard = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        boolean unlockedAndOn = power != null && power.isInteractive()
                && keyguard != null && !keyguard.isKeyguardLocked();
        String foreground = Config.usageGranted(this) ? tracker.foregroundPackage() : null;
        Set<String> targets = Config.targets(this);
        boolean watching = unlockedAndOn && foreground != null && targets.contains(foreground);
        if (watching && overlayView == null) {
            total += delta;
            session += delta;
            inactiveSince = 0;
        } else {
            if (inactiveSince == 0) inactiveSince = elapsed;
            if (elapsed - inactiveSince > GRACE_PERIOD) {
                session = 0;
                warnedSession = false;
                sessionBucket = 0;
            }
        }
        p.edit().putString("date", day).putLong("today_ms", total)
                .putLong("session_ms", session).putBoolean("running", true)
                .putLong("heartbeat", System.currentTimeMillis()).apply();

        // A snooze only defers interruptions. Time continues being counted.
        if (watching && overlayView == null && snoozeUntil != 0 && elapsed >= snoozeUntil) {
            snoozeUntil = 0;
            if (total >= Config.dailyMinutes(this) * 60_000L ||
                    session >= Config.sessionMinutes(this) * 60_000L) {
                long dayLimit = Config.dailyMinutes(this) * 60_000L;
                long sessionLimit = Config.sessionMinutes(this) * 60_000L;
                dayBucket = Math.max(dayBucket, total < dayLimit ? 0 :
                        (int)(1 + (total - dayLimit) / FIVE_MINUTES));
                sessionBucket = Math.max(sessionBucket, session < sessionLimit ? 0 :
                        (int)(1 + (session - sessionLimit) / FIVE_MINUTES));
                alert("休息时间到了", "你刚才选择了再看5分钟。现在可以停下来休息一下。", true);
            }
        }
        if (watching && overlayView == null && snoozeUntil == 0) {
            long sessionLimit = Config.sessionMinutes(this) * 60_000L;
            long dayLimit = Config.dailyMinutes(this) * 60_000L;
            int nextDayBucket = total < dayLimit ? 0 : (int)(1 + (total - dayLimit) / FIVE_MINUTES);
            int nextSessionBucket = session < sessionLimit ? 0 : (int)(1 + (session - sessionLimit) / FIVE_MINUTES);
            if (nextDayBucket > dayBucket) {
                alert("今天的刷视频限额已达到", "今日累计 " + Config.fmt(total) + "，建议现在停止刷视频。", true);
            } else if (nextSessionBucket > sessionBucket) {
                alert("连续刷视频时间已到", "已经连续刷了 " + Config.fmt(session) + "，休息一会儿吧。", true);
            } else if (!warnedSession && session >= Math.max(60_000L, sessionLimit - 3 * 60_000L)) {
                warnedSession = true;
                alert("还有一点就到连续观看限额", "连续观看已达 " + Config.fmt(session) + "，准备收尾吧。", false);
            }
            dayBucket = Math.max(dayBucket, nextDayBucket);
            sessionBucket = Math.max(sessionBucket, nextSessionBucket);
        }
        if (elapsed - lastStatusUpdate >= 30_000L) {
            lastStatusUpdate = elapsed;
            notifications.notify(ONGOING_ID, statusNotification());
        }
    }

    private void alert(String title, String message, boolean strong) {
        if (strong) {
            TaskStore.Item task = TaskStore.nextUndone(this);
            if (task != null) {
                String first = task.steps.isEmpty() ? "打开任务卡片查看步骤" : task.steps.split("\\n", 2)[0];
                message += "\n现在可以做：" + task.title + "\n" + first;
            }
        }
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        open.putExtra("show_tasks", true);
        PendingIntent click = PendingIntent.getActivity(this, 2, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, ALERT_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(title).setContentText(message)
                .setStyle(new Notification.BigTextStyle().bigText(message))
                .setAutoCancel(true).setContentIntent(click)
                .setCategory(Notification.CATEGORY_REMINDER)
                .build();
        try { notifications.notify(ALERT_ID, n); } catch (SecurityException ignored) { }
        if (strong && Config.overlay(this) && Settings.canDrawOverlays(this)) {
            showOverlay(title, message);
        }
    }
    private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + .5f); }
    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }
    private TextView label(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        return t;
    }
    private Button actionButton(String s, int color, int textColor) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextColor(textColor);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setBackground(rounded(color, 12));
        b.setPadding(dp(10), dp(12), dp(10), dp(12));
        return b;
    }
    private void showOverlay(String title, String message) {
        if (windows == null || overlayView != null) return;
        LinearLayout mask = new LinearLayout(this);
        mask.setGravity(Gravity.CENTER);
        mask.setPadding(dp(24), dp(24), dp(24), dp(24));
        mask.setBackgroundColor(0xC9142032);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(23), dp(26), dp(23), dp(24));
        card.setBackground(rounded(Color.WHITE, 22));
        TextView icon = label("⏰", 36, 0xFF263C5D, false);
        card.addView(icon);
        TextView titleView = label(title, 22, 0xFF17263F, true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.topMargin = dp(12);
        card.addView(titleView, titleParams);
        TextView body = label(message + "\n\n把接下来的时间留给毕业论文或光储硬件学习。", 15, 0xFF586A80, false);
        body.setLineSpacing(dp(6), 1.1f);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(-1, -2);
        bodyParams.topMargin = dp(15);
        bodyParams.bottomMargin = dp(22);
        card.addView(body, bodyParams);
        Button leave = actionButton("退出，去休息", 0xFF306AE0, Color.WHITE);
        card.addView(leave, new LinearLayout.LayoutParams(-1, -2));
        leave.setOnClickListener(v -> goHome());
        Button tasks = actionButton("查看今天的任务", 0xFFD9E8FF, 0xFF174BA2);
        LinearLayout.LayoutParams taskParams = new LinearLayout.LayoutParams(-1, -2);
        taskParams.topMargin = dp(11);
        card.addView(tasks, taskParams);
        tasks.setOnClickListener(v -> openTasks());
        Button defer = actionButton("再看5分钟（继续计时）", 0xFFEDF1F7, 0xFF17263F);
        LinearLayout.LayoutParams deferParams = new LinearLayout.LayoutParams(-1, -2);
        deferParams.topMargin = dp(11);
        card.addView(defer, deferParams);
        defer.setOnClickListener(v -> snooze());
        mask.addView(card, new LinearLayout.LayoutParams(-1, -2));
        WindowManager.LayoutParams w = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                android.graphics.PixelFormat.TRANSLUCENT);
        w.gravity = Gravity.CENTER;
        try {
            windows.addView(mask, w);
            overlayView = mask;
        } catch (RuntimeException ignored) { overlayView = null; }
    }
    private void dismissOverlay() {
        if (overlayView != null && windows != null) {
            try { windows.removeView(overlayView); } catch (RuntimeException ignored) { }
            overlayView = null;
        }
    }
    private void snooze() {
        snoozeUntil = SystemClock.elapsedRealtime() + FIVE_MINUTES;
        dismissOverlay();
    }
    private void openTasks() {
        dismissOverlay();
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        i.putExtra("show_tasks", true);
        try { startActivity(i); } catch (RuntimeException ignored) { }
    }
    private void goHome() {
        dismissOverlay();
        try {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(home);
        } catch (RuntimeException ignored) { }
    }
    private void stopMonitoring() {
        active = false;
        handler.removeCallbacks(loop);
        dismissOverlay();
        Config.prefs(this).edit().putBoolean("running", false).apply();
        try { stopForeground(STOP_FOREGROUND_REMOVE); } catch (RuntimeException ignored) { }
        stopSelf();
    }
    @Override public void onDestroy() {
        active = false;
        handler.removeCallbacks(loop);
        dismissOverlay();
        Config.prefs(this).edit().putBoolean("running", false).apply();
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
