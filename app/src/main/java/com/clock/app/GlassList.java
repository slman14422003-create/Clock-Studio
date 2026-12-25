package com.clock.app;

import android.app.Activity;
import android.content.DialogInterface;

/** Same calls as Dlg lists, shown as the app's glass menu. */
final class GlassList {
    private final Activity act;
    private final GlassMenu.Builder menu = GlassMenu.builder();

    GlassList(Activity act) {
        this.act = act;
    }

    GlassList setTitle(int title) {
        return this;
    }

    GlassList setTitle(CharSequence title) {
        return this;
    }

    GlassList setItems(CharSequence[] items, DialogInterface.OnClickListener click) {
        for (int i = 0; i < items.length; i++) {
            final int n = i;
            menu.add(items[i], 0, () -> click.onClick(null, n));
        }
        return this;
    }

    void show() {
        menu.show(act.findViewById(android.R.id.content));
    }

    static void choose(Activity act, int title, CharSequence[] labels, int current, Ui.IntCb cb) {
        GlassMenu.Builder b = GlassMenu.builder();
        for (int i = 0; i < labels.length; i++) {
            final int n = i;
            b.add(labels[i], i == current ? R.drawable.ic_check : 0, () -> cb.on(n));
        }
        b.show(act.findViewById(android.R.id.content));
    }
}
