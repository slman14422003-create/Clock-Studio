package com.clock.app;

import android.Manifest;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/** Prayer times for the user's region, downloaded from Aladhan and cached; method, Asr school and reminders. */
public class PrayerActivity extends BaseActivity {
    private LinearLayout col;
    private TextView nextCount;
    private long nextAt, prevAt;
    private PrayerSkyView sky;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (nextCount != null && nextAt > 0) {
                long left = nextAt - System.currentTimeMillis();
                if (left <= 0) {
                    build();
                } else {
                    nextCount.setText(Fmt.countdown(left));
                    if (sky != null) sky.setProgress(progress());
                }
            }
            ui.postDelayed(this, 1000 - System.currentTimeMillis() % 1000);
        }
    };

    private final ActivityResultLauncher<String> perm = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) locateAuto();
                else Ui.toast(this, getString(R.string.loc_failed));
            });

    private static final int[] P_ICONS = {R.drawable.ic_fajr, R.drawable.ic_sunrise, R.drawable.ic_dhuhr, R.drawable.ic_asr, R.drawable.ic_maghrib, R.drawable.ic_isha};
    private static final int[] P_TILES = {R.color.indigo, R.color.warn, R.color.accent, R.color.ok, R.color.bad, R.color.violet};

    private final ActivityResultLauncher<String[]> adhanPick = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri == null) return;
                try {
                    getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception ignored) {
                }
                PrayerTimes.Cfg k = PrayerTimes.cfg(this);
                k.adhanSound = uri.toString();
                PrayerTimes.save(this, k);
                build();
            });

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        useGroupedBackground();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        Header hd = new Header(this, getString(R.string.prayer_times));
        hd.addView(Ui.iconButton(this, R.drawable.ic_back, R.string.back, false, v -> finish()), 0,
                new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        ((LinearLayout.LayoutParams) hd.getChildAt(0).getLayoutParams()).setMarginEnd(Ui.dp(this, 10));
        hd.addButton(R.drawable.ic_refresh, R.string.prayer_refresh, false, v -> refreshNow());
        root.addView(hd);
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        hd.bindScroll(sv);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, 0, 0, Ui.dp(this, 30));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        build();
        PrayerTimes.autoRefresh(this, ok -> {
            if (!isFinishing() && !isDestroyed()) build();
        });
        ui.removeCallbacks(tick);
        ui.post(tick);
    }

    @Override
    protected void onPause() {
        ui.removeCallbacks(tick);
        super.onPause();
    }

    private void refreshNow() {
        if (!PrayerTimes.cfg(this).configured) {
            pickLocation();
            return;
        }
        Ui.toast(this, getString(R.string.prayer_updating));
        PrayerTimes.refresh(this, true, ok -> {
            if (isFinishing() || isDestroyed()) return;
            Ui.toast(this, getString(ok ? R.string.prayer_updated_ok : R.string.prayer_refresh_fail));
            build();
        });
    }

    private boolean showSettings;

    private void build() {
        col.removeAllViews();
        nextCount = null;
        sky = null;
        nextAt = 0;
        final PrayerTimes.Cfg g = PrayerTimes.cfg(this);
        String[] names = getResources().getStringArray(R.array.prayer_names);

        PrayerTimes.Day today = g.configured ? PrayerTimes.day(this, g, PrayerTimes.today(g)) : null;
        if (g.configured && today != null) {
            PrayerTimes.Next next = PrayerTimes.next(this);
            col.addView(hero(g, today, next, names));
            col.addView(quranCard());

            final String todayKey = PrayerTimes.today(g);
            long now = System.currentTimeMillis();
            for (int i = 0; i < 6; i++) {
                boolean isNext = next != null && next.idx == i && todayKey.equals(PrayerTimes.ymdAt(next.at, g.zone));
                boolean past = false;
                try {
                    past = PrayerTimes.timeAt(g, todayKey, today.hm[i]) <= now;
                } catch (Exception ignored) {
                }
                col.addView(prayerRow(i, names[i], PrayerTimes.hm(this, today.hm[i]), todayKey, isNext, past));
            }
            col.addView(Ui.footnote(this, getString(R.string.prayer_check_hint)));

            col.addView(Ui.sectionTitle(this, getString(R.string.prayer_log)));
            col.addView(logCard(todayKey));

            long[] night = PrayerTimes.night(this, g);
            if (night[0] > 0) {
                col.addView(Ui.sectionTitle(this, getString(R.string.night_title)));
                LinearLayout two = tileRow();
                two.addView(infoTile(R.drawable.ic_moon, R.color.indigo, getString(R.string.night_mid),
                        PrayerTimes.label(this, night[0], g.zone), null), tileParams(false));
                two.addView(infoTile(R.drawable.ic_moon, R.color.violet, getString(R.string.night_third),
                        PrayerTimes.label(this, night[1], g.zone), null), tileParams(true));
                col.addView(two);
            }
        } else if (g.configured) {
            col.addView(quranCard());
            col.addView(Ui.footnote(this, getString(R.string.prayer_no_data)));
        } else {
            col.addView(quranCard());
            col.addView(Ui.footnote(this, getString(R.string.prayer_setup_sub)));
        }

        col.addView(Ui.sectionTitle(this, getString(R.string.prayer_tools)));
        LinearLayout tools = tileRow();
        tools.addView(infoTile(R.drawable.ic_kaaba, R.color.ok, getString(R.string.qibla), null,
                v -> startActivity(new Intent(this, QiblaActivity.class))), tileParams(false));
        tools.addView(infoTile(R.drawable.ic_rosary, R.color.indigo, getString(R.string.tasbih), null,
                v -> startActivity(new Intent(this, TasbihActivity.class))), tileParams(false));
        tools.addView(infoTile(R.drawable.ic_dua, R.color.violet, Lang.isAr() ? "الأذكار" : "Adhkar", null,
                v -> startActivity(new Intent(this, AzkarActivity.class))), tileParams(false));
        tools.addView(infoTile(R.drawable.ic_bell, R.color.bad, Lang.isAr() ? "التذكيرات" : "Reminders", null,
                v -> startActivity(new Intent(this, RemindersActivity.class))), tileParams(true));
        col.addView(tools);

        LinearLayout toggle = Ui.group(this);
        Ui.addRow(toggle, Ui.row(this, R.drawable.ic_prayer, R.color.indigo,
                Lang.isAr() ? "إعدادات الصلاة" : "Prayer settings", showSettings ? "▴" : "▾", false, v -> {
                    showSettings = !showSettings;
                    build();
                }), true);
        col.addView(toggle);
        final int settingsFrom = col.getChildCount();
        col.addView(Ui.sectionTitle(this, getString(R.string.sec_location)));
        LinearLayout gl = Ui.group(this);
        String locValue = !g.configured ? "" : g.auto ? getString(R.string.loc_auto) : g.place;
        Ui.addRow(gl, Ui.row(this, R.drawable.ic_globe, R.color.info, getString(R.string.location), locValue, true,
                v -> pickLocation()), true);
        col.addView(gl);

        if (g.configured) {
            LinearLayout gm = Ui.group(this);
            String[] methods = getResources().getStringArray(R.array.prayer_methods);
            int mi = 0;
            for (int i = 0; i < PrayerTimes.METHODS.length; i++) if (PrayerTimes.METHODS[i] == g.method) mi = i;
            Ui.addRow(gm, Ui.row(this, R.drawable.ic_sliders, R.color.violet, getString(R.string.prayer_method),
                    methods[mi], true, v -> pickMethod()), true);
            Ui.addRow(gm, Ui.switchRow(this, R.drawable.ic_sun, R.color.warn, getString(R.string.prayer_hanafi), null,
                    g.hanafi, (v, on) -> {
                        PrayerTimes.Cfg k = PrayerTimes.cfg(this);
                        k.hanafi = on;
                        PrayerTimes.save(this, k);
                        refreshNow();
                    }), true);
            Ui.addRow(gm, Ui.switchRow(this, R.drawable.ic_bell, R.color.bad, getString(R.string.prayer_notify), null,
                    g.notify, (v, on) -> {
                        PrayerTimes.Cfg k = PrayerTimes.cfg(this);
                        k.notify = on;
                        PrayerTimes.save(this, k);
                        PrayerTimes.scheduleNext(this);
                        build();
                    }), true);
            if (g.notify) {
                Ui.addRow(gm, Ui.row(this, R.drawable.ic_alarm, R.color.accent, getString(R.string.prayer_pre),
                        g.pre == 0 ? getString(R.string.none) : getString(R.string.prayer_min, g.pre), true, v -> pickPre()), true);
                Ui.addRow(gm, Ui.switchRow(this, R.drawable.ic_adhan, R.color.ok, getString(R.string.adhan_screen),
                        getString(R.string.adhan_screen_sub), g.adhan, (v, on) -> {
                            PrayerTimes.Cfg k = PrayerTimes.cfg(this);
                            k.adhan = on;
                            PrayerTimes.save(this, k);
                            build();
                        }), true);
                if (g.adhan) {
                    Ui.addRow(gm, Ui.row(this, R.drawable.ic_minaret, R.color.indigo, getString(R.string.adhan_sound),
                            adhanName(g.adhanSound), true, v -> pickAdhan()), true);
                    Ui.addRow(gm, Ui.row(this, R.drawable.ic_play_fill, R.color.accent, getString(R.string.adhan_test),
                            null, false, v -> testAdhan()), true);
                }
            }
            col.addView(gm);

            if (g.notify) {
                col.addView(Ui.sectionTitle(this, getString(R.string.prayer_each)));
                LinearLayout ge = Ui.group(this);
                for (int pos = 0; pos < PrayerTimes.PRAYERS.length; pos++) {
                    final int bit = 1 << pos;
                    Ui.addRow(ge, Ui.switchRow(this, 0, 0, names[PrayerTimes.PRAYERS[pos]], null, (g.mask & bit) != 0, (v, on) -> {
                        PrayerTimes.Cfg k = PrayerTimes.cfg(this);
                        k.mask = on ? (k.mask | bit) : (k.mask & ~bit);
                        PrayerTimes.save(this, k);
                        PrayerTimes.scheduleNext(this);
                    }), false);
                }
                col.addView(ge);
            }
        }

        String note = getString(R.string.prayer_source);
        long ts = PrayerTimes.lastUpdate(this);
        if (ts > 0) {
            note += "\n" + getString(R.string.prayer_updated, Fmt.date(this, ts, "d MMM, HH:mm"));
        }
        col.addView(Ui.footnote(this, note));
        if (g.configured && !showSettings) {
            for (int k = settingsFrom; k < col.getChildCount(); k++) col.getChildAt(k).setVisibility(View.GONE);
        }
    }

    private float progress() {
        if (nextAt <= prevAt) return 0f;
        return (System.currentTimeMillis() - prevAt) / (float) (nextAt - prevAt);
    }

    private long previous(PrayerTimes.Cfg g, PrayerTimes.Day today, long next) {
        long now = System.currentTimeMillis();
        long best = 0;
        String ymd = PrayerTimes.today(g);
        for (int i = 0; i < 6; i++) {
            try {
                long t = PrayerTimes.timeAt(g, ymd, today.hm[i]);
                if (t <= now && t > best) best = t;
            } catch (Exception ignored) {
            }
        }
        return best > 0 ? best : next - 9 * 3600000L;
    }

    private View hero(PrayerTimes.Cfg g, PrayerTimes.Day today, PrayerTimes.Next next, String[] names) {
        FrameLayout box = new FrameLayout(this);
        if (next != null) {
            nextAt = next.at;
            prevAt = previous(g, today, next.at);
        }
        sky = new PrayerSkyView(this, next != null ? next.idx : 5, next != null ? Math.max(0f, Math.min(1f, progress())) : 0f);
        box.addView(sky, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 112));
        TextView place = white(g.place, 14, 0xFFFFFFFF);
        place.setBackground(Ui.rect(0x33000000, Ui.dpf(this, 100)));
        place.setPadding(Ui.dp(this, 14), Ui.dp(this, 5), Ui.dp(this, 14), Ui.dp(this, 5));
        c.addView(place, new LinearLayout.LayoutParams(-2, -2));
        if (next != null) {
            TextView cap = white(getString(R.string.next_prayer), 13, 0xCCFFFFFF);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
            cl.topMargin = Ui.dp(this, 12);
            c.addView(cap, cl);
            TextView nm = white(names[next.idx] + "  \u00B7  " + PrayerTimes.label(this, next.at, g.zone), 24, 0xFFFFFFFF);
            nm.setTypeface(Ui.medium());
            c.addView(nm);
            nextCount = Ui.tabular(white(Fmt.countdown(next.at - System.currentTimeMillis()), 52, 0xFFFFFFFF));
            nextCount.setTypeface(Ui.thin());
            c.addView(nextCount);
        }
        String date = Fmt.date(this, System.currentTimeMillis(), "EEEE d MMMM");
        if (!today.hd.isEmpty()) {
            date += getString(R.string.list_sep) + " " + getString(R.string.hijri_fmt, today.hd,
                    Lang.isAr() ? today.hma : today.hme, today.hy);
        }
        TextView day = white(date, 13, 0xFFFFFFFF);
        day.setBackground(Ui.rect(0x33000000, Ui.dpf(this, 100)));
        day.setPadding(Ui.dp(this, 14), Ui.dp(this, 5), Ui.dp(this, 14), Ui.dp(this, 5));
        LinearLayout.LayoutParams dayLp = new LinearLayout.LayoutParams(-2, -2);
        dayLp.topMargin = Ui.dp(this, 4);
        c.addView(day, dayLp);
        box.addView(c, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 12));
        box.setLayoutParams(lp);
        return box;
    }

    private TextView white(CharSequence text, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        t.setShadowLayer(8f, 0f, 2f, 0x66000000);
        return t;
    }

    private View prayerRow(int i, String name, String time, String todayKey, boolean isNext, boolean past) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(this, isNext ? 68 : 56));
        row.setPaddingRelative(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        GradientDrawable bg = Ui.rect(Ui.color(this, isNext ? R.color.accent_soft : R.color.surface), Ui.dpf(this, 18));
        if (isNext) bg.setStroke(Ui.dp(this, 2), Ui.color(this, R.color.accent));
        row.setBackground(bg);
        row.addView(Ui.tile(this, P_ICONS[i], P_TILES[i]), new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        TextView n = Ui.text(this, name, isNext ? 19 : 17, isNext ? R.color.accent_text : R.color.text_primary);
        n.setTypeface(Ui.medium());
        n.setPaddingRelative(Ui.dp(this, 14), 0, 0, 0);
        row.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView v = Ui.tabular(Ui.text(this, time, isNext ? 19 : 17, isNext ? R.color.accent_text : R.color.text_primary));
        if (isNext) v.setTypeface(Ui.medium());
        row.addView(v, new LinearLayout.LayoutParams(-2, -2));
        int pos = PrayerLog.pos(i);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 28));
        cl.setMarginStart(Ui.dp(this, 14));
        row.addView(pos >= 0 ? check(pos, todayKey) : new View(this), cl);
        if (past && !isNext) {
            n.setAlpha(0.55f);
            v.setAlpha(0.55f);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 6));
        row.setLayoutParams(lp);
        return row;
    }

    private LinearLayout tileRow() {
        LinearLayout r = new LinearLayout(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 8));
        r.setLayoutParams(lp);
        return r;
    }

    private LinearLayout.LayoutParams tileParams(boolean last) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
        if (!last) lp.setMarginEnd(Ui.dp(this, 8));
        return lp;
    }

    private View infoTile(int icon, int color, String title, String value, View.OnClickListener click) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setPadding(Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 12));
        t.setBackground(Ui.rect(Ui.color(this, R.color.surface), Ui.dpf(this, 18)));
        t.addView(Ui.tile(this, icon, color), new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)));
        TextView a = Ui.text(this, title, 13, value == null ? R.color.text_primary : R.color.text_secondary);
        a.setGravity(Gravity.CENTER);
        a.setPadding(0, Ui.dp(this, 8), 0, 0);
        t.addView(a);
        if (value != null) {
            TextView b = Ui.text(this, value, 18, R.color.text_primary);
            b.setTypeface(Ui.medium());
            b.setGravity(Gravity.CENTER);
            t.addView(b);
        }
        if (click != null) {
            Ui.press(this, t);
            t.setOnClickListener(click);
        }
        return t;
    }

    /** Entry to the Quran: a green card that shows where the last reading stopped. */
    private View quranCard() {
        LinearLayout c = new LinearLayout(this);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF12906B, 0xFF0B3D4A});
        g.setCornerRadius(Ui.dpf(this, 18));
        c.setBackground(g);
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        TextView h = new TextView(this);
        h.setText(R.string.quran);
        h.setTextSize(22);
        h.setTypeface(Ui.medium());
        h.setTextColor(Color.WHITE);
        TextView s = new TextView(this);
        s.setTextSize(14);
        s.setTextColor(0xCCFFFFFF);
        int last = QuranData.lastPage(this);
        s.setText(last > 0 ? QuranData.lastLabel(this) + " \u00B7 " + getString(R.string.quran_page, QuranData.num(last))
                : getString(R.string.prayer_quran_start));
        t.addView(h);
        t.addView(s);
        c.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        if (last > 0 && QuranData.ready(this)) {
            TextView go = new TextView(this);
            go.setText(R.string.quran_continue);
            go.setTextSize(13);
            go.setTypeface(Ui.medium());
            go.setTextColor(0xFF0B3D4A);
            go.setGravity(Gravity.CENTER);
            go.setPadding(Ui.dp(this, 14), Ui.dp(this, 9), Ui.dp(this, 14), Ui.dp(this, 9));
            go.setBackground(Ui.rect(Color.WHITE, Ui.dpf(this, 100)));
            Ui.press(this, go);
            go.setOnClickListener(v -> startActivity(new Intent(this, QuranReaderActivity.class).putExtra(QuranReaderActivity.EXTRA_PAGE, last)));
            c.addView(go, new LinearLayout.LayoutParams(-2, -2));
        } else {
            ImageView ic = new ImageView(this);
            ic.setImageResource(R.drawable.ic_quran);
            ic.setImageTintList(ColorStateList.valueOf(0x80FFFFFF));
            c.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        }
        Ui.press(this, c);
        c.setOnClickListener(v -> startActivity(new Intent(this, QuranActivity.class)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 4));
        c.setLayoutParams(lp);
        return c;
    }

    private FrameLayout check(final int pos, final String ymd) {
        final FrameLayout f = new FrameLayout(this);
        ImageView tick = new ImageView(this);
        tick.setImageResource(R.drawable.ic_check);
        tick.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        f.addView(tick, new FrameLayout.LayoutParams(Ui.dp(this, 16), Ui.dp(this, 16), Gravity.CENTER));
        styleCheck(f, PrayerLog.done(this, ymd, pos));
        f.setOnClickListener(v -> {
            boolean on = !PrayerLog.done(this, ymd, pos);
            PrayerLog.set(this, ymd, pos, on);
            Ui.tick(f);
            styleCheck(f, on);
            fillLog(ymd);
        });
        return f;
    }

    private void styleCheck(FrameLayout f, boolean on) {
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        if (on) {
            ring.setColor(Ui.color(this, R.color.ok));
        } else {
            ring.setColor(0);
            ring.setStroke(Ui.dp(this, 2), Ui.color(this, R.color.text_hint));
        }
        f.setBackground(ring);
        f.getChildAt(0).setVisibility(on ? View.VISIBLE : View.INVISIBLE);
    }

    private TextView logTitle, logSub;
    private LinearLayout logBars;

    private LinearLayout logCard(String ymd) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Glass.card(this, 14));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        logTitle = Ui.text(this, "", 18, R.color.text_primary);
        logTitle.setTypeface(Ui.medium());
        card.addView(logTitle);
        logSub = Ui.text(this, "", 14, R.color.text_secondary);
        card.addView(logSub);
        logBars = new LinearLayout(this);
        logBars.setGravity(Gravity.BOTTOM);
        logBars.setLayoutDirection(View.LAYOUT_DIRECTION_LOCALE);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, Ui.dp(this, 78));
        bl.topMargin = Ui.dp(this, 12);
        card.addView(logBars, bl);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.setMargins(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 6));
        card.setLayoutParams(cp);
        fillLog(ymd);
        return card;
    }

    private void fillLog(String ymd) {
        int today = PrayerLog.count(PrayerLog.mask(this, ymd));
        logTitle.setText(getString(R.string.prayer_log_today, today));
        int streak = PrayerLog.streak(this, ymd);
        logSub.setText(streak > 0 ? getString(R.string.prayer_streak, streak) : getString(R.string.prayer_streak_none));
        logBars.removeAllViews();
        String[] ini = getResources().getStringArray(R.array.day_initials);
        for (int i = 6; i >= 0; i--) {
            String d = PrayerLog.shift(ymd, -i);
            int n = PrayerLog.count(PrayerLog.mask(this, d));
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            View bar = new View(this);
            int color = n >= 5 ? Ui.color(this, R.color.ok) : n > 0 ? Ui.color(this, R.color.accent) : Ui.color(this, R.color.neutral_soft);
            bar.setBackground(Ui.rect(color, Ui.dpf(this, 5)));
            int h = Math.max(Ui.dp(this, 6), Ui.dp(this, 44) * n / 5);
            cell.addView(bar, new LinearLayout.LayoutParams(Ui.dp(this, 14), h));
            TextView lbl = Ui.text(this, ini[PrayerLog.weekday(d) - 1], 12, i == 0 ? R.color.text_primary : R.color.text_secondary);
            lbl.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-2, -2);
            ll.topMargin = Ui.dp(this, 4);
            cell.addView(lbl, ll);
            logBars.addView(cell, new LinearLayout.LayoutParams(0, -1, 1f));
        }
    }

    private String adhanName(String s) {
        if (s == null || s.isEmpty()) return getString(R.string.adhan_sound_default);
        int mi = AdhanSounds.indexOf(s);
        if (mi >= 0) return getResources().getStringArray(R.array.adhan_muezzins)[mi];
        try {
            Uri u = Uri.parse(s);
            Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (c != null) {
                try {
                    if (c.moveToFirst()) {
                        String n = c.getString(0);
                        if (n != null && !n.isEmpty()) return n;
                    }
                } finally {
                    c.close();
                }
            }
            String last = u.getLastPathSegment();
            if (last != null) return last;
        } catch (Exception ignored) {
        }
        return getString(R.string.adhan_sound_custom);
    }

    private void pickAdhan() {
        PrayerTimes.Cfg g = PrayerTimes.cfg(this);
        final String[] mz = getResources().getStringArray(R.array.adhan_muezzins);
        final int n = mz.length;
        String[] labels = new String[n + 2];
        System.arraycopy(mz, 0, labels, 0, n);
        labels[n] = getString(R.string.adhan_pick_file);
        labels[n + 1] = getString(R.string.adhan_sound_default);
        int cur = AdhanSounds.indexOf(g.adhanSound);
        if (cur < 0) cur = g.adhanSound == null || g.adhanSound.isEmpty() ? n + 1 : n;
        Dlg.choose(this, R.string.adhan_sound, labels, cur, i -> {
            if (i == n) {
                try {
                    adhanPick.launch(new String[]{"audio/*"});
                } catch (Exception e) {
                    Ui.toast(this, getString(R.string.adhan_pick_fail));
                }
                return;
            }
            PrayerTimes.Cfg k = PrayerTimes.cfg(this);
            k.adhanSound = i < n ? "raw:" + AdhanSounds.RAW[i] : "";
            PrayerTimes.save(this, k);
            build();
        });
    }

    private void testAdhan() {
        String[] names = getResources().getStringArray(R.array.prayer_names);
        try {
            int test = AdhanSounds.FAJR_ONLY.equals(PrayerTimes.cfg(this).adhanSound) ? PrayerTimes.FAJR : PrayerTimes.DHUHR;
            Ring.start(this, Ring.KIND_ADHAN, test, names[test], 0, "");
        } catch (Throwable e) {
            Ui.toast(this, getString(R.string.adhan_test_fail));
        }
    }

    private void pickPre() {
        final int[] vals = {0, 5, 10, 15, 20, 30};
        PrayerTimes.Cfg g = PrayerTimes.cfg(this);
        String[] labels = new String[vals.length];
        int cur = 0;
        for (int i = 0; i < vals.length; i++) {
            labels[i] = vals[i] == 0 ? getString(R.string.none) : getString(R.string.prayer_min, vals[i]);
            if (vals[i] == g.pre) cur = i;
        }
        Dlg.choose(this, R.string.prayer_pre, labels, cur, i -> {
            PrayerTimes.Cfg k = PrayerTimes.cfg(this);
            k.pre = vals[i];
            PrayerTimes.save(this, k);
            PrayerTimes.scheduleNext(this);
            build();
        });
    }

    private void pickLocation() {
        PrayerTimes.Cfg g = PrayerTimes.cfg(this);
        String[] labels = {getString(R.string.loc_auto), getString(R.string.loc_city)};
        Dlg.choose(this, R.string.location, labels, !g.configured ? -1 : g.auto ? 0 : 1, i -> {
            if (i == 0) locateAuto();
            else pickCity();
        });
    }

    private void pickCity() {
        final List<PrayerCities.City> cities = PrayerCities.all();
        String[] labels = new String[cities.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = cities.get(i).name();
        Dlg.choose(this, R.string.loc_city, labels, -1, i -> {
            Ui.toast(this, getString(R.string.prayer_updating));
            PrayerTimes.setCity(this, cities.get(i), ok -> {
                if (isFinishing() || isDestroyed()) return;
                if (!ok) Ui.toast(this, getString(R.string.prayer_refresh_fail));
                build();
            });
        });
    }

    private void locateAuto() {
        if (!PrayerLoc.has(this)) {
            perm.launch(Manifest.permission.ACCESS_COARSE_LOCATION);
            return;
        }
        Ui.toast(this, getString(R.string.loc_locating));
        PrayerLoc.locate(this, new PrayerLoc.Cb() {
            @Override
            public void on(double lat, double lon) {
                if (isFinishing() || isDestroyed()) return;
                PrayerTimes.setAuto(PrayerActivity.this, lat, lon, ok -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (!ok) Ui.toast(PrayerActivity.this, getString(R.string.prayer_refresh_fail));
                    build();
                });
            }

            @Override
            public void fail() {
                if (isFinishing() || isDestroyed()) return;
                Ui.toast(PrayerActivity.this, getString(R.string.loc_failed));
            }
        });
    }

    private void pickMethod() {
        String[] methods = getResources().getStringArray(R.array.prayer_methods);
        PrayerTimes.Cfg g = PrayerTimes.cfg(this);
        int cur = 0;
        for (int i = 0; i < PrayerTimes.METHODS.length; i++) if (PrayerTimes.METHODS[i] == g.method) cur = i;
        Dlg.choose(this, R.string.prayer_method, methods, cur, i -> {
            PrayerTimes.Cfg k = PrayerTimes.cfg(this);
            k.method = PrayerTimes.METHODS[i];
            PrayerTimes.save(this, k);
            refreshNow();
        });
    }
}
