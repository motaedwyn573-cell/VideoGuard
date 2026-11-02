package com.focus.videoguard;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** Lightweight, private on-device task list. No accounts or network traffic. */
public final class TaskStore {
    private static final String KEY = "tasks_v11";
    public static final String[] CATEGORIES = {"毕业论文", "入职前学习", "硬件知识巩固"};

    private TaskStore() {}

    public static final class Item {
        public String id;
        public String title;
        public String category;
        public int hour, minute;
        public boolean reminder, daily, doneOnce;
        public int minutes = 30;
        public String steps = "", deliverable = "";
        public String doneDate, lastReminderDate;

        public Item(String title, String category, int hour, int minute, boolean daily) {
            this.id = UUID.randomUUID().toString();
            this.title = title;
            this.category = category;
            this.hour = hour;
            this.minute = minute;
            this.daily = daily;
            this.reminder = true;
            this.doneOnce = false;
            this.doneDate = "";
            this.lastReminderDate = "";
        }

        public boolean completed(String date) {
            return daily ? date.equals(doneDate) : doneOnce;
        }
        public void setCompleted(String date, boolean yes) {
            if (daily) doneDate = yes ? date : "";
            else doneOnce = yes;
        }
        public String timeText() {
            return String.format(java.util.Locale.getDefault(), "%02d:%02d", hour, minute);
        }
        private JSONObject toJson() throws org.json.JSONException {
            JSONObject o = new JSONObject();
            o.put("id", id).put("title", title).put("category", category);
            o.put("hour", hour).put("minute", minute).put("reminder", reminder);
            o.put("daily", daily).put("doneOnce", doneOnce);
            o.put("doneDate", doneDate).put("lastReminderDate", lastReminderDate);
            o.put("minutes", minutes).put("steps", steps).put("deliverable", deliverable);
            return o;
        }
        private static Item fromJson(JSONObject o) {
            Item i = new Item(o.optString("title", "未命名任务"),
                    o.optString("category", CATEGORIES[0]),
                    o.optInt("hour", 19), o.optInt("minute", 0), o.optBoolean("daily", true));
            i.id = o.optString("id", i.id);
            i.reminder = o.optBoolean("reminder", true);
            i.doneOnce = o.optBoolean("doneOnce", false);
            i.doneDate = o.optString("doneDate", "");
            i.lastReminderDate = o.optString("lastReminderDate", "");
            i.minutes = Math.max(5, Math.min(180, o.optInt("minutes", 30)));
            i.steps = o.optString("steps", "");
            i.deliverable = o.optString("deliverable", "");
            if (i.hour < 0 || i.hour > 23) i.hour = 19;
            if (i.minute < 0 || i.minute > 59) i.minute = 0;
            return i;
        }
    }

    /** One-time V1.0->V1.1 migration: user-requested strict mode and exactly three targets. */
    public static void ensureInitialized(Context context) {
        SharedPreferences p = Config.prefs(context);
        if (p.getBoolean("initialized_v11", false)) return;
        SharedPreferences.Editor editor = p.edit();
        editor.putString("targets", "com.ss.android.ugc.aweme;tv.danmaku.bili;com.xingin.xhs");
        editor.putBoolean("overlay", true);
        editor.putBoolean("initialized_v11", true);
        if (!p.contains(KEY)) {
            ArrayList<Item> initial = new ArrayList<>(Arrays.asList(
                new Item("梳理 Boost / LLC / 逆变器损耗与母线效率的关系", CATEGORIES[0], 9, 30, false),
                new Item("整理 7 输入 GPR 的采样点分布与选点依据", CATEGORIES[0], 14, 0, false),
                new Item("分析 ADC 校准、功率测量与效率误差来源", CATEGORIES[0], 16, 0, false),
                new Item("学习储能 PCS / BMS 组成、保护及接口", CATEGORIES[1], 19, 30, true),
                new Item("复习 LLC 的 ZVS 条件与磁性器件选型", CATEGORIES[2], 20, 30, true)
            ));
            editor.putString(KEY, encode(initial));
        }
        editor.apply();
    }

    /** V1.2: upgrade untouched V1.1 defaults, and never overwrite customized user tasks. */
    public static void ensureGuidedTasks(Context context) {
        ensureInitialized(context);
        SharedPreferences p = Config.prefs(context);
        if (p.getBoolean("initialized_v12", false)) return;
        List<Item> current = decode(p.getString(KEY, "[]"));
        String[] old = {
            "梳理 Boost / LLC / 逆变器损耗与母线效率的关系",
            "整理 7 输入 GPR 的采样点分布与选点依据",
            "分析 ADC 校准、功率测量与效率误差来源",
            "学习储能 PCS / BMS 组成、保护及接口",
            "复习 LLC 的 ZVS 条件与磁性器件选型"
        };
        boolean pristine = current.size() == old.length;
        for (int j = 0; pristine && j < old.length; j++) {
            Item t = current.get(j);
            pristine = old[j].equals(t.title) && !t.doneOnce && t.doneDate.isEmpty();
        }
        if (pristine) {
            p.edit().putString(KEY, encode(TaskTemplates.all()))
                    .putBoolean("initialized_v12", true).apply();
        } else {
            // Existing user edits and completion history are preserved. A separate
            // user-initiated button can add missing guided templates.
            p.edit().putBoolean("initialized_v12", true).apply();
        }
    }

    public static int addMissingGuides(Context context) {
        List<Item> current = load(context);
        int count = 0;
        for (Item suggested : TaskTemplates.all()) {
            boolean found = false;
            for (Item existing : current) if (existing.title.equals(suggested.title)) {
                found = true;
                break;
            }
            if (!found) { current.add(suggested); count++; }
        }
        if (count > 0) save(context, current);
        return count;
    }

    private static List<Item> decode(String raw) {
        ArrayList<Item> result = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(raw);
            for (int j = 0; j < array.length(); j++) {
                JSONObject o = array.optJSONObject(j);
                if (o != null) result.add(Item.fromJson(o));
            }
        } catch (Exception ignored) { }
        return result;
    }

    public static List<Item> load(Context context) {
        ensureGuidedTasks(context);
        return decode(Config.prefs(context).getString(KEY, "[]"));
    }
    private static String encode(List<Item> tasks) {
        JSONArray array = new JSONArray();
        for (Item i : tasks) {
            try { array.put(i.toJson()); } catch (Exception ignored) { }
        }
        return array.toString();
    }
    public static void save(Context context, List<Item> tasks) {
        Config.prefs(context).edit().putString(KEY, encode(tasks)).apply();
        TaskReminders.scheduleNext(context);
    }
    public static Item nextUndone(Context context) {
        List<Item> tasks = load(context);
        String date = Config.today();
        // Respect the user's own task order; unfinished thesis tasks default first.
        for (Item i : tasks) if (!i.completed(date)) return i;
        return null;
    }
    public static String progress(Context context) {
        List<Item> tasks = load(context);
        int done = 0;
        for (Item i : tasks) if (i.completed(Config.today())) done++;
        return done + "/" + tasks.size();
    }
}
