package com.focus.videoguard;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public class MainActivity extends Activity {
    private final Map<String, CheckBox> choices = new LinkedHashMap<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private EditText sessionInput, dailyInput, customInput;
    private CheckBox overlayCheck;
    private TextView status, stats, permissions, taskProgress;
    private LinearLayout tasksList, taskPanel;
    private boolean showAllTasks = false;
    private Button toggleTasks;
    private ScrollView mainScroll;
    private final Runnable updater = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, 3000);
        }
    };

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().setStatusBarColor(Color.rgb(12, 22, 38));
        getWindow().setNavigationBarColor(Color.rgb(12, 22, 38));
        TaskStore.ensureGuidedTasks(this);
        TaskReminders.scheduleNext(this);
        buildUi();
        if (getIntent().getBooleanExtra("show_tasks", false)) scrollToTasks();
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 100);
        }
    }

    private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + 0.5f); }
    private GradientDrawable bg(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }
    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(sp);
        t.setLineSpacing(dp(3), 1.05f);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }
    private void add(LinearLayout ll, View v, int bottomDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = dp(bottomDp);
        ll.addView(v, p);
    }
    private LinearLayout panel(LinearLayout root) {
        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setPadding(dp(18), dp(17), dp(18), dp(18));
        section.setBackground(bg(Color.WHITE, 18));
        add(root, section, 14);
        return section;
    }
    private Button button(String s, int color, int textColor) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTextColor(textColor);
        b.setBackground(bg(color, 13));
        b.setPadding(dp(10), dp(9), dp(10), dp(9));
        return b;
    }
    private EditText number(String value) {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setSingleLine(true);
        e.setText(value);
        e.setTextSize(17);
        e.setPadding(dp(12), dp(9), dp(12), dp(9));
        e.setBackground(bg(0xFFF0F3F8, 10));
        return e;
    }
    private void buildUi() {
        int dark = 0xFF16263C, dim = 0xFF68788B, blue = 0xFF3169DD;
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(0xFFF1F4F9);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(24), dp(18), dp(24));
        scroll.addView(root);
        setContentView(scroll);
        mainScroll = scroll;

        add(root, text("专注监督与任务提醒 V1.2", 25, dark, true), 6);
        add(root, text("严格监督：抖音 / 哔哩哔哩 / 小红书。把省下的时间留给毕业论文与光伏储能硬件。", 14, dim, false), 24);

        LinearLayout overview = panel(root);
        add(overview, text("今天的使用情况", 15, dim, true), 9);
        stats = text("--", 20, dark, true);
        add(overview, stats, 11);
        status = text("监督状态：待启动", 14, blue, true);
        add(overview, status, 12);
        Button start = button("开始监督", blue, Color.WHITE);
        add(overview, start, 9);
        start.setOnClickListener(v -> start());
        Button stop = button("停止监督", 0xFFE8ECF3, dark);
        add(overview, stop, 0);
        stop.setOnClickListener(v -> {
            startService(new Intent(this, MonitorService.class).setAction(Config.ACTION_STOP));
            Toast.makeText(this, "已请求停止监督", Toast.LENGTH_SHORT).show();
            refresh();
        });

        LinearLayout perm = panel(root);
        add(perm, text("需要的系统权限", 18, dark, true), 9);
        permissions = text("", 14, dim, false);
        add(perm, permissions, 12);
        Button usage = button("1. 打开使用情况访问权限", 0xFFE7EEFF, blue);
        add(perm, usage, 8);
        usage.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        Button overlay = button("2. 允许显示悬浮提醒（可选）", 0xFFE7EEFF, blue);
        add(perm, overlay, 8);
        overlay.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= 23) {
                Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName()));
                startActivity(i);
            }
        });
        Button notification = button("3. 打开通知设置", 0xFFE7EEFF, blue);
        add(perm, notification, 0);
        notification.setOnClickListener(v -> {
            Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            i.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(i);
        });

        LinearLayout limits = panel(root);
        add(limits, text("监督规则", 18, dark, true), 12);
        add(limits, text("连续刷视频达到（分钟）", 14, dark, true), 5);
        sessionInput = number(String.valueOf(Config.sessionMinutes(this)));
        add(limits, sessionInput, 13);
        add(limits, text("当天累计达到（分钟）", 14, dark, true), 5);
        dailyInput = number(String.valueOf(Config.dailyMinutes(this)));
        add(limits, dailyInput, 12);
        add(limits, text("达到时发出通知；开启悬浮提醒后，显示明显的休息提示。超过限额继续使用，每5分钟提醒一次。", 13, dim, false), 10);
        overlayCheck = new CheckBox(this);
        overlayCheck.setText("严格模式：超时显示悬浮提醒（须授权）");
        overlayCheck.setTextColor(dark);
        overlayCheck.setChecked(true);
        overlayCheck.setEnabled(false);
        add(limits, overlayCheck, 0);

        LinearLayout targets = panel(root);
        add(targets, text("要监督的应用", 18, dark, true), 6);
        add(targets, text("这里只统计选中应用处于前台的时间。", 13, dim, false), 8);
        Set<String> saved = Config.targets(this);
        for (Map.Entry<String, String> entry : Config.KNOWN.entrySet()) {
            if (!entry.getKey().equals("com.ss.android.ugc.aweme")
                    && !entry.getKey().equals("tv.danmaku.bili")
                    && !entry.getKey().equals("com.xingin.xhs")) continue;
            CheckBox cb = new CheckBox(this);
            cb.setText(entry.getValue());
            cb.setTextColor(dark);
            cb.setTextSize(15);
            cb.setChecked(saved.contains(entry.getKey()));
            choices.put(entry.getKey(), cb);
            add(targets, cb, 1);
        }
        add(targets, text("可选：额外 App 包名（多个用逗号隔开）", 13, dim, false), 7);
        customInput = new EditText(this);
        customInput.setTextSize(14);
        customInput.setMinLines(2);
        customInput.setHint("例如 com.example.video");
        customInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        customInput.setBackground(bg(0xFFF0F3F8, 10));
        LinkedHashSet<String> custom = new LinkedHashSet<>(saved);
        custom.removeAll(Config.KNOWN.keySet());
        customInput.setText(String.join(", ", custom));
        add(targets, customInput, 15);
        Button save = button("保存设置", blue, Color.WHITE);
        add(targets, save, 0);
        save.setOnClickListener(v -> {
            if (saveSettings()) Toast.makeText(this, "设置已保存，监督期间也会生效", Toast.LENGTH_LONG).show();
        });

        buildTaskPanel(root);

        LinearLayout privacy = panel(root);
        add(privacy, text("隐私与限制", 17, dark, true), 8);
        add(privacy, text("仅读取应用前台使用事件，不截屏、不读取视频或聊天内容、不联网；任务列表与统计数据均保存在本机。\n\n任务提醒使用 Android 非精确定时，可能受省电策略延迟；已设置的任务提醒不需要持续运行刷视频监督。刷视频监督在手机重启后仍需手动重新开启。", 13, dim, false), 0);
        refresh();
    }


    private void buildTaskPanel(LinearLayout root) {
        int dark = 0xFF16263C, dim = 0xFF68788B, blue = 0xFF3169DD;
        taskPanel = panel(root);
        add(taskPanel, text("今天该做什么", 19, dark, true), 6);
        add(taskPanel, text("默认只提醒3个每日锚点任务，其余详细任务在学习任务库中按需展开。每项含步骤、预计用时及完成标准。", 13, dim, false), 10);
        taskProgress = text("", 16, blue, true);
        add(taskPanel, taskProgress, 12);
        Button firstStep = button("现在做什么？打开下一项任务步骤", 0xFFE0E9FC, blue);
        add(taskPanel, firstStep, 10);
        firstStep.setOnClickListener(v -> {
            TaskStore.Item next = TaskStore.nextUndone(this);
            if (next == null) Toast.makeText(this, "所有任务都已完成", Toast.LENGTH_SHORT).show();
            else showTaskSteps(next);
        });
        tasksList = new LinearLayout(this);
        tasksList.setOrientation(LinearLayout.VERTICAL);
        add(taskPanel, tasksList, 10);
        toggleTasks = button("展开全部细化任务", 0xFFE8ECF3, dark);
        add(taskPanel, toggleTasks, 8);
        toggleTasks.setOnClickListener(v -> { showAllTasks = !showAllTasks; renderTasks(); });
        Button templateButton = button("补充光伏储能详细任务模板（不覆盖现有任务）", 0xFFE0E9FC, blue);
        add(taskPanel, templateButton, 8);
        templateButton.setOnClickListener(v -> {
            int n = TaskStore.addMissingGuides(this);
            Toast.makeText(this, n == 0 ? "任务模板已齐全" : "新增" + n + "个详细任务", Toast.LENGTH_LONG).show();
            showAllTasks = true;
            renderTasks();
        });
        Button addTask = button("+ 新建论文 / 学习 / 巩固任务", blue, Color.WHITE);
        add(taskPanel, addTask, 8);
        addTask.setOnClickListener(v -> showTaskEditor(null));
        add(taskPanel, text("提醒使用手机当地时间。每日任务每天重新打卡；一次性任务完成后不再提醒。即使停止刷视频监督，已开启的任务提醒仍可触发（时间可能略有延迟）。", 12, dim, false), 0);
        renderTasks();
    }

    private void renderTasks() {
        if (tasksList == null) return;
        tasksList.removeAllViews();
        String today = Config.today();
        java.util.List<TaskStore.Item> tasks = TaskStore.load(this);
        if (taskProgress != null) taskProgress.setText("今日任务完成 " + TaskStore.progress(this));
        int visible = 0;
        for (TaskStore.Item item : tasks) {
            if (!showAllTasks && !item.reminder) continue;
            visible++;
            LinearLayout entry = new LinearLayout(this);
            entry.setOrientation(LinearLayout.VERTICAL);
            entry.setPadding(dp(12), dp(12), dp(12), dp(11));
            entry.setBackground(bg(0xFFF1F4F9, 11));
            CheckBox checked = new CheckBox(this);
            checked.setText("【" + item.category + "】" + item.title);
            checked.setTextSize(15);
            checked.setTextColor(0xFF16263C);
            checked.setChecked(item.completed(today));
            add(entry, checked, 4);
            checked.setOnCheckedChangeListener((view, yes) -> {
                item.setCompleted(Config.today(), yes);
                java.util.List<TaskStore.Item> modified = TaskStore.load(this);
                for (int i = 0; i < modified.size(); i++) {
                    if (modified.get(i).id.equals(item.id)) { modified.set(i, item); break; }
                }
                TaskStore.save(this, modified);
                renderTasks();
            });
            String timing = item.reminder ? "提醒 " + item.timeText() : "不定时提醒";
            add(entry, text(timing + " · 预计" + item.minutes + "分钟 · " +
                    (item.daily ? "每天重复" : "完成后结束"), 12, 0xFF68788B, false), 5);
            if (!item.deliverable.isEmpty())
                add(entry, text("完成标准：" + item.deliverable, 13, 0xFF354961, false), 7);
            Button how = button("查看步骤 / 完成标准", 0xFFDCEAFD, 0xFF174BA2);
            add(entry, how, 7);
            how.setOnClickListener(v -> showTaskSteps(item));
            LinearLayout operations = new LinearLayout(this);
            operations.setOrientation(LinearLayout.HORIZONTAL);
            Button edit = button("编辑", 0xFFE0E9FC, 0xFF3169DD);
            LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(0, -2, 1);
            ep.rightMargin = dp(8);
            operations.addView(edit, ep);
            edit.setOnClickListener(v -> showTaskEditor(item));
            Button del = button("删除", 0xFFFFE6E3, 0xFF9F3232);
            operations.addView(del, new LinearLayout.LayoutParams(0, -2, 1));
            del.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("删除这项任务？")
                    .setMessage(item.title)
                    .setNegativeButton("取消", null)
                    .setPositiveButton("删除", (dialog, which) -> {
                        java.util.List<TaskStore.Item> modified = TaskStore.load(this);
                        modified.removeIf(t -> t.id.equals(item.id));
                        TaskStore.save(this, modified);
                        renderTasks();
                    }).show());
            add(entry, operations, 0);
            add(tasksList, entry, 9);
        }
        if (tasks.isEmpty()) add(tasksList, text("暂时没有任务，点击下方按钮新建。", 14, 0xFF68788B, false), 8);
        else if (visible == 0) add(tasksList, text("当前没有定时提醒任务，可展开任务库。", 14, 0xFF68788B, false), 8);
        if (toggleTasks != null) toggleTasks.setText(showAllTasks ? "收起任务库（仅看定时提醒）" :
                "展开全部细化任务（共" + tasks.size() + "项）");
    }

    private void showTaskSteps(TaskStore.Item item) {
        String message = "类别：" + item.category + "　预计" + item.minutes + "分钟\n\n"
                + (item.steps.isEmpty() ? "尚未填写详细步骤，可以点编辑补充。" : item.steps)
                + "\n\n完成标准：\n" + (item.deliverable.isEmpty() ? "由你自行定义" : item.deliverable);
        new AlertDialog.Builder(this).setTitle(item.title).setMessage(message)
            .setNegativeButton("关闭", null)
            .setPositiveButton("编辑任务", (dialog, which) -> showTaskEditor(item))
            .show();
    }

    private void showTaskEditor(TaskStore.Item original) {
        boolean creating = original == null;
        TaskStore.Item editing = creating ? new TaskStore.Item("", TaskStore.CATEGORIES[0], 19, 0, true) : original;
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(15), dp(20), dp(8));
        add(form, text("任务名称", 14, 0xFF16263C, true), 5);
        EditText title = new EditText(this);
        title.setText(editing.title);
        title.setSingleLine(false);
        title.setMinLines(2);
        title.setTextSize(16);
        title.setHint("例如：完成论文第3章损耗模型推导");
        add(form, title, 15);
        add(form, text("预计用时（分钟，5～180）", 14, 0xFF16263C, true), 5);
        EditText minutes = number(String.valueOf(editing.minutes));
        add(form, minutes, 12);
        add(form, text("执行步骤（每行一条，可编辑）", 14, 0xFF16263C, true), 5);
        EditText steps = new EditText(this);
        steps.setText(editing.steps);
        steps.setMinLines(5);
        steps.setMaxLines(11);
        steps.setHint("1. 打开资料...\n2. 推导/绘图...\n3. 记录... ");
        add(form, steps, 12);
        add(form, text("完成标准 / 可交付成果", 14, 0xFF16263C, true), 5);
        EditText deliverable = new EditText(this);
        deliverable.setText(editing.deliverable);
        deliverable.setMinLines(2);
        deliverable.setMaxLines(5);
        deliverable.setHint("例如：导出1张电路图并写300字解释");
        add(form, deliverable, 14);
        add(form, text("任务类别", 14, 0xFF16263C, true), 5);
        Spinner category = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, TaskStore.CATEGORIES);
        category.setAdapter(adapter);
        int index = java.util.Arrays.asList(TaskStore.CATEGORIES).indexOf(editing.category);
        category.setSelection(Math.max(0, index));
        add(form, category, 15);
        CheckBox reminder = new CheckBox(this);
        reminder.setText("按时间发送任务提醒");
        reminder.setChecked(editing.reminder);
        add(form, reminder, 7);
        int[] clock = {editing.hour, editing.minute};
        Button clockButton = button("提醒时间  " + editing.timeText(), 0xFFE0E9FC, 0xFF3169DD);
        clockButton.setOnClickListener(v -> {
            TimePickerDialog picker = new TimePickerDialog(this, (view, hour, minute) -> {
                clock[0] = hour;
                clock[1] = minute;
                clockButton.setText(String.format(java.util.Locale.getDefault(), "提醒时间  %02d:%02d", hour, minute));
            }, clock[0], clock[1], true);
            picker.show();
        });
        add(form, clockButton, 12);
        CheckBox daily = new CheckBox(this);
        daily.setText("每日重复（每天重新打卡）");
        daily.setChecked(editing.daily);
        add(form, daily, 4);
        add(form, text("不勾选时，这项任务会在打卡完成后永久结束；未完成前，每天最多提醒一次。", 12, 0xFF68788B, false), 2);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        new AlertDialog.Builder(this)
                .setTitle(creating ? "新建任务" : "编辑任务")
                .setView(scroll)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", (dialog, which) -> {
                    String name = title.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(this, "任务名称不能为空", Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (name.length() > 150) name = name.substring(0, 150);
                    editing.title = name;
                    editing.minutes = Math.max(5, Math.min(180, parse(minutes, 30)));
                    editing.steps = steps.getText().toString().trim();
                    editing.deliverable = deliverable.getText().toString().trim();
                    editing.category = TaskStore.CATEGORIES[category.getSelectedItemPosition()];
                    editing.hour = clock[0];
                    editing.minute = clock[1];
                    editing.reminder = reminder.isChecked();
                    editing.daily = daily.isChecked();
                    java.util.List<TaskStore.Item> modified = TaskStore.load(this);
                    boolean replaced = false;
                    for (int i = 0; i < modified.size(); i++) {
                        if (modified.get(i).id.equals(editing.id)) {
                            modified.set(i, editing);
                            replaced = true;
                            break;
                        }
                    }
                    if (!replaced) modified.add(editing);
                    TaskStore.save(this, modified);
                    renderTasks();
                }).show();
    }

    private void scrollToTasks() {
        if (mainScroll != null && taskPanel != null)
            mainScroll.post(() -> mainScroll.smoothScrollTo(0, taskPanel.getTop()));
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent.getBooleanExtra("show_tasks", false)) scrollToTasks();
    }

    private int parse(EditText e, int fallback) {
        try {
            int n = Integer.parseInt(e.getText().toString().trim());
            return n >= 1 && n <= 1440 ? n : fallback;
        } catch (Exception ex) { return fallback; }
    }
    private boolean saveSettings() {
        int s = parse(sessionInput, 15), d = parse(dailyInput, 45);
        LinkedHashSet<String> selected = new LinkedHashSet<>();
        for (Map.Entry<String, CheckBox> e : choices.entrySet())
            if (e.getValue().isChecked()) selected.add(e.getKey());
        String raw = customInput.getText().toString().replace('，', ',').replace('\n', ',');
        if (!raw.trim().isEmpty()) {
            for (String s0 : raw.split(",")) {
                String p = s0.trim();
                if (!p.isEmpty()) {
                    if (!p.matches("[a-zA-Z_][a-zA-Z_0-9]*(\\.[a-zA-Z_][a-zA-Z_0-9]*)+")) {
                        Toast.makeText(this, "包名格式不正确：" + p, Toast.LENGTH_LONG).show();
                        return false;
                    }
                    selected.add(p);
                }
            }
        }
        if (selected.isEmpty()) {
            Toast.makeText(this, "请至少选择一个应用", Toast.LENGTH_SHORT).show();
            return false;
        }
        Config.saveTargets(this, selected);
        Config.prefs(this).edit().putInt("session", s).putInt("daily", d)
                .putBoolean("overlay", true).apply();
        return true;
    }
    private void start() {
        if (!saveSettings()) return;
        if (!Config.usageGranted(this)) {
            Toast.makeText(this, "请先授予使用情况访问权限", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
            Toast.makeText(this, "请允许通知，才能收到超时提醒", Toast.LENGTH_LONG).show();
        }
        if (Config.overlay(this) && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "悬浮窗权限未开启，先使用普通通知提醒", Toast.LENGTH_LONG).show();
        }
        try {
            Intent i = new Intent(this, MonitorService.class).setAction(Config.ACTION_START);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
            else startService(i);
            Toast.makeText(this, "监督已启动", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "启动失败：" + e.getClass().getSimpleName(), Toast.LENGTH_LONG).show();
        }
        refresh();
    }
    private void refresh() {
        if (stats == null) return;
        stats.setText("今日 " + Config.fmt(Config.todayMs(this)) + "\n本次连续 " + Config.fmt(Config.sessionMs(this)));
        boolean alive = Config.prefs(this).getBoolean("running", false)
                && System.currentTimeMillis() - Config.prefs(this).getLong("heartbeat", 0) < 20000;
        status.setText(alive ? "● 监督进行中" : "○ 尚未启动监督");
        if (taskProgress != null) taskProgress.setText("今日任务完成 " + TaskStore.progress(this));
        permissions.setText("使用情况访问：" + (Config.usageGranted(this) ? "已授权" : "未授权")
                + "    悬浮窗：" + (Settings.canDrawOverlays(this) ? "已授权" : "未授权")
                + "\n通知：" + (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        == PackageManager.PERMISSION_GRANTED ? "已授权" : "未授权"));
    }
    @Override protected void onResume() {
        super.onResume();
        handler.removeCallbacks(updater);
        handler.post(updater);
        if (tasksList != null) renderTasks();
    }
    @Override protected void onPause() {
        handler.removeCallbacks(updater);
        super.onPause();
    }
}
