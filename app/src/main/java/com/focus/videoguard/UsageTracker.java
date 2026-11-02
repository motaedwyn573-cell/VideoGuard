package com.focus.videoguard;

import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;

/** Uses foreground activity lifecycle events only; never reads view text or media. */
final class UsageTracker {
    private final UsageStatsManager manager;
    private long lastQueryWall = 0;
    private String foregroundPackage = null;

    UsageTracker(Context context) {
        manager = (UsageStatsManager) context.getSystemService(Context.USAGE_STATS_SERVICE);
    }

    String foregroundPackage() {
        if (manager == null) return null;
        long now = System.currentTimeMillis();
        // On the first pass, find an existing resumed activity. Later passes
        // use small overlapping incremental windows instead of re-reading all events.
        long since = lastQueryWall == 0 ? now - 12L * 3600_000L : lastQueryWall - 3000L;
        if (since > now) since = now - 3000L;
        UsageEvents events;
        try {
            events = manager.queryEvents(since, now + 1);
        } catch (SecurityException e) {
            foregroundPackage = null;
            return null;
        }
        if (events == null) return null;
        UsageEvents.Event event = new UsageEvents.Event();
        while (events.hasNextEvent()) {
            events.getNextEvent(event);
            int kind = event.getEventType();
            String p = event.getPackageName();
            if (p == null) continue;
            // Starting with Android 10, ACTIVITY_RESUMED and ACTIVITY_PAUSED
            // are the preferred names for the pre-29 move-to-foreground events.
            if (kind == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                foregroundPackage = p;
            } else if (kind == UsageEvents.Event.MOVE_TO_BACKGROUND) {
                if (p.equals(foregroundPackage)) foregroundPackage = null;
            }
        }
        lastQueryWall = now;
        return foregroundPackage;
    }
}
