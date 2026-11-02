package com.focus.videoguard;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Keeps task reminders working even when video supervision is stopped. */
public final class TaskReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        String action = intent == null ? "" : intent.getAction();
        if ("com.focus.videoguard.TASK_ALARM".equals(action)) {
            TaskReminders.onAlarm(context);
        } else if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            TaskReminders.scheduleNext(context);
        }
    }
}
