package com.clock.app;

import android.app.TimePickerDialog;
import android.os.Build;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import java.util.Calendar;
import java.util.List;

public class RemindersActivity extends BaseActivity {
    private LinearLayout col;

    private static String t2(String ar, String en) {
        return Lang.isAr() ? ar : en;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        useGroupedBackground();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        Header hd = new Header(this, t2("التذكيرات", "Reminders"));
        hd.addView(Ui.iconButton(this, R.drawable.ic_back, R.string.back, false, v -> finish()), 0,
                new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        ((LinearLayout.LayoutParams) hd.getChildAt(0).getLayoutParams()).setMarginEnd(Ui.dp(this, 10));
        root.addView(hd);
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        hd.bindScroll(sv);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 30));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 41);
        }
        build();
    }

    private String time(int h, int m) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, h);
        c.set(Calendar.MINUTE, m);
        return DateFormat.getTimeFormat(this).format(c.getTime());
    }

    private static String[] dayNames() {
        return Lang.isAr() ? new String[]{"أحد", "اثنين", "ثلاثاء", "أربعاء", "خميس", "جمعة", "سبت"}
                : new String[]{"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"};
    }

    private static String days(int mask) {
        if (mask == 127) return t2("كل يوم", "Every day");
        StringBuilder sb = new StringBuilder();
        String[] n = dayNames();
        for (int i = 0; i < 7; i++) {
            if ((mask & (1 << i)) != 0) sb.append(sb.length() > 0 ? " · " : "").append(n[i]);
        }
        return sb.toString();
    }

    private TextView button(String label, boolean primary, View.OnClickListener click) {
        TextView t = Ui.text(this, label, 15, primary ? R.color.on_accent : R.color.text_primary);
        t.setTypeface(Ui.medium());
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.rect(Ui.color(this, primary ? R.color.glass_primary : R.color.neutral_soft), Ui.dpf(this, 16)));
        Ui.press(this, t);
        t.setOnClickListener(click);
        return t;
    }

    private void add(View v, int height) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, height);
        lp.bottomMargin = Ui.dp(this, 8);
        col.addView(v, lp);
    }

    private void build() {
        col.removeAllViews();
        List<Reminders.Item> items = Reminders.list(this);
        add(button(t2("+ تذكير جديد", "+ New reminder"), true, v -> edit(new Reminders.Item())), Ui.dp(this, 50));
        if (items.isEmpty()) {
            add(button(t2("إضافة جاهزة: صباحاً وظهراً ومساءً", "Quick set: morning, noon, evening"), false, v -> {
                int[][] preset = {{7, Reminders.AYAH}, {13, Reminders.QURAN_DUA}, {18, Reminders.DHIKR}};
                for (int[] p : preset) {
                    Reminders.Item r = new Reminders.Item();
                    r.hour = p[0];
                    r.type = p[1];
                    Reminders.put(this, r);
                }
                build();
            }), Ui.dp(this, 50));
        }
        for (Reminders.Item r : items) {
            LinearLayout card = new LinearLayout(this);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
            card.setBackground(Ui.rect(Ui.color(this, R.color.surface), Ui.dpf(this, 18)));
            LinearLayout text = new LinearLayout(this);
            text.setOrientation(LinearLayout.VERTICAL);
            TextView at = Ui.text(this, time(r.hour, r.minute), 28, R.color.text_primary);
            at.setTypeface(Ui.thin());
            text.addView(at);
            text.addView(Ui.text(this, Reminders.typeName(r.type) + " · " + days(r.days), 13, R.color.text_secondary));
            card.addView(text, new LinearLayout.LayoutParams(0, -2, 1f));
            androidx.appcompat.widget.SwitchCompat sw = Ui.styledSwitch(this, r.on);
            sw.setOnCheckedChangeListener((x, on) -> {
                r.on = on;
                Reminders.put(this, r);
            });
            card.addView(sw);
            Ui.press(this, card);
            card.setOnClickListener(v -> edit(r));
            add(card, -2);
        }
        add(Ui.footnote(this, t2("لضمان وصول التذكير بوقته، استثنِ التطبيق من توفير البطارية.",
                "To receive reminders on time, exclude the app from battery saving.")), -2);
    }

    private TextView label(String s) {
        TextView t = Ui.text(this, s, 13, R.color.text_secondary);
        t.setTypeface(Ui.medium());
        t.setPadding(Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 6));
        return t;
    }

    private void edit(final Reminders.Item r) {
        final AlertDialog[] dlg = new AlertDialog[1];
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 20), Ui.dp(this, 16));
        sv.addView(box);

        final TextView at = Ui.text(this, time(r.hour, r.minute), 44, R.color.text_primary);
        at.setTypeface(Ui.thin());
        at.setGravity(Gravity.CENTER);
        at.setOnClickListener(v -> new TimePickerDialog(this, (p, h, m) -> {
            r.hour = h;
            r.minute = m;
            at.setText(time(h, m));
        }, r.hour, r.minute, DateFormat.is24HourFormat(this)).show());
        box.addView(at, new LinearLayout.LayoutParams(-1, -2));

        final EditText own = new EditText(this);
        own.setText(r.text);
        own.setHint(t2("اكتب نص التذكير", "Reminder text"));
        own.setTextColor(Ui.color(this, R.color.text_primary));
        own.setHintTextColor(Ui.color(this, R.color.text_hint));
        own.setVisibility(r.type == Reminders.CUSTOM ? View.VISIBLE : View.GONE);

        String[] types = new String[5];
        for (int i = 0; i < 5; i++) types[i] = Reminders.typeName(i);
        box.addView(label(t2("المحتوى", "Content")));
        box.addView(PageShare.chips(this, types, r.type, i -> {
            r.type = i;
            own.setVisibility(i == Reminders.CUSTOM ? View.VISIBLE : View.GONE);
        }));
        box.addView(own);

        box.addView(label(t2("الأيام", "Days")));
        LinearLayout row = null;
        String[] names = dayNames();
        for (int i = 0; i < 7; i++) {
            if (i % 4 == 0) {
                row = new LinearLayout(this);
                box.addView(row);
            }
            final int bit = 1 << i;
            final TextView chip = Ui.chipView(this, names[i], null);
            PageShare.mark(this, chip, (r.days & bit) != 0);
            chip.setOnClickListener(v -> {
                r.days ^= bit;
                PageShare.mark(this, chip, (r.days & bit) != 0);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.setMargins(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
            chip.setGravity(Gravity.CENTER);
            row.addView(chip, lp);
        }
        row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        box.addView(label(t2("الصوت", "Sound")));
        box.addView(PageShare.chips(this, new String[]{t2("بصوت", "With sound"), t2("صامت", "Silent")}, r.sound ? 0 : 1, i -> r.sound = i == 0));

        final Runnable read = () -> r.text = own.getText().toString().trim();
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 46));
        bp.topMargin = Ui.dp(this, 14);
        box.addView(button(t2("حفظ", "Save"), true, v -> {
            read.run();
            if (r.days == 0) r.days = 127;
            r.on = true;
            Reminders.put(this, r);
            dlg[0].dismiss();
            build();
        }), bp);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 46));
        tp.topMargin = Ui.dp(this, 8);
        box.addView(button(t2("تجربة الإشعار الآن", "Test now"), false, v -> {
            read.run();
            new Thread(() -> Reminders.show(getApplicationContext(), r)).start();
        }), tp);
        if (r.id != 0) {
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 46));
            dp.topMargin = Ui.dp(this, 8);
            box.addView(button(t2("حذف", "Delete"), false, v -> {
                Reminders.remove(this, r.id);
                dlg[0].dismiss();
                build();
            }), dp);
        }
        dlg[0] = new Dlg(this).setView(sv).create();
        dlg[0].setOnDismissListener(x -> build());
        dlg[0].show();
    }
}
