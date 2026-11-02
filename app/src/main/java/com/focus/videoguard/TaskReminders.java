package com.focus.videoguard;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import java.util.Calendar;
import java.util.List;

/** Inexact daily alarms. They can be delayed by Android power policies. */
public final class TaskReminders {
    private static final String CHANNEL = "video_guard_tasks_v11";
    private static final int ALARM_REQUEST = 3014;
    private static final int NOTIFICATION_ID = 3112;
    private TaskReminders() {}

    private static PendingIntent alarmIntent(Context c) {
        Intent intent = new Intent(c, TaskReminderReceiver.class).setAction("com.focus.videoguard.TASK_ALARM");
        return PendingIntent.getBroadcast(c, ALARM_REQUEST, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    public static void scheduleNext(Context c) {
        AlarmManager manager = (AlarmManager)c.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) return;
        PendingIntent alarm = alarmIntent(c);
        manager.cancel(alarm);
        List<TaskStore.Item> all = TaskStore.load(c);
        Calendar now = Calendar.getInstance();
        String today = Config.today();
        long earliest = Long.MAX_VALUE;
        for (TaskStore.Item item : all) {
            if (!item.reminder || (!item.daily && item.doneOnce)) continue;
            Calendar when = Calendar.getInstance();
            when.set(Calendar.HOUR_OF_DAY, item.hour);
            when.set(Calendar.MINUTE, item.minute);
            when.set(Calendar.SECOND, 0);
            when.set(Calendar.MILLISECOND, 0);
            if (!when.after(now) || today.equals(item.lastReminderDate) || item.completed(today)) when.add(Calendar.DATE, 1);
            earliest = Math.min(earliest, when.getTimeInMillis());
        }
        if (earliest != Long.MAX_VALUE) {
            Config.prefs(c).edit().putLong("task_next_alarm", earliest).apply();
            // setAndAllowWhileIdle is intentionally inexact; no exact-alarm special access.
            try { manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, earliest, alarm); }
            catch (SecurityException ignored) { }
        }
    }
    public static void onAlarm(Context c) {
        String today = Config.today();
        Calendar now = Calendar.getInstance();
        long expected = Config.prefs(c).getLong("task_next_alarm", 0);
        List<TaskStore.Item> all = TaskStore.load(c);
        int count = 0;
        String first = "";
        String guide = "";
        for (TaskStore.Item item : all) {
            if (!item.reminder || item.completed(today) || today.equals(item.lastReminderDate)) continue;
            Calendar scheduled = Calendar.getInstance();
            scheduled.set(Calendar.HOUR_OF_DAY, item.hour);
            scheduled.set(Calendar.MINUTE, item.minute);
            scheduled.set(Calendar.SECOND, 0);
            scheduled.set(Calendar.MILLISECOND, 0);
            if (scheduled.getTimeInMillis() <= now.getTimeInMillis()
                    && (expected == 0 || scheduled.getTimeInMillis() >= expected - 60_000L)) {
                count++;
                if (first.isEmpty()) {
                    first = item.title;
                    guide = item.steps.isEmpty() ? "" : item.steps.split("\\n", 2)[0];
                }
                item.lastReminderDate = today;
            }
        }
        if (count > 0) {
            // Persist the sent date so timezone changes / duplicate broadcasts do not spam.
            TaskStore.save(c, all);
            String text = (count == 1 ? first : "待办 " + count + " 项，先从这件事开始：" + first)
                    + (guide.isEmpty() ? "" : "\n第一步：" + guide);
            showNotification(c, "到计划时间了 · " + count + " 项任务", text);
        } else {
            scheduleNext(c);
        }
    }
    private static void showNotification(Context c, String title, String text) {
        NotificationManager manager = (NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL, "学习和论文任务提醒", NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("独立于刷视频监督的每日任务提醒");
        manager.createNotificationChannel(channel);
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        Intent intent = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent open = PendingIntent.getActivity(c, 23, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(title).setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setContentIntent(open).setAutoCancel(true).build();
        try { manager.notify(NOTIFICATION_ID, n); } catch (SecurityException ignored) { }
    }
}
