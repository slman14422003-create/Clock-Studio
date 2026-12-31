package com.clock.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.widget.RemoteViews;

import java.util.Calendar;
import java.util.Locale;

abstract class WBase extends AppWidgetProvider {
    static final String REFRESH = "com.clock.app.WIDGET_REFRESH";
    static final int TEXT = 1, ACCENT = 2, SIZE = 4, FMT = 8, DATE = 16, FACE = 32, HIJRI = 64, PRAYER = 128,
            ALARMCHIP = 256, LABEL = 512, SOURCE = 1024, DHIKR = 2048, FREQ = 4096;
    static final String NEXT = "com.clock.app.WIDGET_NEXT";
    /** Opacity (0..255) of the Islamic pattern for the levels light / medium / strong. */
    static final int[] PATTERN_ALPHA = {0, 30, 62, 105};
    static final Class<?>[] ALL = {ClockWidget.class, WidgetDigital.class, WidgetStack.class, WidgetAnalog.class,
            WidgetDate.class, WidgetPrayer.class, WidgetPrayers.class, WidgetAlarm.class, WidgetQuran.class, WidgetDhikr.class,
            ClockWidgetL.class, WidgetAnalogL.class, WidgetDigitalL.class, WidgetDateL.class, WidgetQuranL.class, WidgetPrayerL.class, WidgetStackL.class, WidgetPrayersL.class, WidgetAlarmL.class, WidgetDhikrL.class};

    abstract int layout(boolean rtl, WCfg cfg);

    abstract void fill(Context c, RemoteViews rv, WCfg cfg);

    int defaultBg() {
        return 0;
    }

    int caps() {
        return TEXT | ACCENT | SIZE | FMT | DATE;
    }

    int[] primary() {
        return new int[0];
    }

    int[] secondary() {
        return new int[0];
    }

    int[] accents() {
        return new int[0];
    }

    /** Font sizes of the current design, generated together with the layouts (see WSize). */
    int[][] sizes(WCfg cfg) {
        String k = key();
        return k == null ? new int[0][] : WSize.of(k, cfg.style);
    }

    /** Short name of the widget family used by the generated size tables. */
    String key() {
        String n = getClass().getSimpleName();
        if (n.endsWith("L")) n = n.substring(0, n.length() - 1);
        switch (n) {
            case "ClockWidget": return "classic";
            case "WidgetDigital": return "digital";
            case "WidgetStack": return "stack";
            case "WidgetDate": return "date";
            case "WidgetAlarm": return "alarm";
            case "WidgetPrayer": return "prayer";
            case "WidgetPrayers": return "prayers";
            case "WidgetQuran": return "quran";
            case "WidgetDhikr": return "dhikr";
            default: return null;
        }
    }

    /** Default background of a design: Material starts adaptive, the other two use the widget's own default. */
    int styleBg(int style) {
        return style == 0 ? 0 : defaultBg();
    }

    /** Ids of the chip / pill backgrounds that must turn neutral when the widget has a coloured background. */
    int[] chips() {
        return new int[]{R.id.wChip, R.id.wCirc, R.id.wSrc, R.id.wBtnNext_c, R.id.wBtnShare_c};
    }

    int defaultAccent(WCfg cfg) {
        return cfg.adaptive() ? 0 : cfg.autoText();
    }

    Intent target(Context c) {
        return new Intent(c, MainActivity.class);
    }

    static Context localized(Context c) {
        try {
            Configuration conf = new Configuration(c.getResources().getConfiguration());
            conf.setLocale(Lang.isAr() ? new Locale("ar") : Locale.ENGLISH);
            return c.createConfigurationContext(conf);
        } catch (Exception e) {
            return c;
        }
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) push(c, m, id);
        scheduleTicks(c);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle options) {
        push(c, m, id);
    }

    @Override
    public void onEnabled(Context c) {
        scheduleTicks(c);
    }

    @Override
    public void onDeleted(Context c, int[] ids) {
        for (int id : ids) WCfg.delete(c, id);
    }

    /** The launcher re-creates widgets with new ids after a restore or a launcher change: carry the settings over. */
    @Override
    public void onRestored(Context c, int[] oldIds, int[] newIds) {
        if (oldIds == null || newIds == null) return;
        for (int i = 0; i < Math.min(oldIds.length, newIds.length); i++) WCfg.move(c, oldIds[i], newIds[i]);
    }

    /** Never leaves a widget empty: if the full build fails it falls back to defaults, then to a bare clock. */
    private void push(Context c, AppWidgetManager m, int id) {
        RemoteViews rv = null;
        try {
            rv = build(c, id);
        } catch (Throwable first) {
            try {
                rv = build(c, new WCfg());
            } catch (Throwable second) {
                try {
                    rv = new RemoteViews(c.getPackageName(), R.layout.wl_classic_s0_ltr);
                    rv.setImageViewResource(R.id.wBg, R.drawable.wb_md_3);
                    rv.setOnClickPendingIntent(R.id.wRoot, PendingIntent.getActivity(c, 29,
                            new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
                } catch (Throwable ignored) {
                    rv = null;
                }
            }
        }
        if (rv == null) return;
        try {
            m.updateAppWidget(id, rv);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        String a = i == null ? null : i.getAction();
        if (REFRESH.equals(a) || Intent.ACTION_TIME_CHANGED.equals(a) || Intent.ACTION_TIMEZONE_CHANGED.equals(a)
                || Intent.ACTION_LOCALE_CHANGED.equals(a)) refreshAll(c);
        if (NEXT.equals(a)) {
            int id = i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0);
            if (id != 0) {
                bump(c, id);
                refreshOne(c, id);
            }
        }
    }

    /** Manual "next" presses of one widget, added to the time-based position of its dhikr / verse. */
    static int offset(Context c, int id) {
        try {
            return Integer.parseInt(Store.raw(c, "wd_off_" + id));
        } catch (Exception e) {
            return 0;
        }
    }

    static void bump(Context c, int id) {
        Store.putRaw(c, "wd_off_" + id, String.valueOf(offset(c, id) + 1));
    }

    /** Fields describing the widget being built: its id, and its size in dp (0 when unknown). */
    int curId;
    float curW, curH;

    PendingIntent nextIntent(Context c) {
        Intent i = new Intent(c, getClass()).setAction(NEXT).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, curId)
                .setData(Uri.parse("clockwidget://next/" + curId));
        return PendingIntent.getBroadcast(c, 4000 + (curId % 20000) * 2, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Share button: opens the system share sheet with the given text. */
    PendingIntent shareIntent(Context c, String text) {
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
        Intent chooser = Intent.createChooser(send, c.getString(R.string.dhikr_share_title));
        return PendingIntent.getActivity(c, 4001 + (curId % 20000) * 2, chooser, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    float sizeFactor = 1f;

    RemoteViews build(Context app, int id) {
        curId = id;
        sizeFactor = measure(app, id);
        return build(app, WCfg.load(app, id, defaultBg()));
    }

    private static int[] cells(AppWidgetProviderInfo p, float d) {
        int cw = 0, ch = 0;
        if (Build.VERSION.SDK_INT >= 31) {
            cw = p.targetCellWidth;
            ch = p.targetCellHeight;
        }
        if (cw <= 0) cw = Math.max(1, Math.round((p.minWidth / d + 30) / 70f));
        if (ch <= 0) ch = Math.max(1, Math.round((p.minHeight / d + 30) / 70f));
        return new int[]{cw, ch};
    }

    /**
     * How much larger or smaller than its design size the widget currently is, so text grows and shrinks with it.
     * The design size of a widget is the size of its grid cells (the same size the settings preview uses); the large "L"
     * variants are scaled relative to the design size of the normal widget.
     */
    private float measure(Context app, int id) {
        curW = 0;
        curH = 0;
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(app);
            AppWidgetProviderInfo info = m.getAppWidgetInfo(id);
            Bundle o = m.getAppWidgetOptions(id);
            if (info == null || o == null) return 1f;
            float d = app.getResources().getDisplayMetrics().density;
            boolean land = app.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
            float w = o.getInt(land ? AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH : AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
            float h = o.getInt(land ? AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT : AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0);
            int[] cl = cells(info, d);
            String cn = info.provider.getClassName();
            if (cn.endsWith("L")) {
                String base = cn.substring(0, cn.length() - 1);
                for (AppWidgetProviderInfo p : m.getInstalledProviders()) {
                    if (p.provider.getPackageName().equals(app.getPackageName()) && p.provider.getClassName().equals(base)) {
                        cl = cells(p, d);
                        break;
                    }
                }
            }
            if (w <= 0 || h <= 0) return 1f;
            curW = w;
            curH = h;
            float f = Math.min(w / (cl[0] * 74f - 8f), h / (cl[1] * 76f - 8f));
            return Math.max(0.6f, Math.min(2.4f, f));
        } catch (Throwable e) {
            return 1f;
        }
    }

    /** Builds the widget for an explicit configuration; the settings screen uses it for its live preview. */
    RemoteViews build(Context app, WCfg cfg) {
        Context c = localized(app);
        RemoteViews rv = new RemoteViews(app.getPackageName(), layout(Lang.isAr(), cfg));
        applyBg(rv, cfg);
        applyDecor(rv, cfg);
        try {
            fill(c, rv, cfg);
        } catch (Throwable ignored) {
        }
        applyColors(c, rv, cfg);
        post(c, rv, cfg);
        PendingIntent open = PendingIntent.getActivity(app, 30 + (getClass().getSimpleName().hashCode() & 0xFFF), target(app),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        rv.setOnClickPendingIntent(R.id.wRoot, open);
        return rv;
    }

    void applyBg(RemoteViews rv, WCfg cfg) {
        int r = cfg.radius;
        rv.setImageViewResource(R.id.wBg, WRes.bg(cfg.bg, r, cfg.style));
        if (!cfg.adaptive()) for (int id : chips()) rv.setInt(id, "setBackgroundResource", WRes.chipOnColor());
        rv.setInt(R.id.wBg, "setColorFilter", cfg.bg >= WCfg.SOLID_FIRST ? cfg.bgColor() : 0);
        rv.setInt(R.id.wBg, "setImageAlpha", cfg.alpha * 255 / 100);
        if (cfg.border) {
            rv.setViewVisibility(R.id.wBorder, android.view.View.VISIBLE);
            rv.setImageViewResource(R.id.wBorder, WRes.border(cfg.adaptive(), r));
            if (!cfg.adaptive()) {
                int base = cfg.autoText() == 0 ? 0xFFFFFFFF : cfg.autoText();
                rv.setInt(R.id.wBorder, "setColorFilter", (base & 0x00FFFFFF) | 0x59000000);
            } else {
                rv.setInt(R.id.wBorder, "setColorFilter", 0);
            }
        } else {
            rv.setViewVisibility(R.id.wBorder, android.view.View.GONE);
        }
    }

    /** Islamic pattern overlay and inner spacing, available for every design. */
    void applyDecor(RemoteViews rv, WCfg cfg) {
        if (cfg.pattern > 0) {
            rv.setViewVisibility(R.id.wPat, android.view.View.VISIBLE);
            rv.setInt(R.id.wPat, "setImageAlpha", PATTERN_ALPHA[cfg.pattern]);
            int main = cfg.textColor();
            if (main != 0) rv.setInt(R.id.wPat, "setColorFilter", main);
        } else {
            rv.setViewVisibility(R.id.wPat, android.view.View.GONE);
        }
        if (cfg.pad >= 0 && (caps() & TEXT) != 0) {
            // widget classes that opt in with caps() TEXT let the user change the inner padding (dp)
            float d = android.content.res.Resources.getSystem().getDisplayMetrics().density;
            int p = Math.round(cfg.pad * d);
            rv.setViewPadding(R.id.wBody, p, p, p, p);
        }
    }

    void applyColors(Context c, RemoteViews rv, WCfg cfg) {
        int main = cfg.textColor();
        boolean setMain = main != 0;
        int sec = setMain ? (main & 0x00FFFFFF) | 0xB3000000 : 0;
        for (int id : primary()) if (setMain) rv.setTextColor(id, main);
        for (int id : secondary()) if (setMain) rv.setTextColor(id, sec);
        int ac = cfg.accentColor() != 0 ? cfg.accentColor() : defaultAccent(cfg);
        if (ac != 0) for (int id : accents()) rv.setTextColor(id, ac);
        if (setMain) tint(rv, sec);
        if (ac != 0) tintAccent(rv, ac);
        float mainScale = ((caps() & SIZE) != 0 ? cfg.scale() : 1f) * sizeFactor;
        float secScale = ((caps() & SIZE) != 0 ? cfg.scaleSec() : 1f) * sizeFactor;
        float pad = cfg.pad >= 0 ? cfg.pad : 16f;
        for (int[] t : sizes(cfg)) {
            float sp = t[1] * (t[2] == 1 ? secScale : mainScale);
            if (t.length > 4 && t[3] > 0 && curW > 0) {
                // never let a long text such as the time run past the widget edge
                float avail = (curW - 2 * pad) * (t[4] / 100f);
                sp = Math.min(sp, avail / (t[3] / 100f));
            }
            rv.setTextViewTextSize(t[0], TypedValue.COMPLEX_UNIT_SP, Math.max(8f, sp));
        }
    }

    /** Hijri date line from the cached prayer data, or null when the prayer location is not set up. */
    static String hijri(Context c) {
        try {
            PrayerTimes.Cfg g = PrayerTimes.cfg(c);
            if (!g.configured) return null;
            PrayerTimes.Day d = PrayerTimes.day(c, g, PrayerTimes.today(g));
            if (d == null || d.hd.isEmpty()) return null;
            return c.getString(R.string.hijri_fmt, d.hd, Lang.isAr() ? d.hma : d.hme, d.hy);
        } catch (Throwable e) {
            return null;
        }
    }

    void post(Context c, RemoteViews rv, WCfg cfg) {
    }

    void tint(RemoteViews rv, int color) {
    }

    void tintAccent(RemoteViews rv, int color) {
    }

    static void timeFormat(RemoteViews rv, int id, WCfg cfg, Context c, String p12, String p24) {
        boolean is24 = cfg.fmt == 0 ? Fmt.is24(c) : cfg.fmt == 2;
        String p = is24 ? p24 : p12;
        rv.setCharSequence(id, "setFormat12Hour", p);
        rv.setCharSequence(id, "setFormat24Hour", p);
    }

    static boolean is24(Context c, WCfg cfg) {
        return cfg.fmt == 0 ? Fmt.is24(c) : cfg.fmt == 2;
    }

    static String ampm(Context c, WCfg cfg) {
        if (is24(c, cfg)) return "";
        return c.getString(Calendar.getInstance().get(Calendar.HOUR_OF_DAY) < 12 ? R.string.am : R.string.pm);
    }

    static void refresh(Context c, Class<?> cls) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            int[] ids = m.getAppWidgetIds(new ComponentName(c, cls));
            if (ids == null || ids.length == 0) return;
            WBase w = (WBase) cls.getDeclaredConstructor().newInstance();
            for (int id : ids) {
                try {
                    m.updateAppWidget(id, w.build(c, id));
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
    }

    static void refreshOne(Context c, int id) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            String cn = m.getAppWidgetInfo(id).provider.getClassName();
            WBase w = (WBase) Class.forName(cn).getDeclaredConstructor().newInstance();
            m.updateAppWidget(id, w.build(c, id));
        } catch (Exception ignored) {
        }
    }

    static void refreshAll(Context c) {
        for (Class<?> k : ALL) refresh(c, k);
        scheduleTicks(c);
    }

    static boolean any(Context c) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            for (Class<?> k : ALL) {
                int[] ids = m.getAppWidgetIds(new ComponentName(c, k));
                if (ids != null && ids.length > 0) return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    static void scheduleTicks(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            Calendar cal = Calendar.getInstance();
            int h = cal.get(Calendar.HOUR_OF_DAY);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 2);
            cal.set(Calendar.MILLISECOND, 0);
            cal.set(Calendar.HOUR_OF_DAY, h < 12 ? 12 : 0);
            if (h >= 12) cal.add(Calendar.DAY_OF_YEAR, 1);
            long at = cal.getTimeInMillis();
            PendingIntent day = PendingIntent.getBroadcast(c, 78, new Intent(c, WidgetDate.class).setAction(REFRESH),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            am.setAndAllowWhileIdle(AlarmManager.RTC, at, day);
            long nd = nextContentChange(c);
            if (nd > 0) {
                PendingIntent pd = PendingIntent.getBroadcast(c, 79, new Intent(c, WidgetDhikr.class).setAction(REFRESH),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                am.setAndAllowWhileIdle(AlarmManager.RTC, nd + 1000, pd);
            }
            PrayerTimes.Next n = PrayerTimes.next(c);
            if (n != null) {
                PendingIntent pi = PendingIntent.getBroadcast(c, 77, new Intent(c, WidgetPrayer.class).setAction(REFRESH),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                am.setAndAllowWhileIdle(AlarmManager.RTC, n.at + 1500, pi);
            }
        } catch (Exception ignored) {
        }
    }

    /** Earliest moment at which a dhikr or verse widget has to change its content by itself, or 0 when none does. */
    static long nextContentChange(Context c) {
        long best = 0;
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            long now = System.currentTimeMillis();
            Class<?>[] ks = {WidgetDhikr.class, WidgetDhikrL.class, WidgetQuran.class, WidgetQuranL.class};
            for (Class<?> k : ks) {
                int[] ids = m.getAppWidgetIds(new ComponentName(c, k));
                if (ids == null) continue;
                for (int id : ids) {
                    WCfg g = WCfg.load(c, id, 0);
                    long t = g.nextChange(now);
                    if (g.dTimed && k.getSimpleName().startsWith("WidgetDhikr")) {
                        long tb = DhikrLib.nextTimeBoundary(now);
                        if (t == 0 || tb < t) t = tb;
                    }
                    if (t > 0 && (best == 0 || t < best)) best = t;
                }
            }
        } catch (Throwable ignored) {
        }
        return best;
    }
}
