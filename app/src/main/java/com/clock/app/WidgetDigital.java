package com.clock.app;

import android.content.Context;
import android.view.View;
import android.widget.RemoteViews;

public class WidgetDigital extends WBase {
    @Override
    int layout(boolean rtl, WCfg cfg) {
        return WLay.of(WLay.DIGITAL, cfg.style, rtl);
    }

    @Override
    int caps() {
        return TEXT | ACCENT | SIZE | FMT | DATE | HIJRI;
    }

    @Override
    int[] primary() {
        return new int[]{R.id.wP1, R.id.wP2};
    }

    @Override
    int[] secondary() {
        return new int[]{R.id.wS1};
    }

    @Override
    int[] accents() {
        return new int[]{R.id.wA1};
    }


    @Override
    void fill(Context c, RemoteViews rv, WCfg cfg) {
        long now = System.currentTimeMillis();
        timeFormat(rv, R.id.wP1, cfg, c, "h:mm", "HH:mm");
        rv.setTextViewText(R.id.wA1, ampm(c, cfg));
        rv.setViewVisibility(R.id.wP2, cfg.date ? View.VISIBLE : View.GONE);
        rv.setViewVisibility(R.id.wS1, cfg.date ? View.VISIBLE : View.GONE);
        rv.setViewVisibility(R.id.wChip, cfg.date ? View.VISIBLE : View.GONE);
        rv.setTextViewText(R.id.wP2, Fmt.date(c, now, "EEEE"));
        String dm = Fmt.date(c, now, "d MMMM");
        if (cfg.hijri) {
            String h = hijri(c);
            if (h != null) dm = dm + " \u00B7 " + h;
        }
        rv.setTextViewText(R.id.wS1, dm);
    }
}
