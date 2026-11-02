package com.focus.videoguard;

import android.app.AppOpsManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Process;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class Config {
    public static final String PREF = "vg_settings";
    public static final String ACTION_STOP = "com.focus.videoguard.STOP";
    public static final String ACTION_START = "com.focus.videoguard.START";
    public static final String ACTION_SNOOZE = "com.focus.videoguard.SNOOZE";
    public static final String ACTION_HOME = "com.focus.videoguard.HOME";

    public static final LinkedHashMap<String, String> KNOWN = new LinkedHashMap<>();
    static {
        KNOWN.put("com.ss.android.ugc.aweme", "抖音");
        KNOWN.put("com.smile.gifmaker", "快手");
        KNOWN.put("tv.danmaku.bili", "哔哩哔哩");
        KNOWN.put("com.xingin.xhs", "小红书");
        KNOWN.put("com.google.android.youtube", "YouTube");
        KNOWN.put("com.zhiliaoapp.musically", "TikTok");
        KNOWN.put("com.ss.android.article.video", "西瓜视频");
        KNOWN.put("com.instagram.android", "Instagram");
    }
    private Config() {}

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static Set<String> targets(Context c) {
        TaskStore.ensureInitialized(c);
        String raw = prefs(c).getString("targets", "com.ss.android.ugc.aweme;tv.danmaku.bili;com.xingin.xhs");
        LinkedHashSet<String> result = new LinkedHashSet<>();
        if (raw != null) {
            for (String s : raw.split(";")) {
                String p = s.trim();
                if (p.matches("[a-zA-Z_][a-zA-Z_0-9]*(\\.[a-zA-Z_][a-zA-Z_0-9]*)+")) result.add(p);
            }
        }
        return result;
    }

    public static void saveTargets(Context c, Set<String> targets) {
        prefs(c).edit().putString("targets", String.join(";", targets)).apply();
    }

    public static int sessionMinutes(Context c) { return prefs(c).getInt("session", 15); }
    public static int dailyMinutes(Context c) { return prefs(c).getInt("daily", 45); }
    public static boolean overlay(Context c) { return prefs(c).getBoolean("overlay", true); }
    public static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(new Date());
    }
    public static long todayMs(Context c) {
        SharedPreferences p = prefs(c);
        return today().equals(p.getString("date", "")) ? p.getLong("today_ms", 0) : 0;
    }
    public static long sessionMs(Context c) { return prefs(c).getLong("session_ms", 0); }
    public static String fmt(long ms) {
        long s = Math.max(0L, ms / 1000L);
        return String.format(Locale.getDefault(), "%d小时%02d分%02d秒", s / 3600, (s / 60) % 60, s % 60);
    }
    public static boolean usageGranted(Context c) {
        AppOpsManager manager = (AppOpsManager)c.getSystemService(Context.APP_OPS_SERVICE);
        if (manager == null) return false;
        return manager.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(), c.getPackageName()) == AppOpsManager.MODE_ALLOWED;
    }
}
