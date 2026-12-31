package com.clock.app;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.RemoteViews;

/** "Verse of the day": one short ayah chosen by date, from the cached Quran text. Tapping opens the reader on its page. */
public class WidgetQuran extends WBase {
    @Override
    int layout(boolean rtl, WCfg cfg) {
        return WLay.of(WLay.QURAN, cfg.style, rtl);
    }

    @Override
    int defaultBg() {
        return 2;
    }

    @Override
    int caps() {
        return TEXT | ACCENT | SIZE | LABEL | SOURCE | FREQ;
    }

    /** Index of the verse to show: the verse of the day, or a seeded pick for other frequencies and after "next" presses. */
    private int verse(Context c, QuranData d, WCfg cfg) {
        int off = offset(c, curId);
        if (cfg.freq == 0 && off == 0) return d.dailyVerse();
        return d.shortVerse(cfg.period(System.currentTimeMillis()) * 131L + curId * 7L + off * 29L);
    }

    @Override
    Intent target(Context c) {
        try {
            QuranData d = QuranData.peek(c);
            if (d != null) {
                int idx = verse(c, d, WCfg.load(c, curId, 0));
                return new Intent(c, QuranReaderActivity.class)
                        .putExtra(QuranReaderActivity.EXTRA_PAGE, (int) d.page[idx])
                        .putExtra(QuranReaderActivity.EXTRA_AYAH, idx)
                        .putExtra(QuranReaderActivity.EXTRA_HIGHLIGHT, true);
            }
        } catch (Throwable ignored) {
        }
        return new Intent(c, QuranActivity.class);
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
        rv.setTextViewText(R.id.wS1, c.getString(R.string.widget_quran));
        rv.setViewVisibility(R.id.wChip, cfg.label ? View.VISIBLE : View.INVISIBLE);
        String text, src;
        QuranData d = QuranData.peek(c);
        if (d == null) {
            // the Quran text is not downloaded yet: show a verse from the built-in library instead of an empty widget
            java.util.List<DhikrLib.Item> vs = DhikrLib.verses(c);
            if (vs.isEmpty()) {
                text = c.getString(R.string.quran_widget_empty);
                src = "";
            } else {
                long k = cfg.period(System.currentTimeMillis()) + offset(c, curId) + curId;
                DhikrLib.Item it = vs.get((int) Math.floorMod(k, (long) vs.size()));
                text = it.display();
                src = it.source;
            }
        } else {
            int i = verse(c, d, cfg);
            text = "\uFD3F" + d.text[i] + "\uFD3E";
            src = d.surahTitle(d.surahOf[i]) + " \u00B7 " + QuranData.ar(d.num[i]);
        }
        rv.setTextViewText(R.id.wP1, text);
        rv.setTextViewText(R.id.wA1, src);
        int vis = cfg.source && !src.isEmpty() ? View.VISIBLE : View.GONE;
        rv.setViewVisibility(R.id.wA1, vis);
        rv.setViewVisibility(R.id.wSrc, vis);
        float w = curW > 0 ? curW : 290f, h = curH > 0 ? curH : 144f;
        float pad = cfg.pad >= 0 ? cfg.pad : 16f;
        float bw = w - 2 * pad - 8f, bh = h - 2 * pad - 30f - (cfg.source ? 26f : 0f) - 14f;
        float sp = Math.max(9f, Math.min(Math.min(18f * cfg.scale() * sizeFactor, 34f), Math.max(DhikrLib.fitSp(text, bw, bh), 9)));
        rv.setTextViewTextSize(R.id.wP1, android.util.TypedValue.COMPLEX_UNIT_SP, sp);
        rv.setInt(R.id.wP1, "setMaxLines", Math.max(1, (int) (bh / (sp * 1.55f))));
        rv.setOnClickPendingIntent(R.id.wBtnNext, nextIntent(c));
        rv.setOnClickPendingIntent(R.id.wBtnShare, shareIntent(c, text + (src.isEmpty() ? "" : "\n\u2014 " + src)));
    }
}
