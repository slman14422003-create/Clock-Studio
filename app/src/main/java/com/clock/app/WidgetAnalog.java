package com.clock.app;

import android.content.Context;
import android.widget.RemoteViews;

public class WidgetAnalog extends WBase {
    @Override
    int layout(boolean rtl, WCfg cfg) {
        return WLay.ANALOG[Math.max(0, Math.min(2, cfg.style))][Math.max(0, Math.min(2, cfg.face))];
    }

    @Override
    int caps() {
        return FACE;
    }

    @Override
    void fill(Context c, RemoteViews rv, WCfg cfg) {
    }
}
