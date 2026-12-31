package com.clock.app;

import android.app.AlarmManager;
import android.content.Context;
import android.widget.RemoteViews;

import java.util.TimeZone;

public class ClockWidget extends WBase {
    static void refresh(Context c) {
        WBase.refresh(c, ClockWidget.class);
    }

    @Override
    int layout(boolean rtl, WCfg cfg) {
        return WLay.of(WLay.CLASSIC, cfg.style, rtl);
    }

    @Override
    int caps() {
        return TEXT | ACCENT | SIZE | FMT | DATE | HIJRI | ALARMCHIP;
    }

    @Override
    int[] primary() {
        return new int[]{R.id.wP1};
    }

    @Override
    int[] secondary() {
        return new int[]{R.id.wS2};
    }

    @Override
    int[] accents() {
        return new int[]{R.id.wA1};
    }


    @Override
    void tint(RemoteViews rv, int color) {
        rv.setInt(R.id.wIcon, "setColorFilter", color);
    }

    @Override
    void fill(Context c, RemoteViews rv, WCfg cfg) {
        timeFormat(rv, R.id.wP1, cfg, c, "h:mm", "HH:mm");
        rv.setViewVisibility(R.id.wA1, cfg.date ? android.view.View.VISIBLE : android.view.View.GONE);
        String line = Fmt.date(c, System.currentTimeMillis(), "EEEE d MMMM");
        if (cfg.hijri) {
            String h = hijri(c);
            if (h != null) line = Fmt.date(c, System.currentTimeMillis(), "EEEE d MMMM") + " \u00B7 " + h;
        }
        rv.setTextViewText(R.id.wA1, line);
        String next = c.getString(R.string.no_alarm);
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            AlarmManager.AlarmClockInfo info = am.getNextAlarmClock();
            if (info != null) {
                long t = info.getTriggerTime();
                next = Fmt.dayLabel(c, t) + " " + Fmt.time(c, t, TimeZone.getDefault(), false);
            }
        } catch (Exception ignored) {
        }
        rv.setTextViewText(R.id.wS2, next);
        rv.setViewVisibility(R.id.wChip, cfg.alarmChip ? android.view.View.VISIBLE : android.view.View.GONE);
    }
}
