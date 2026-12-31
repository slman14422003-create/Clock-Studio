package com.clock.app;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.RemoteViews;

/**
 * Dua / dhikr / saying widget. Shows one item of the library (see {@link DhikrLib}) chosen by the kinds, topic and frequency the
 * user set up. Buttons on the widget show the next item or share the current one.
 */
public class WidgetDhikr extends WBase {
    @Override
    int layout(boolean rtl, WCfg cfg) {
        return WLay.of(WLay.DHIKR, cfg.style, rtl);
    }

    @Override
    int defaultBg() {
        return 2;
    }

    @Override
    int caps() {
        return TEXT | ACCENT | SIZE | LABEL | SOURCE | DHIKR | FREQ;
    }

    @Override
    Intent target(Context c) {
        WCfg g = WCfg.load(c, curId, 0);
        return new Intent(c, AzkarActivity.class).putExtra("duas", (g.dKinds & WCfg.K_DUA) != 0 && (g.dKinds & WCfg.K_DHIKR) == 0);
    }

    @Override
    int defaultAccent(WCfg cfg) {
        if (cfg.adaptive()) return 0;
        return cfg.autoText() == 0xFFFFFFFF ? 0xFFE8C468 : 0xFF0A84FF;
    }

    @Override
    int[] primary() {
        return new int[]{R.id.wP1};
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
    void tint(RemoteViews rv, int color) {
        rv.setInt(R.id.wIcon, "setColorFilter", color);
        rv.setInt(R.id.wBtnNext, "setColorFilter", color);
        rv.setInt(R.id.wBtnShare, "setColorFilter", color);
    }

    @Override
    void fill(Context c, RemoteViews rv, WCfg cfg) {
        float w = curW > 0 ? curW : 290f, h = curH > 0 ? curH : 144f;
        float pad = cfg.pad >= 0 ? cfg.pad : 16f;
        float bw = w - 2 * pad - 8f;
        float bh = h - 2 * pad - 30f - (cfg.source ? 26f : 0f) - 14f;
        float scale = Math.max(0.7f, cfg.scale());
        DhikrLib.Item it = DhikrLib.pick(c, cfg, curId, offset(c, curId), bw / scale, bh / scale);
        String text, label, src;
        int icon;
        if (it == null) {
            text = c.getString(R.string.dhikr_empty);
            label = c.getString(R.string.widget_dhikr);
            src = "";
            icon = R.drawable.ic_dua;
        } else {
            text = it.display();
            src = it.sourceLine();
            switch (it.kind) {
                case DhikrLib.DUA:
                    label = c.getString(R.string.dhikr_label_d);
                    icon = R.drawable.ic_dua;
                    break;
                case DhikrLib.DHIKR:
                    label = c.getString(R.string.dhikr_label_a);
                    icon = R.drawable.ic_rosary;
                    break;
                case DhikrLib.MINE:
                    label = c.getString(R.string.dhikr_label_m);
                    icon = R.drawable.ic_edit;
                    break;
                default:
                    label = c.getString(it.quran ? R.string.dhikr_label_v : R.string.dhikr_label_q);
                    icon = it.quran ? R.drawable.ic_quran : R.drawable.ic_moon;
            }
        }
        rv.setTextViewText(R.id.wP1, text);
        rv.setTextViewText(R.id.wS1, label);
        rv.setImageViewResource(R.id.wIcon, icon);
        rv.setViewVisibility(R.id.wChip, cfg.label ? View.VISIBLE : View.INVISIBLE);
        rv.setTextViewText(R.id.wA1, src);
        int vis = cfg.source && !src.isEmpty() ? View.VISIBLE : View.GONE;
        rv.setViewVisibility(R.id.wA1, vis);
        rv.setViewVisibility(R.id.wSrc, vis);
        fit(rv, text, bw, bh, cfg);
        rv.setOnClickPendingIntent(R.id.wBtnNext, nextIntent(c));
        rv.setOnClickPendingIntent(R.id.wBtnShare, shareIntent(c, it == null ? text : it.shareText()));
    }

    /** Biggest font that lets the text fit the free area of the widget, never above the size the user asked for. */
    private void fit(RemoteViews rv, String text, float bw, float bh, WCfg cfg) {
        float wish = 18f * cfg.scale() * sizeFactor;
        int fit = DhikrLib.fitSp(text, bw, bh);
        float sp = Math.max(9f, Math.min(Math.min(wish, 34f), Math.max(fit, 9)));
        int lines = Math.max(1, (int) (bh / (sp * 1.55f)));
        rv.setTextViewTextSize(R.id.wP1, android.util.TypedValue.COMPLEX_UNIT_SP, sp);
        rv.setInt(R.id.wP1, "setMaxLines", lines);
    }
}
