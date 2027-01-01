package com.clock.app;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.text.Layout;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristics;
import android.text.TextPaint;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import java.util.ArrayList;
import java.util.List;

final class PageShare {
    private PageShare() {
    }

    private static final int W = 1080;
    private static final float U = W / 390f;
    private static final String BASMALA = "\u0628\u0650\u0633\u0652\u0645\u0650 \u0671\u0644\u0644\u0651\u064E\u0647\u0650 \u0671\u0644\u0631\u0651\u064E\u062D\u0652\u0645\u064E\u0670\u0646\u0650 \u0671\u0644\u0631\u0651\u064E\u062D\u0650\u064A\u0645\u0650";
    private static final int MAX_RANGE = 40;

    private static final class Cfg {
        int style = 7, size = 1, spacing = 1, aspect = 0, from, to;
        boolean page = true, header = true, number = true;
        String sign = "";

        Cfg copy() {
            Cfg c = new Cfg();
            c.style = style;
            c.size = size;
            c.spacing = spacing;
            c.aspect = aspect;
            c.from = from;
            c.to = to;
            c.page = page;
            c.header = header;
            c.number = number;
            c.sign = sign;
            return c;
        }
    }

    private static final class Part {
        String banner;
        boolean basmala;
        StaticLayout lay;
    }

    private static TextPaint paint(Typeface f, int color, float size) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(f);
        p.setColor(color);
        p.setTextSize(size);
        return p;
    }

    private static List<Part> parts(QuranData d, Cfg g, int from, int to, PageArt.Style s, Typeface face, float size, int width) {
        List<Part> out = new ArrayList<>();
        float mult = g.spacing == 0 ? 1.4f : g.spacing == 2 ? 1.9f : 1.62f;
        int i = from;
        while (i < to) {
            int sur = d.surahOf[i];
            int j = i + 1;
            while (j < to && d.num[j] != 1) j++;
            Part part = new Part();
            if (d.num[i] == 1) {
                part.banner = d.surahTitle(sur);
                part.basmala = sur != 1 && sur != 9;
            }
            SpannableStringBuilder sb = new SpannableStringBuilder();
            for (int k = i; k < j; k++) {
                sb.append(d.text[k]);
                int m = sb.length();
                sb.append("\u00A0\uFD3F").append(QuranData.ar(d.num[k])).append("\uFD3E");
                sb.setSpan(new ForegroundColorSpan(s.orn), m, sb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new RelativeSizeSpan(0.8f), m, sb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.append(' ');
            }
            StaticLayout.Builder b = StaticLayout.Builder.obtain(sb, 0, sb.length(), paint(face, s.text, size), width)
                    .setAlignment(g.page ? Layout.Alignment.ALIGN_NORMAL : Layout.Alignment.ALIGN_CENTER)
                    .setTextDirection(TextDirectionHeuristics.RTL)
                    .setLineSpacing(0f, mult)
                    .setIncludePad(false)
                    .setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY)
                    .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
            if (Build.VERSION.SDK_INT >= 26 && g.page) b.setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD);
            part.lay = b.build();
            out.add(part);
            i = j;
        }
        return out;
    }

    private static float measure(List<Part> parts, float size) {
        float h = 0;
        for (Part p : parts) {
            if (p.banner != null) h += size * 2.4f;
            if (p.basmala) h += size * 1.9f;
            h += p.lay.getHeight() + size * 0.4f;
        }
        return h;
    }

    private static Bitmap render(QuranData d, Cfg g, Typeface face, float scale) {
        PageArt.Style s = PageArt.style(g.style);
        int page = d.page[g.from];
        int from = g.page ? d.pageFirst[page] : g.from;
        int to = g.page ? d.pageFirst[page + 1] : g.to + 1;
        float side = (s.inset() + 18f) * U;
        int width = (int) (W - side * 2);
        float top = (s.inset() + (s.kind == 9 ? 54f : 16f)) * U + (g.header ? 70f : 0f);
        float bottom = (s.inset() + 14f) * U + (g.number ? 74f : 0f) + (g.sign.isEmpty() ? 0f : 62f);
        int fixed = g.aspect == 1 ? 1920 : g.aspect == 2 ? 1350 : 0;
        float size = g.size == 0 ? 50f : g.size == 2 ? 70f : 60f;
        List<Part> parts = parts(d, g, from, to, s, face, size, width);
        float body = measure(parts, size);
        while (fixed > 0 && top + body + bottom > fixed && size > 30f) {
            size -= 2f;
            parts = parts(d, g, from, to, s, face, size, width);
            body = measure(parts, size);
        }
        int h = (int) Math.max(fixed > 0 ? fixed : 1350, top + body + bottom);
        Bitmap bm = Bitmap.createBitmap(Math.round(W * scale), Math.round(h * scale), Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bm);
        cv.scale(scale, scale);
        PageArt.draw(cv, s, W, h, U, 0);
        TextPaint small = paint(face, s.sub(), 40f);
        if (g.header) {
            float y = top - 30f;
            small.setTextAlign(Paint.Align.RIGHT);
            cv.drawText(d.surahTitle(d.surahOf[from]), W - side, y, small);
            small.setTextAlign(Paint.Align.LEFT);
            cv.drawText((Lang.isAr() ? "الجزء " : "Juz ") + QuranData.num(d.juz[from]), side, y, small);
            Paint l = new Paint();
            l.setColor((s.orn & 0xFFFFFF) | 0x55000000);
            cv.drawRect(side, y + 22f, W - side, y + 24f, l);
        }
        float y = top + Math.max(0, (h - top - bottom - body) / 2f);
        TextPaint center = paint(face, s.orn, size * 1.02f);
        center.setTextAlign(Paint.Align.CENTER);
        for (Part p : parts) {
            if (p.banner != null) {
                RectF r = new RectF(side, y + size * 0.25f, W - side, y + size * 2.15f);
                Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
                bg.setColor((s.orn & 0xFFFFFF) | 0x1E000000);
                cv.drawRoundRect(r, 30f, 30f, bg);
                bg.setStyle(Paint.Style.STROKE);
                bg.setStrokeWidth(3f);
                bg.setColor(s.deco);
                cv.drawRoundRect(r, 30f, 30f, bg);
                cv.drawText(p.banner, W / 2f, r.centerY() - (center.ascent() + center.descent()) / 2f, center);
                y += size * 2.4f;
            }
            if (p.basmala) {
                TextPaint bp = paint(face, s.text, size);
                bp.setTextAlign(Paint.Align.CENTER);
                cv.drawText(BASMALA, W / 2f, y + size * 1.25f, bp);
                y += size * 1.9f;
            }
            cv.save();
            cv.translate(side, y);
            p.lay.draw(cv);
            cv.restore();
            y += p.lay.getHeight() + size * 0.4f;
        }
        float fy = h - (s.inset() + 14f) * U;
        small.setTextAlign(Paint.Align.CENTER);
        if (!g.sign.isEmpty()) {
            small.setTypeface(Ui.medium());
            small.setTextSize(34f);
            cv.drawText(g.sign, W / 2f, fy - 6f, small);
            fy -= 62f;
        }
        if (g.number) {
            small.setTypeface(face);
            small.setTextSize(44f);
            String foot = g.page ? "\uFD3F " + QuranData.ar(page) + " \uFD3E"
                    : d.surahShort(d.surahOf[g.from]) + " \u00B7 " + QuranData.num(d.num[g.from])
                    + (g.to > g.from ? " - " + QuranData.num(d.num[g.to]) : "");
            cv.drawText(foot, W / 2f, fy - 8f, small);
        }
        return bm;
    }

    private static String t2(String ar, String en) {
        return Lang.isAr() ? ar : en;
    }

    private static String plain(QuranData d, Cfg g) {
        int page = d.page[g.from];
        int from = g.page ? d.pageFirst[page] : g.from;
        int to = g.page ? d.pageFirst[page + 1] : g.to + 1;
        StringBuilder sb = new StringBuilder();
        for (int k = from; k < to; k++) {
            if (d.num[k] == 1 || k == from) sb.append(k == from ? "" : "\n\n").append(d.surahTitle(d.surahOf[k])).append('\n');
            sb.append(d.text[k]).append(" \uFD3F").append(QuranData.ar(d.num[k])).append("\uFD3E ");
        }
        return sb.toString().trim();
    }

    private static TextView label(Activity a, String s) {
        TextView l = Ui.text(a, s, 13, R.color.text_secondary);
        l.setTypeface(Ui.medium());
        l.setPaddingRelative(Ui.dp(a, 4), Ui.dp(a, 12), 0, Ui.dp(a, 6));
        return l;
    }

    static View chips(Activity a, String[] labels, int current, Ui.IntCb cb) {
        LinearLayout row = new LinearLayout(a);
        TextView[] all = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            all[i] = Ui.chipView(a, labels[i], v -> {
                Ui.tick(v);
                for (int k = 0; k < all.length; k++) mark(a, all[k], k == idx);
                cb.on(idx);
            });
            mark(a, all[i], i == current);
            row.addView(all[i]);
        }
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(row);
        return hs;
    }

    static void mark(Activity a, TextView c, boolean on) {
        c.setBackground(Ui.rect(Ui.color(a, on ? R.color.glass_primary : R.color.neutral_soft), Ui.dpf(a, 100)));
        c.setTextColor(Ui.color(a, on ? R.color.on_accent : R.color.text_primary));
    }

    static View swatches(Activity a, int current, Ui.IntCb cb) {
        LinearLayout row = new LinearLayout(a);
        View[] all = new View[PageArt.STYLES.length];
        for (int i = 0; i < all.length; i++) {
            final int idx = i;
            LinearLayout cell = new LinearLayout(a);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            View v = new View(a);
            v.setBackground(PageArt.sheet(a, i, 10));
            cell.addView(v, new LinearLayout.LayoutParams(Ui.dp(a, 58), Ui.dp(a, 80)));
            TextView n = Ui.text(a, PageArt.STYLES[i].name(), 11, R.color.text_secondary);
            n.setGravity(Gravity.CENTER);
            n.setSingleLine(true);
            cell.addView(n, new LinearLayout.LayoutParams(Ui.dp(a, 68), -2));
            all[i] = cell;
            cell.setAlpha(i == current ? 1f : 0.55f);
            cell.setOnClickListener(x -> {
                Ui.tick(x);
                for (int k = 0; k < all.length; k++) all[k].setAlpha(k == idx ? 1f : 0.55f);
                cb.on(idx);
            });
            row.addView(cell);
        }
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(row);
        return hs;
    }

    private static int ri(Activity a, String k, int def, int max) {
        try {
            return Math.max(0, Math.min(max, Integer.parseInt(Store.raw(a, k))));
        } catch (Exception e) {
            return def;
        }
    }

    static void show(final Activity a, final int anchor) {
        final QuranData d = QuranData.peek(a);
        if (d == null) return;
        final Typeface face = ShareCard.face(a);
        final Cfg g = new Cfg();
        g.from = g.to = anchor;
        g.style = ri(a, "page_style", 7, PageArt.STYLES.length - 1);
        g.size = ri(a, "page_size", 1, 2);
        g.spacing = ri(a, "page_spacing", 1, 2);
        g.aspect = ri(a, "page_aspect", 0, 2);
        String saved = Store.raw(a, "share_sign");
        g.sign = saved == null ? "" : saved;
        final int[] gen = {0};
        final boolean[] busy = {false};

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(a, 18), Ui.dp(a, 14), Ui.dp(a, 18), Ui.dp(a, 8));

        final ImageView img = new ImageView(a);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(img, new LinearLayout.LayoutParams(-1, Math.min(Ui.dp(a, 270), a.getResources().getDisplayMetrics().heightPixels * 3 / 10)));

        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        sv.addView(col, new ViewGroup.LayoutParams(-1, -2));
        root.addView(sv, new LinearLayout.LayoutParams(-1, Math.min(Ui.dp(a, 250), a.getResources().getDisplayMetrics().heightPixels * 3 / 10)));

        final Runnable render = () -> {
            final int mine = ++gen[0];
            final Cfg snap = g.copy();
            img.setAlpha(0.5f);
            new Thread(() -> {
                Bitmap bm = null;
                try {
                    bm = render(d, snap, face, 0.35f);
                } catch (Throwable ignored) {
                }
                final Bitmap res = bm;
                a.runOnUiThread(() -> {
                    if (mine != gen[0] || a.isFinishing() || a.isDestroyed()) return;
                    if (res != null) img.setImageBitmap(res);
                    img.setAlpha(1f);
                });
            }, "page-preview").start();
        };

        final LinearLayout range = new LinearLayout(a);
        range.setOrientation(LinearLayout.VERTICAL);
        range.setVisibility(View.GONE);
        final TextView fromV = Ui.text(a, "", 15, R.color.text_primary);
        final TextView toV = Ui.text(a, "", 15, R.color.text_primary);
        final int surah = d.surahOf[anchor];
        final int first = d.surahs[surah].first, last = first + d.surahs[surah].ayahs - 1;
        final Runnable labels = () -> {
            fromV.setText(t2("من الآية ", "From ayah ") + QuranData.num(d.num[g.from]));
            toV.setText(t2("إلى الآية ", "To ayah ") + QuranData.num(d.num[g.to]));
        };
        for (final boolean isFrom : new boolean[]{true, false}) {
            LinearLayout r = new LinearLayout(a);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, Ui.dp(a, 8), 0, 0);
            r.addView(isFrom ? fromV : toV, new LinearLayout.LayoutParams(0, -2, 1f));
            for (final int step : new int[]{-5, -1, 1, 5}) {
                TextView b = Ui.chipView(a, (step > 0 ? "+" : "−") + QuranData.num(Math.abs(step)), v -> {
                    if (isFrom) {
                        g.from = Math.max(first, Math.min(last, g.from + step));
                        g.to = Math.max(g.from, Math.min(g.to, g.from + MAX_RANGE - 1));
                    } else {
                        g.to = Math.max(g.from, Math.min(Math.min(last, g.from + MAX_RANGE - 1), g.to + step));
                    }
                    labels.run();
                    render.run();
                });
                r.addView(b);
            }
            range.addView(r);
        }
        labels.run();

        col.addView(label(a, t2("المحتوى", "Content")));
        col.addView(chips(a, new String[]{t2("الصفحة كاملة", "Whole page"), t2("عدة آيات", "Ayah range")}, 0, i -> {
            g.page = i == 0;
            range.setVisibility(g.page ? View.GONE : View.VISIBLE);
            render.run();
        }));
        col.addView(range);
        col.addView(label(a, t2("الخلفية", "Background")));
        col.addView(swatches(a, g.style, i -> {
            g.style = i;
            Store.putRaw(a, "page_style", String.valueOf(i));
            render.run();
        }));
        col.addView(label(a, t2("المقاس", "Size")));
        col.addView(chips(a, new String[]{t2("تلقائي", "Auto"), "9:16", "4:5"}, g.aspect, i -> {
            g.aspect = i;
            Store.putRaw(a, "page_aspect", String.valueOf(i));
            render.run();
        }));
        col.addView(label(a, t2("حجم الخط", "Text size")));
        col.addView(chips(a, new String[]{t2("صغير", "Small"), t2("متوسط", "Medium"), t2("كبير", "Large")}, g.size, i -> {
            g.size = i;
            Store.putRaw(a, "page_size", String.valueOf(i));
            render.run();
        }));
        col.addView(label(a, t2("تباعد الأسطر", "Line spacing")));
        col.addView(chips(a, new String[]{t2("متقارب", "Tight"), t2("عادي", "Normal"), t2("واسع", "Wide")}, g.spacing, i -> {
            g.spacing = i;
            Store.putRaw(a, "page_spacing", String.valueOf(i));
            render.run();
        }));
        col.addView(label(a, t2("رأس الصفحة", "Header")));
        col.addView(chips(a, new String[]{t2("إظهار", "Show"), t2("إخفاء", "Hide")}, 0, i -> {
            g.header = i == 0;
            render.run();
        }));
        col.addView(label(a, t2("رقم الصفحة / المرجع", "Page number / reference")));
        col.addView(chips(a, new String[]{t2("إظهار", "Show"), t2("إخفاء", "Hide")}, 0, i -> {
            g.number = i == 0;
            render.run();
        }));
        col.addView(label(a, t2("توقيعك أو إهداء (اختياري)", "Signature (optional)")));
        final EditText sign = new EditText(a);
        sign.setSingleLine(true);
        sign.setText(g.sign);
        sign.setTextSize(15);
        sign.setTextColor(Ui.color(a, R.color.text_primary));
        sign.setHintTextColor(Ui.color(a, R.color.text_hint));
        sign.setHint(t2("اكتب هنا", "Type here"));
        col.addView(sign);
        final Runnable applySign = () -> {
            g.sign = sign.getText().toString().trim();
            Store.putRaw(a, "share_sign", g.sign);
        };
        sign.setOnEditorActionListener((v, id, e) -> {
            applySign.run();
            render.run();
            return false;
        });
        sign.setOnFocusChangeListener((v, focus) -> {
            if (!focus) {
                applySign.run();
                render.run();
            }
        });

        final AlertDialog[] dlg = new AlertDialog[1];
        final Ui.IntCb export = mode -> {
            if (mode == 4) {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) a.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("quran", plain(d, g)));
                Ui.toast(a, a.getString(R.string.quran_copied));
                return;
            }
            if (busy[0]) return;
            busy[0] = true;
            applySign.run();
            final Cfg snap = g.copy();
            new Thread(() -> {
                Uri u = null;
                boolean saved2 = false;
                try {
                    Bitmap bm = render(d, snap, face, 1f);
                    if (mode == 2) saved2 = ShareCard.saveToGallery(a, bm);
                    else u = ShareCard.save(a, bm);
                    bm.recycle();
                } catch (Throwable ignored) {
                }
                final Uri fu = u;
                final boolean ok = saved2;
                a.runOnUiThread(() -> {
                    busy[0] = false;
                    if (a.isFinishing() || a.isDestroyed()) return;
                    if (mode == 2) {
                        Ui.toast(a, a.getString(ok ? R.string.card_saved : R.string.card_failed));
                    } else if (fu == null) {
                        Ui.toast(a, a.getString(R.string.card_failed));
                    } else {
                        dlg[0].dismiss();
                        if (mode == 3) ShareCard.setWallpaper(a, fu);
                        else ShareCard.sendImage(a, fu, mode == 1);
                    }
                });
            }, "page-export").start();
        };

        String[] actions = {t2("مشاركة", "Share"), t2("واتساب", "WhatsApp"), t2("حفظ", "Save"), t2("خلفية", "Wallpaper"), t2("نسخ", "Copy")};
        LinearLayout bar = new LinearLayout(a);
        bar.setPadding(0, Ui.dp(a, 10), 0, 0);
        for (int i = 0; i < actions.length; i++) {
            final int mode = i;
            TextView b = Ui.text(a, actions[i], 13, i == 0 ? R.color.on_accent : R.color.text_primary);
            b.setTypeface(Ui.medium());
            b.setGravity(Gravity.CENTER);
            b.setSingleLine(true);
            b.setBackground(Ui.rect(Ui.color(a, i == 0 ? R.color.glass_primary : R.color.neutral_soft), Ui.dpf(a, 14)));
            Ui.press(a, b);
            b.setOnClickListener(v -> export.on(mode));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(a, 46), 1f);
            if (i < actions.length - 1) lp.setMarginEnd(Ui.dp(a, 6));
            bar.addView(b, lp);
        }
        root.addView(bar);

        dlg[0] = new Dlg(a).setView(root).create();
        dlg[0].setOnDismissListener(x -> gen[0]++);
        dlg[0].show();
        render.run();
    }
}
