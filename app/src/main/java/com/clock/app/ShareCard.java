package com.clock.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.Random;

/**
 * Renders an ayah as a 9:16 card (WhatsApp status size) in one of several ornamented templates and colour themes,
 * and hands it to WhatsApp or the system share sheet.
 */
final class ShareCard {
    private ShareCard() {
    }

    static int W = 1080, H = 1920;
    private static float SIZE_K = 1f;
    private static final int BG0 = 0, BG1 = 1, GLOW = 2, ORN = 3, TXT = 4, SUB = 5, LIGHT = 6;

    private static int[] dark(int a, int b, int c, int d) {
        return new int[]{a, b, c, d, 0xFFFFFFFF, d, 0};
    }

    private static int[] light(int a, int b, int c, int d, int text) {
        return new int[]{a, b, c, d, text, d, 1};
    }

    private static final int[][] THEMES = {
            dark(0xFF06231F, 0xFF0E6B57, 0xFF39D3A6, 0xFFF2D58B),
            dark(0xFF070B1C, 0xFF1D3A8A, 0xFF6C9BFF, 0xFFBFD4FF),
            dark(0xFF21160A, 0xFF8A5A14, 0xFFF0B84A, 0xFFFFE3A3),
            dark(0xFF1E0A24, 0xFF8E2C5C, 0xFFFF7BA9, 0xFFFFD0E1),
            dark(0xFF000000, 0xFF2B2B30, 0xFF8E8E93, 0xFFE5E5EA),
            dark(0xFF03171C, 0xFF0B6E7A, 0xFF3FD7E8, 0xFFCFF8FF),
            dark(0xFF140A2A, 0xFF5B2DB0, 0xFFB48CFF, 0xFFE6D9FF),
            dark(0xFF2A0610, 0xFF8C1B2F, 0xFFFF6B7D, 0xFFFFD6B0),
            dark(0xFF0A1A0C, 0xFF2F6B2C, 0xFF8BE07F, 0xFFEAF5C8),
            dark(0xFF021526, 0xFF0D4C92, 0xFF59C1FF, 0xFFFFF1C2),
            dark(0xFF2B0F1B, 0xFFE2552C, 0xFFFFC46B, 0xFFFFF0D2),
            dark(0xFF0A0D2E, 0xFF3730A3, 0xFF818CF8, 0xFFFDE68A),
            light(0xFFFBF3E2, 0xFFEBD9B4, 0xFFC9A24B, 0xFF9A6B1F, 0xFF2E2112),
            light(0xFFF2FBF7, 0xFFCDEFE2, 0xFF3BBF93, 0xFF0E7A5A, 0xFF0B2B22),
            light(0xFFF0F7FF, 0xFFC7DEFA, 0xFF5E9BEF, 0xFF1F5FBF, 0xFF0D2240),
            light(0xFFFFF3F6, 0xFFF9CFDC, 0xFFEC6F98, 0xFFB0305F, 0xFF3B0F20)
    };

    private static final int[] TPL_LABELS = {
            R.string.tpl_glass, R.string.tpl_frame, R.string.tpl_star, R.string.tpl_mosque,
            R.string.tpl_floral, R.string.tpl_arch, R.string.tpl_lantern, R.string.tpl_minimal
    };

    static int themeCount() {
        return THEMES.length;
    }

    private static final int BASE_TPL = 8;
    private static final String[][] NEW_TPL = {
            {"ليل ونجوم", "Starry night"}, {"أمواج", "Waves"}, {"شبكة هندسية", "Geometric"},
            {"بطاقة ورقية", "Paper card"}, {"شريط", "Bands"}, {"دائرة", "Circle"}
    };

    static int templateCount() {
        return BASE_TPL + NEW_TPL.length;
    }

    static String tplLabel(Activity a, int i) {
        if (i < BASE_TPL) return a.getString(TPL_LABELS[i]);
        return NEW_TPL[i - BASE_TPL][Lang.isAr() ? 0 : 1];
    }

    /** Templates drawn with fixed positions only fit the tall status size. */
    static boolean fits(int tpl, int aspect) {
        if (aspect == 0) return true;
        return tpl != 3 && tpl != 4 && tpl != 5 && tpl != 6;
    }

    /** What the person chose besides template and colour. */
    static final class Opt {
        final int aspect, bg, size, color;
        final boolean brackets;

        Opt(int aspect, int bg, int size, int color, boolean brackets) {
            this.aspect = aspect;
            this.bg = bg;
            this.size = size;
            this.color = color;
            this.brackets = brackets;
        }

        static final Opt DEFAULT = new Opt(0, 0, 1, 0, false);
    }

    private static int ri(Activity a, String k, int def) {
        try {
            String v = Store.raw(a, k);
            return v == null || v.isEmpty() ? def : Integer.parseInt(v);
        } catch (Exception e) {
            return def;
        }
    }

    private static Opt loadOpt(Activity a) {
        return new Opt(Math.max(0, Math.min(2, ri(a, "share_aspect", 0))), Math.max(0, Math.min(4, ri(a, "share_bg", 0))),
                Math.max(0, Math.min(2, ri(a, "share_size", 1))), Math.max(0, Math.min(3, ri(a, "share_color", 0))), ri(a, "share_br", 0) == 1);
    }

    private static void saveOpt(Activity a, Opt o) {
        Store.putRaw(a, "share_aspect", String.valueOf(o.aspect));
        Store.putRaw(a, "share_bg", String.valueOf(o.bg));
        Store.putRaw(a, "share_size", String.valueOf(o.size));
        Store.putRaw(a, "share_color", String.valueOf(o.color));
        Store.putRaw(a, "share_br", o.brackets ? "1" : "0");
    }

    static int themeColor(int t) {
        return THEMES[Math.floorMod(t, THEMES.length)][BG1];
    }

    static Typeface face(Activity a) {
        try {
            return Typeface.createFromAsset(a.getAssets(), "fonts/quran.ttf");
        } catch (Throwable e) {
            return Typeface.SERIF;
        }
    }

    // ------------------------------------------------------------------ drawing helpers

    private static int orn(int[] t, int alpha) {
        return (alpha << 24) | (t[ORN] & 0xFFFFFF);
    }

    private static int glow(int[] t, int alpha) {
        return (alpha << 24) | (t[GLOW] & 0xFFFFFF);
    }

    private static Paint fill(int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        return p;
    }

    private static Paint line(int color, float width) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(color);
        return p;
    }

    private static Path star(float cx, float cy, float ro, float ri, int pts, float rot) {
        Path s = new Path();
        for (int i = 0; i < pts * 2; i++) {
            double ang = rot + Math.PI * i / pts - Math.PI / 2.0;
            float r = i % 2 == 0 ? ro : ri;
            float x = cx + (float) (r * Math.cos(ang)), y = cy + (float) (r * Math.sin(ang));
            if (i == 0) s.moveTo(x, y);
            else s.lineTo(x, y);
        }
        s.close();
        return s;
    }

    private static void diamond(Canvas cv, Paint p, float x, float y, float r) {
        Path d = new Path();
        d.moveTo(x, y - r);
        d.lineTo(x + r * 0.72f, y);
        d.lineTo(x, y + r);
        d.lineTo(x - r * 0.72f, y);
        d.close();
        cv.drawPath(d, p);
    }

    private static void divider(Canvas cv, int[] t, float cx, float y, float half) {
        int c = t[ORN] & 0xFFFFFF;
        Paint p = fill(0);
        p.setShader(new LinearGradient(cx - half, 0, cx + half, 0, new int[]{c, (0xB0 << 24) | c, c}, null, Shader.TileMode.CLAMP));
        cv.drawRect(cx - half, y, cx + half, y + 2.5f, p);
        Paint d = fill((0xFF << 24) | c);
        diamond(cv, d, cx, y + 1.2f, 14f);
        diamond(cv, d, cx - half * 0.55f, y + 1.2f, 7f);
        diamond(cv, d, cx + half * 0.55f, y + 1.2f, 7f);
    }

    private static void medallion(Canvas cv, int[] t, float cx, float cy, float r) {
        cv.drawCircle(cx, cy, r, fill(t[BG0]));
        cv.drawCircle(cx, cy, r, line(orn(t, 0xE0), 5f));
        cv.drawCircle(cx, cy, r * 0.82f, line(orn(t, 0x80), 2f));
        cv.drawPath(star(cx, cy, r * 0.62f, r * 0.34f, 8, 0f), line(orn(t, 0xF0), 4f));
        cv.drawCircle(cx, cy, r * 0.1f, fill(orn(t, 0xF0)));
    }

    private static void crescent(Canvas cv, Paint p, float cx, float cy, float r) {
        Path a = new Path();
        a.addCircle(cx, cy, r, Path.Direction.CW);
        Path b = new Path();
        b.addCircle(cx + r * 0.42f, cy - r * 0.1f, r * 0.86f, Path.Direction.CW);
        a.op(b, Path.Op.DIFFERENCE);
        cv.drawPath(a, p);
    }

    private static void scatter(Canvas cv, int[] t, long seed, int n, float yMin, float yMax) {
        Random r = new Random(seed);
        for (int i = 0; i < n; i++) {
            float x = r.nextFloat() * W, y = yMin + r.nextFloat() * (yMax - yMin);
            float rad = 4f + r.nextFloat() * 9f;
            cv.drawPath(star(x, y, rad, rad * 0.4f, 4, 0f), fill(orn(t, 0x30 + r.nextInt(0x60))));
        }
    }

    private static void background(Canvas cv, int[] t, int style) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (style == 1) {
            cv.drawColor(t[BG0]);
            p.setShader(new RadialGradient(W / 2f, H * 0.4f, Math.max(W, H) * 0.8f, glow(t, 0x40), glow(t, 0), Shader.TileMode.CLAMP));
            cv.drawRect(0, 0, W, H, p);
            return;
        }
        p.setShader(new LinearGradient(0, 0, W, H, new int[]{t[BG0], t[BG1], t[BG0]}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, W, H, p);
        int ga = t[LIGHT] == 1 ? 0x55 : 0x66;
        if (style == 2) {
            float m = Math.max(W, H);
            int[] cols = {glow(t, 0x90), orn(t, 0x70), glow(t, 0x60), orn(t, 0x50)};
            float[][] pos = {{0.15f, 0.12f}, {0.9f, 0.35f}, {0.2f, 0.7f}, {0.85f, 0.92f}};
            for (int i = 0; i < 4; i++) {
                p.setShader(new RadialGradient(W * pos[i][0], H * pos[i][1], m * 0.5f, cols[i], cols[i] & 0xFFFFFF, Shader.TileMode.CLAMP));
                cv.drawRect(0, 0, W, H, p);
            }
            return;
        }
        p.setShader(new RadialGradient(W * 0.85f, H * 0.12f, 620f, glow(t, ga), glow(t, 0), Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, W, H, p);
        p.setShader(new RadialGradient(W * 0.1f, H * 0.9f, 700f, orn(t, 0x40), orn(t, 0), Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, W, H, p);
        if (style == 3) {
            Paint d = fill(orn(t, 0x26));
            for (float y = 40f; y < H; y += 54f) {
                for (float x = ((int) (y / 54f)) % 2 == 0 ? 40f : 67f; x < W; x += 54f) cv.drawCircle(x, y, 3.2f, d);
            }
        } else if (style == 4) {
            Paint l = line(orn(t, 0x1C), 3f);
            for (float k = -H; k < W; k += 64f) cv.drawLine(k, 0f, k + H, H, l);
        }
    }

    private static TextPaint textPaint(Typeface face, int[] t) {
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setTypeface(face);
        tp.setColor(t[TXT]);
        if (t[LIGHT] == 0) tp.setShadowLayer(10f, 0f, 4f, 0x55000000);
        return tp;
    }

    private static StaticLayout build(String text, TextPaint tp, int w, int maxLines) {
        StaticLayout.Builder b = StaticLayout.Builder.obtain(text, 0, text.length(), tp, w)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(0f, 1.7f)
                .setIncludePad(false)
                .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                .setTextDirection(android.text.TextDirectionHeuristics.RTL);
        if (maxLines != Integer.MAX_VALUE) {
            b.setMaxLines(maxLines);
            b.setEllipsize(TextUtils.TruncateAt.END);
        }
        return b.build();
    }

    private static final class Block {
        StaticLayout lay;
        float header, footer, total;
    }

    private static Block layout(String text, Typeface face, int[] t, float textW, float maxH, boolean pill) {
        Block b = new Block();
        b.header = pill ? 150f : 100f;
        b.footer = 170f;
        float maxText = maxH - b.header - b.footer;
        TextPaint tp = textPaint(face, t);
        StaticLayout lay = null;
        for (float size = 78f * SIZE_K; size >= 30f; size -= 2f) {
            tp.setTextSize(size);
            lay = build(text, tp, (int) textW, Integer.MAX_VALUE);
            if (lay.getHeight() <= maxText) break;
        }
        if (lay.getHeight() > maxText) {
            lay = build(text, tp, (int) textW, Math.max(3, (int) (maxText / (tp.getTextSize() * 1.7f))));
        }
        b.lay = lay;
        b.total = b.header + lay.getHeight() + b.footer;
        return b;
    }

    private static void drawBlock(Canvas cv, Block b, int[] t, Typeface face, String surah, String ayahNo, RectF area, float top, boolean pill) {
        float cx = area.centerX();
        TextPaint hp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        hp.setTypeface(face);
        hp.setTextSize(58f);
        hp.setColor(t[SUB]);
        hp.setTextAlign(Paint.Align.CENTER);
        if (pill) {
            float pillW = Math.min(area.width() - 20f, hp.measureText(surah) + 150f);
            RectF r = new RectF(cx - pillW / 2f, top + 26f, cx + pillW / 2f, top + 122f);
            cv.drawRoundRect(r, 48f, 48f, fill(t[LIGHT] == 1 ? Color.argb(0x22, 0, 0, 0) : Color.argb(0x30, 255, 255, 255)));
            cv.drawRoundRect(r, 48f, 48f, line(orn(t, 0x90), 2f));
            cv.drawText(surah, cx, r.centerY() - (hp.ascent() + hp.descent()) / 2f, hp);
        } else {
            cv.drawText(surah, cx, top + 60f - (hp.ascent() + hp.descent()) / 2f, hp);
        }
        cv.save();
        cv.translate(area.left, top + b.header);
        b.lay.draw(cv);
        cv.restore();

        float fy = top + b.header + b.lay.getHeight() + 46f;
        divider(cv, t, cx, fy, area.width() * 0.36f);
        TextPaint rp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        rp.setTypeface(Ui.medium());
        rp.setTextSize(44f);
        rp.setColor(t[SUB]);
        rp.setTextAlign(Paint.Align.CENTER);
        cv.drawText(surah + "  \u00B7  " + ayahNo, cx, fy + 100f, rp);
    }

    private static void centered(Canvas cv, Block b, int[] t, Typeface face, String surah, String ayahNo, RectF area, boolean pill) {
        drawBlock(cv, b, t, face, surah, ayahNo, area, area.top + (area.height() - b.total) / 2f, pill);
    }

    // ------------------------------------------------------------------ templates

    private static void tplGlass(Canvas cv, int[] t, Typeface face, String surah, String ayahNo, String text) {
        float margin = 78f, pad = 70f;
        float cardW = W - margin * 2f;
        Block b = layout(text, face, t, cardW - pad * 2f, H - (H > 1500 ? 520f : 230f), true);
        float cardH = b.total + 40f;
        float top = (H - cardH) / 2f;
        RectF card = new RectF(margin, top, margin + cardW, top + cardH);
        float rad = 72f;
        for (int i = 4; i >= 1; i--) {
            cv.drawRoundRect(card, rad, rad, line(glow(t, 0x10 / i), i * 10f));
        }
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean lt = t[LIGHT] == 1;
        f.setShader(new LinearGradient(0, card.top, 0, card.bottom,
                new int[]{Color.argb(lt ? 0x99 : 0x3A, 255, 255, 255), Color.argb(lt ? 0x44 : 0x14, 255, 255, 255), Color.argb(lt ? 0x70 : 0x26, 255, 255, 255)},
                new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        cv.drawRoundRect(card, rad, rad, f);
        Paint e = line(0, 2.5f);
        e.setShader(new LinearGradient(0, card.top, 0, card.bottom,
                new int[]{Color.argb(0xB0, 255, 255, 255), Color.argb(0x30, 255, 255, 255), Color.argb(0x60, 255, 255, 255)},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        cv.drawRoundRect(card, rad, rad, e);
        if (lt) cv.drawRoundRect(card, rad, rad, line(orn(t, 0x40), 2f));
        RectF area = new RectF(card.left + pad, card.top, card.right - pad, card.bottom);
        drawBlock(cv, b, t, face, surah, ayahNo, area, card.top + 20f, true);
    }

    private static void cornerOrn(Canvas cv, int[] t, float x, float y, float sx, float sy, float size) {
        cv.save();
        cv.translate(x, y);
        cv.scale(sx, sy);
        Paint p = line(orn(t, 0xE0), 4f);
        float[] rs = {size, size * 0.72f, size * 0.44f};
        for (float r : rs) cv.drawArc(new RectF(-r, -r, r, r), 0f, 90f, false, p);
        float k = size * 0.58f / 1.4142f;
        cv.drawPath(star(k, k, size * 0.17f, size * 0.07f, 8, 0f), fill(orn(t, 0xF0)));
        cv.drawLine(size, 0f, size * 1.45f, 0f, p);
        cv.drawLine(0f, size, 0f, size * 1.45f, p);
        cv.drawCircle(size * 1.55f, 0f, 6f, fill(orn(t, 0xE0)));
        cv.drawCircle(0f, size * 1.55f, 6f, fill(orn(t, 0xE0)));
        cv.restore();
    }

    private static void tplFrame(Canvas cv, int[] t, Typeface face, String surah, String ayahNo, String text) {
        RectF outer = new RectF(54f, 54f, W - 54f, H - 54f);
        RectF inner = new RectF(outer);
        inner.inset(26f, 26f);
        cv.drawRoundRect(inner, 18f, 18f, fill(t[LIGHT] == 1 ? Color.argb(0x40, 255, 255, 255) : Color.argb(0x0E, 255, 255, 255)));
        cv.drawRoundRect(outer, 18f, 18f, line(orn(t, 0xF0), 7f));
        cv.drawRoundRect(inner, 12f, 12f, line(orn(t, 0xA0), 2.5f));
        Paint d = fill(orn(t, 0xB0));
        for (float x = 300f; x <= W - 300f; x += 70f) {
            diamond(cv, d, x, 66f, 5f);
            diamond(cv, d, x, H - 66f, 5f);
        }
        for (float y = 400f; y <= H - 400f; y += 70f) {
            diamond(cv, d, 66f, y, 5f);
            diamond(cv, d, W - 66f, y, 5f);
        }
        cornerOrn(cv, t, 84f, 84f, 1f, 1f, 150f);
        cornerOrn(cv, t, W - 84f, 84f, -1f, 1f, 150f);
        cornerOrn(cv, t, 84f, H - 84f, 1f, -1f, 150f);
        cornerOrn(cv, t, W - 84f, H - 84f, -1f, -1f, 150f);
        medallion(cv, t, W / 2f, 54f, 66f);
        medallion(cv, t, W / 2f, H - 54f, 66f);
        float vi = H > 1500 ? 260f : 190f;
        RectF area = new RectF(170f, vi, W - 170f, H - vi);
        centered(cv, layout(text, face, t, area.width(), area.height(), true), t, face, surah, ayahNo, area, true);
    }

    private static void starPattern(Canvas cv, int[] t, float cell) {
        Paint p = line(orn(t, 0x2A), 3f);
        Paint f = fill(orn(t, 0x20));
        int row = 0;
        for (float y = -cell / 2f; y < H + cell; y += cell * 0.5f, row++) {
            float off = row % 2 == 0 ? 0f : cell * 0.5f;
            for (float x = -cell + off; x < W + cell; x += cell) {
                cv.drawPath(star(x, y, cell * 0.36f, cell * 0.2f, 8, 0f), p);
                diamond(cv, f, x + cell * 0.5f, y, cell * 0.08f);
            }
        }
    }

    private static void tplStar(Canvas cv, int[] t, Typeface face, String surah, String ayahNo, String text) {
        starPattern(cv, t, 190f);
        Block b = layout(text, face, t, W - 200f - 110f, H - (H > 1500 ? 700f : 250f), true);
        float cardH = b.total + 90f;
        RectF card = new RectF(100f, (H - cardH) / 2f, W - 100f, (H + cardH) / 2f);
        cv.drawRoundRect(card, 56f, 56f, fill((t[LIGHT] == 1 ? 0xEE : 0xE4) << 24 | (t[BG0] & 0xFFFFFF)));
        cv.drawRoundRect(card, 56f, 56f, line(orn(t, 0xE6), 5f));
        RectF in = new RectF(card);
        in.inset(18f, 18f);
        cv.drawRoundRect(in, 42f, 42f, line(orn(t, 0x80), 2f));
        medallion(cv, t, W / 2f, card.top, 60f);
        medallion(cv, t, W / 2f, card.bottom, 60f);
        RectF area = new RectF(card.left + 55f, card.top, card.right - 55f, card.bottom);
        drawBlock(cv, b, t, face, surah, ayahNo, area, card.top + 22f, true);
    }

    private static void dome(Path pa, float cx, float baseY, float r) {
        pa.moveTo(cx - r, baseY);
        pa.cubicTo(cx - r, baseY - r * 1.05f, cx - r * 0.45f, baseY - r * 1.45f, cx, baseY - r * 1.75f);
        pa.cubicTo(cx + r * 0.45f, baseY - r * 1.45f, cx + r, baseY - r * 1.05f, cx + r, baseY);
        pa.close();
    }

    private static void minaret(Path pa, float cx, float baseY, float topY, float w) {
        pa.addRect(cx - w / 2f, topY + 110f, cx + w / 2f, baseY, Path.Direction.CW);
        pa.addRect(cx - w * 0.85f, topY + 150f, cx + w * 0.85f, topY + 176f, Path.Direction.CW);
        pa.addRect(cx - w * 0.62f, topY + 90f, cx + w * 0.62f, topY + 112f, Path.Direction.CW);
        pa.moveTo(cx - w * 0.62f, topY + 90f);
        pa.lineTo(cx, topY);
        pa.lineTo(cx + w * 0.62f, topY + 90f);
        pa.close();
    }

    private static void tplMosque(Canvas cv, int[] t, Typeface face, String surah, String ayahNo, String text) {
        scatter(cv, t, 11L, 34, 40f, H * 0.62f);
        crescent(cv, fill(orn(t, 0xE0)), 880f, 250f, 62f);
        Path far = new Path();
        dome(far, 300f, H - 360f, 150f);
        dome(far, 790f, H - 360f, 150f);
        far.addRect(0f, H - 360f, W, H, Path.Direction.CW);
        cv.drawPath(far, fill(orn(t, 0x26)));
        Path near = new Path();
        dome(near, 540f, H - 380f, 230f);
        dome(near, 150f, H - 330f, 105f);
        dome(near, 930f, H - 330f, 105f);
        minaret(near, 330f, H - 380f, H - 880f, 50f);
        minaret(near, 750f, H - 380f, H - 880f, 50f);
        near.addRect(0f, H - 380f, W, H, Path.Direction.CW);
        cv.drawPath(near, fill(orn(t, 0x4A)));
        cv.drawPath(near, line(orn(t, 0x90), 3f));
        crescent(cv, fill(orn(t, 0xF0)), 540f, H - 380f - 402f - 34f, 30f);
        Paint win = fill(glow(t, 0xA0));
        float[] xs = {120f, 250f, 430f, 650f, 830f, 960f};
        for (float x : xs) cv.drawRoundRect(new RectF(x - 18f, H - 300f, x + 18f, H - 220f), 18f, 18f, win);
        cv.drawRect(0f, H - 150f, W, H, fill(orn(t, 0x30)));
        RectF area = new RectF(100f, 300f, W - 100f, 1040f);
        centered(cv, layout(text, face, t, area.width(), area.height(), true), t, face, surah, ayahNo, area, true);
    }

    private static void leaf(Canvas cv, Paint f, Paint s, float x, float y, float deg, float len) {
        cv.save();
        cv.translate(x, y);
        cv.rotate(deg);
        Path l = new Path();
        l.moveTo(0f, 0f);
        l.quadTo(len * 0.5f, -len * 0.38f, len, 0f);
        l.quadTo(len * 0.5f, len * 0.38f, 0f, 0f);
        cv.drawPath(l, f);
        cv.drawLine(0f, 0f, len * 0.9f, 0f, s);
        cv.restore();
    }

    private static void flower(Canvas cv, int[] t, float cx, float cy, float r) {
        Paint f = fill(orn(t, 0x66));
        Paint s = line(orn(t, 0xC0), 2.5f);
        for (int i = 0; i < 8; i++) {
            cv.save();
            cv.translate(cx, cy);
            cv.rotate(i * 45f);
            RectF o = new RectF(-r * 0.26f, -r, r * 0.26f, -r * 0.12f);
            cv.drawOval(o, f);
            cv.drawOval(o, s);
            cv.restore();
        }
        cv.drawCircle(cx, cy, r * 0.2f, fill(orn(t, 0xF0)));
    }

    private static void vine(Canvas cv, int[] t, Path path, float width, float leafLen, float from, float to, float step) {
        Paint s = line(orn(t, 0xC0), width);
        Paint lf = fill(orn(t, 0x5A));
        Paint ls = line(orn(t, 0x90), 2f);
        cv.drawPath(path, s);
        PathMeasure pm = new PathMeasure(path, false);
        float len = pm.getLength();
        float[] pos = new float[2], tan = new float[2];
        int k = 0;
        for (float f = from; f <= to; f += step, k++) {
            pm.getPosTan(len * f, pos, tan);
            float deg = (float) Math.toDegrees(Math.atan2(tan[1], tan[0]));
            leaf(cv, lf, ls, pos[0], pos[1], deg + (k % 2 == 0 ? -55f : 55f), leafLen);
        }
    }

    private static void floralCorner(Canvas cv, int[] t) {
        Path main = new Path();
        main.moveTo(24f, 600f);
        main.cubicTo(24f, 250f, 250f, 24f, 600f, 24f);
        vine(cv, t, main, 5f, 62f, 0.06f, 0.94f, 0.08f);
        Path inner = new Path();
        inner.moveTo(86f, 430f);
        inner.cubicTo(86f, 230f, 230f, 86f, 430f, 86f);
        vine(cv, t, inner, 3.5f, 42f, 0.1f, 0.9f, 0.13f);
        flower(cv, t, 130f, 130f, 66f);
        flower(cv, t, 40f, 470f, 32f);
        flower(cv, t, 470f, 40f, 32f);
        flower(cv, t, 330f, 210f, 22f);
        flower(cv, t, 210f, 330f, 22f);
    }

    private static void tplFloral(Canvas cv, int[] t, Typeface face, String surah, String ayahNo, String text) {
        float[][] c = {{0f, 0f, 1f, 1f}, {W, 0f, -1f, 1f}, {0f, H, 1f, -1f}, {W, H, -1f, -1f}};
        for (float[] k : c) {
            cv.save();
            cv.translate(k[0], k[1]);
            cv.scale(k[2], k[3]);
            floralCorner(cv, t);
            cv.restore();
        }
        divider(cv, t, W / 2f, 210f, 260f);
        divider(cv, t, W / 2f, H - 210f, 260f);
        RectF area = new RectF(170f, 400f, W - 170f, H - 400f);
        centered(cv, layout(text, face, t, area.width(), area.height(), true), t, face, surah, ayahNo, area, true);
    }

    private static Path archPath() {
        Path a = new Path();
        a.moveTo(100f, H - 200f);
        a.lineTo(100f, 780f);
        a.cubicTo(100f, 540f, 400f, 470f, 540f, 250f);
        a.cubicTo(680f, 470f, 980f, 540f, 980f, 780f);
        a.lineTo(980f, H - 200f);
        a.close();
        return a;
    }

    private static void tplArch(Canvas cv, int[] t, Typeface face, String surah, String ayahNo, String text) {
        scatter(cv, t, 5L, 16, 30f, 240f);
        Path arch = archPath();
        cv.drawPath(arch, fill(t[LIGHT] == 1 ? Color.argb(0x66, 255, 255, 255) : Color.argb(0x16, 255, 255, 255)));
        cv.drawPath(arch, line(orn(t, 0xF0), 7f));
        float cy = (250f + H - 200f) / 2f;
        float[] sc = {0.94f, 0.88f};
        int[] al = {0xA0, 0x55};
        for (int i = 0; i < sc.length; i++) {
            cv.save();
            cv.scale(sc[i], sc[i], W / 2f, cy);
            cv.drawPath(arch, line(orn(t, al[i]), i == 0 ? 3.5f : 2.5f));
            cv.restore();
        }
        lantern(cv, t, W / 2f, 120f, 0.62f);
        Paint d = fill(orn(t, 0xC0));
        for (float x = 130f; x <= W - 130f; x += 64f) diamond(cv, d, x, H - 150f, 7f);
        cv.drawLine(100f, H - 200f, W - 100f, H - 200f, line(orn(t, 0xE0), 5f));
        RectF area = new RectF(190f, 640f, W - 190f, H - 330f);
        centered(cv, layout(text, face, t, area.width(), area.height(), true), t, face, surah, ayahNo, area, true);
    }

    private static void lantern(Canvas cv, int[] t, float cx, float hang, float s) {
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
        g.setShader(new RadialGradient(cx, hang + 140f * s, 300f * s, glow(t, 0x70), glow(t, 0), Shader.TileMode.CLAMP));
        cv.drawCircle(cx, hang + 140f * s, 300f * s, g);
        cv.drawLine(cx, -10f, cx, hang, line(orn(t, 0xC0), 4f * s + 1f));
        Path cap = new Path();
        cap.moveTo(cx - 36f * s, hang + 42f * s);
        cap.lineTo(cx, hang);
        cap.lineTo(cx + 36f * s, hang + 42f * s);
        cap.close();
        cv.drawPath(cap, fill(orn(t, 0xE6)));
        Path body = new Path();
        body.moveTo(cx - 52f * s, hang + 42f * s);
        body.lineTo(cx + 52f * s, hang + 42f * s);
        body.cubicTo(cx + 90f * s, hang + 120f * s, cx + 90f * s, hang + 190f * s, cx + 52f * s, hang + 252f * s);
        body.lineTo(cx - 52f * s, hang + 252f * s);
        body.cubicTo(cx - 90f * s, hang + 190f * s, cx - 90f * s, hang + 120f * s, cx - 52f * s, hang + 42f * s);
        body.close();
        cv.drawPath(body, fill(glow(t, 0x66)));
        cv.drawPath(body, line(orn(t, 0xF0), 4f * s + 1f));
        Paint rib = line(orn(t, 0xA0), 2.5f * s + 0.5f);
        for (int side = -1; side <= 1; side += 2) {
            Path r = new Path();
            r.moveTo(cx + side * 26f * s, hang + 42f * s);
            r.quadTo(cx + side * 66f * s, hang + 147f * s, cx + side * 26f * s, hang + 252f * s);
            cv.drawPath(r, rib);
        }
        cv.drawLine(cx, hang + 42f * s, cx, hang + 252f * s, rib);
        cv.drawRoundRect(new RectF(cx - 58f * s, hang + 252f * s, cx + 58f * s, hang + 274f * s), 8f * s, 8f * s, fill(orn(t, 0xE6)));
        cv.drawLine(cx, hang + 274f * s, cx, hang + 334f * s, line(orn(t, 0xC0), 3f * s + 0.5f));
        cv.drawCircle(cx, hang + 338f * s, 8f * s, fill(orn(t, 0xE6)));
    }

    private static void tplLantern(Canvas cv, int[] t, Typeface face, String surah, String ayahNo, String text) {
        scatter(cv, t, 23L, 44, 20f, H - 100f);
        lantern(cv, t, 360f, 20f, 0.55f);
        lantern(cv, t, 730f, 10f, 0.6f);
        lantern(cv, t, 190f, 70f, 1f);
        lantern(cv, t, 890f, 50f, 0.92f);
        lantern(cv, t, 540f, 190f, 1.2f);
        Paint d = fill(orn(t, 0xC0));
        for (float x = 150f; x <= W - 150f; x += 64f) diamond(cv, d, x, H - 140f, 7f);
        cv.drawLine(110f, H - 190f, W - 110f, H - 190f, line(orn(t, 0xA0), 3f));
        RectF area = new RectF(110f, 700f, W - 110f, H - 240f);
        centered(cv, layout(text, face, t, area.width(), area.height(), true), t, face, surah, ayahNo, area, true);
    }

    private static void tplMinimal(Canvas cv, int[] t, Typeface face, String surah, String ayahNo, String text) {
        float[] rs = {420f, 580f, 740f};
        for (float r : rs) cv.drawCircle(W / 2f, H / 2f, r, line(orn(t, 0x22), 2f));
        final float dy = H > 1500 ? 230f : 140f;
        for (int i = 0; i < 2; i++) {
            float y = i == 0 ? dy : H - dy;
            Paint p = line(0, 3f);
            p.setShader(new LinearGradient(120f, 0, W - 120f, 0, new int[]{orn(t, 0), orn(t, 0xB0), orn(t, 0)}, null, Shader.TileMode.CLAMP));
            cv.drawLine(120f, y, W - 120f, y, p);
            cv.drawCircle(W / 2f, y, 44f, fill(t[BG0]));
            cv.drawPath(star(W / 2f, y, 36f, 20f, 8, 0f), line(orn(t, 0xF0), 4f));
        }
        RectF area = new RectF(110f, dy + 100f, W - 110f, H - dy - 100f);
        centered(cv, layout(text, face, t, area.width(), area.height(), false), t, face, surah, ayahNo, area, false);
    }

    private static void tplNight(Canvas cv, int[] t, Typeface face, String surah, String ayahNo, String text) {
        scatter(cv, t, 41L, 80, 20f, H - 20f);
        crescent(cv, fill(orn(t, 0xF0)), W * 0.8f, H * 0.1f + 60f, H > 1500 ? 70f : 52f);
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
        g.setShader(new LinearGradient(0, H * 0.7f, 0, H, glow(t, 0), glow(t, 0x55), Shader.TileMode.CLAMP));
        cv.drawRect(0, H * 0.7f, W, H, g);
        RectF area = new RectF(110f, H * 0.2f, W - 110f, H * 0.82f);
        centered(cv, layout(text, face, t, area.width(), area.height(), true), t, face, surah, ayahNo, area, true);
    }

    private static void tplWaves(Canvas cv, int[] t, Typeface face, String surah, String ayahNo, String text) {
        for (int i = 0; i < 4; i++) {
            Path p = new Path();
            float base = H * (0.76f + i * 0.06f), amp = 24f + i * 8f;
            p.moveTo(0f, H);
            p.lineTo(0f, base);
            for (float x = 0f; x <= W; x += 20f) {
                p.lineTo(x, base + (float) Math.sin(x / W * Math.PI * (2.4 + i * 0.7) + i * 1.3) * amp);
            }
            p.lineTo(W, H);
            p.close();
            cv.drawPath(p, fill(orn(t, 0x22 + i * 0x16)));
        }
        RectF area = new RectF(110f, H * 0.1f, W - 110f, H * 0.74f);
        centered(cv, layout(text, face, t, area.width(), area.height(), true), t, face, surah, ayahNo, area, true);
    }

    private static void tplGeo(Canvas cv, int[] t, Typeface face, String surah, String ayahNo, String text) {
        starPattern(cv, t, 150f);
        Paint v = new Paint(Paint.ANTI_ALIAS_FLAG);
        int c = t[BG0] & 0xFFFFFF;
        v.setShader(new RadialGradient(W / 2f, H / 2f, Math.max(W, H) * 0.62f, new int[]{c, (0xD8 << 24) | c, (0xF4 << 24) | c},
                new float[]{0.3f, 0.75f, 1f}, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, W, H, v);
        float dy = H > 1500 ? 250f : 130f;
        divider(cv, t, W / 2f, dy, W * 0.3f);
        divider(cv, t, W / 2f, H - dy, W * 0.3f);
        RectF area = new RectF(110f, dy + 60f, W - 110f, H - dy - 60f);
        centered(cv, layout(text, face, t, area.width(), area.height(), true), t, face, surah, ayahNo, area, true);
    }

    private static void tplPaper(Canvas cv, int[] t, Typeface face, String surah, String ayahNo, String text) {
        int[] pt = t.clone();
        pt[TXT] = 0xFF2E2112;
        pt[SUB] = 0xFF8A6A2F;
        pt[LIGHT] = 1;
        pt[ORN] = 0xFF9A6B1F;
        pt[BG0] = 0xFFFBF3E2;
        float m = 76f;
        Block b = layout(text, face, pt, W - m * 2f - 110f, H - (H > 1500 ? 420f : 250f), true);
        float ch = b.total + 90f;
        RectF card = new RectF(m, (H - ch) / 2f, W - m, (H + ch) / 2f);
        Paint sh = fill(0xFFFBF3E2);
        sh.setShadowLayer(46f, 0f, 20f, 0x77000000);
        cv.drawRoundRect(card, 30f, 30f, sh);
        cv.drawRoundRect(card, 30f, 30f, fill(0xFFFBF3E2));
        RectF in = new RectF(card);
        in.inset(22f, 22f);
        cv.drawRoundRect(in, 18f, 18f, line(orn(pt, 0xA0), 3f));
        cv.drawRoundRect(new RectF(in.left + 10f, in.top + 10f, in.right - 10f, in.bottom - 10f), 12f, 12f, line(orn(pt, 0x50), 1.5f));
        RectF area = new RectF(card.left + 55f, card.top, card.right - 55f, card.bottom);
        drawBlock(cv, b, pt, face, surah, ayahNo, area, card.top + 36f, true);
    }

    private static void tplBands(Canvas cv, int[] t, Typeface face, String surah, String ayahNo, String text) {
        float bh = H * 0.035f;
        cv.drawRect(0, 0, W, bh, fill(orn(t, 0xFF)));
        cv.drawRect(0, H - bh, W, H, fill(orn(t, 0xFF)));
        cv.drawRect(0, bh + 14f, W, bh + 20f, fill(orn(t, 0x90)));
        cv.drawRect(0, H - bh - 20f, W, H - bh - 14f, fill(orn(t, 0x90)));
        TextPaint q = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        q.setTypeface(face);
        q.setColor(orn(t, 0x1E));
        q.setTextSize(H > 1500 ? 520f : 380f);
        cv.drawText("\uFD3F", 40f, H * 0.3f, q);
        cv.drawText("\uFD3E", W - 40f - q.measureText("\uFD3E"), H * 0.8f, q);
        RectF area = new RectF(120f, bh + 120f, W - 120f, H - bh - 120f);
        centered(cv, layout(text, face, t, area.width(), area.height(), true), t, face, surah, ayahNo, area, true);
    }

    private static void tplCircle(Canvas cv, int[] t, Typeface face, String surah, String ayahNo, String text) {
        float r = Math.min(W, H) * 0.46f, cx = W / 2f, cy = H / 2f;
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
        g.setShader(new RadialGradient(cx, cy, r * 1.5f, glow(t, 0x70), glow(t, 0), Shader.TileMode.CLAMP));
        cv.drawCircle(cx, cy, r * 1.5f, g);
        cv.drawCircle(cx, cy, r, fill(orn(t, 0x16)));
        cv.drawCircle(cx, cy, r, line(orn(t, 0xA0), 4f));
        cv.drawCircle(cx, cy, r * 1.07f, line(orn(t, 0x50), 2f));
        cv.drawCircle(cx, cy, r * 1.14f, line(orn(t, 0x28), 2f));
        RectF area = new RectF(cx - r * 0.82f, cy - r * 0.76f, cx + r * 0.82f, cy + r * 0.76f);
        centered(cv, layout(text, face, t, area.width(), area.height(), false), t, face, surah, ayahNo, area, false);
    }

    static Bitmap render(String surah, String ayahNo, String text, int theme, int tpl, Typeface face, float scale) {
        return render(surah, ayahNo, text, theme, tpl, face, scale, Opt.DEFAULT);
    }

    static synchronized Bitmap render(String surah, String ayahNo, String text, int theme, int tpl, Typeface face, float scale, Opt o) {
        int[] t = THEMES[Math.floorMod(theme, THEMES.length)].clone();
        if (o.color == 1) t[TXT] = 0xFFFFFFFF;
        else if (o.color == 2) t[TXT] = 0xFFF2D58B;
        else if (o.color == 3) t[TXT] = 0xFF1B1B1B;
        W = 1080;
        H = o.aspect == 1 ? 1350 : o.aspect == 2 ? 1080 : 1920;
        SIZE_K = o.size == 0 ? 0.86f : o.size == 2 ? 1.14f : 1f;
        int k = Math.floorMod(tpl, templateCount());
        if (!fits(k, o.aspect)) k = 0;
        String body = o.brackets ? "\uFD3F" + text + "\uFD3E" : text;
        Bitmap bm = Bitmap.createBitmap(Math.round(W * scale), Math.round(H * scale), Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bm);
        cv.scale(scale, scale);
        background(cv, t, o.bg);
        switch (k) {
            case 1:
                tplFrame(cv, t, face, surah, ayahNo, body);
                break;
            case 2:
                tplStar(cv, t, face, surah, ayahNo, body);
                break;
            case 3:
                tplMosque(cv, t, face, surah, ayahNo, body);
                break;
            case 4:
                tplFloral(cv, t, face, surah, ayahNo, body);
                break;
            case 5:
                tplArch(cv, t, face, surah, ayahNo, body);
                break;
            case 6:
                tplLantern(cv, t, face, surah, ayahNo, body);
                break;
            case 7:
                tplMinimal(cv, t, face, surah, ayahNo, body);
                break;
            case 8:
                tplNight(cv, t, face, surah, ayahNo, body);
                break;
            case 9:
                tplWaves(cv, t, face, surah, ayahNo, body);
                break;
            case 10:
                tplGeo(cv, t, face, surah, ayahNo, body);
                break;
            case 11:
                tplPaper(cv, t, face, surah, ayahNo, body);
                break;
            case 12:
                tplBands(cv, t, face, surah, ayahNo, body);
                break;
            case 13:
                tplCircle(cv, t, face, surah, ayahNo, body);
                break;
            default:
                tplGlass(cv, t, face, surah, ayahNo, body);
                break;
        }
        return bm;
    }

    // ------------------------------------------------------------------ sharing

    static Uri save(Activity a, Bitmap bm) throws Exception {
        File dir = new File(a.getCacheDir(), "share");
        if (!dir.exists() && !dir.mkdirs()) throw new java.io.IOException("dir");
        File f = new File(dir, "ayah_" + System.currentTimeMillis() + ".png");
        File[] old = dir.listFiles();
        if (old != null) {
            for (File o : old) if (o.lastModified() < System.currentTimeMillis() - 3600000L) o.delete();
        }
        try (FileOutputStream os = new FileOutputStream(f)) {
            bm.compress(Bitmap.CompressFormat.PNG, 100, os);
        }
        return FileProvider.getUriForFile(a, a.getPackageName() + ".fileprovider", f);
    }

    /** Puts the card in the device gallery (Pictures/Clock Studio). Returns false if it could not be written. */
    static boolean saveToGallery(Activity a, Bitmap bm) {
        try {
            String name = "ayah_" + System.currentTimeMillis() + ".png";
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Clock Studio");
                v.put(MediaStore.Images.Media.IS_PENDING, 1);
                Uri u = a.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                if (u == null) return false;
                try (OutputStream os = a.getContentResolver().openOutputStream(u)) {
                    if (os == null || !bm.compress(Bitmap.CompressFormat.PNG, 100, os)) return false;
                }
                v.clear();
                v.put(MediaStore.Images.Media.IS_PENDING, 0);
                a.getContentResolver().update(u, v, null, null);
                return true;
            }
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Clock Studio");
            if (!dir.exists() && !dir.mkdirs()) return false;
            File f = new File(dir, name);
            try (FileOutputStream os = new FileOutputStream(f)) {
                bm.compress(Bitmap.CompressFormat.PNG, 100, os);
            }
            android.media.MediaScannerConnection.scanFile(a, new String[]{f.getAbsolutePath()}, new String[]{"image/png"}, null);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean installed(Activity a, String pkg) {
        try {
            a.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return false;
        }
    }

    static void sendImage(Activity a, Uri uri, boolean whatsapp) {
        if (whatsapp) {
            if (!installed(a, "com.whatsapp") && !installed(a, "com.whatsapp.w4b")) Ui.toast(a, a.getString(R.string.card_no_whatsapp));
            sendTo(a, uri, "com.whatsapp", "com.whatsapp.w4b");
        } else {
            sendTo(a, uri);
        }
    }

    /** Sends the image to the first of the given apps that is installed, or to the system share sheet when none is. */
    static void sendTo(Activity a, Uri uri, String... pkgs) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setClipData(ClipData.newRawUri("", uri));
        for (String pkg : pkgs) {
            i.setPackage(pkg);
            try {
                a.startActivity(i);
                return;
            } catch (RuntimeException ignored) {
            }
        }
        if (pkgs.length > 0) Ui.toast(a, Lang.isAr() ? "التطبيق غير مثبّت، اختر تطبيقاً آخر" : "That app is not installed, pick another one");
        i.setPackage(null);
        a.startActivity(Intent.createChooser(i, a.getString(R.string.quran_share)));
    }

    /** Opens the system wallpaper chooser with the card. */
    static void setWallpaper(Activity a, Uri uri) {
        Intent i = new Intent(Intent.ACTION_ATTACH_DATA).setDataAndType(uri, "image/png").putExtra("mimeType", "image/png")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            a.startActivity(Intent.createChooser(i, Lang.isAr() ? "ضبط كخلفية" : "Set as wallpaper"));
        } catch (RuntimeException e) {
            Ui.toast(a, a.getString(R.string.card_failed));
        }
    }

    private static TextView label(Activity a, CharSequence text) {
        TextView l = Ui.text(a, text, 13, R.color.text_secondary);
        l.setTypeface(Ui.medium());
        l.setPaddingRelative(Ui.dp(a, 4), Ui.dp(a, 12), 0, Ui.dp(a, 6));
        return l;
    }

    private static HorizontalScrollView scroller(Activity a, LinearLayout row) {
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        hs.addView(row, new HorizontalScrollView.LayoutParams(-2, -2));
        return hs;
    }

    private static void styleChip(Activity a, TextView c, boolean on) {
        c.setBackground(Ui.rect(Ui.color(a, on ? R.color.glass_primary : R.color.neutral_soft), Ui.dpf(a, 100)));
        c.setTextColor(Ui.color(a, on ? R.color.on_accent : R.color.text_primary));
    }

    /** A scrolling row of single-choice chips; cur[0] is the chosen one. */
    private static HorizontalScrollView choiceRow(final Activity a, String[] labels, final int[] cur, final Runnable changed) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] cs = new TextView[labels.length];
        for (int i = 0; i < cs.length; i++) {
            final int idx = i;
            cs[i] = Ui.chipView(a, labels[i], v -> {
                if (cur[0] == idx) return;
                Ui.tick(v);
                cur[0] = idx;
                for (int k = 0; k < cs.length; k++) styleChip(a, cs[k], k == cur[0]);
                changed.run();
            });
            styleChip(a, cs[i], i == cur[0]);
            row.addView(cs[i]);
        }
        return scroller(a, row);
    }

    private static String[] pair(String ar, String en) {
        return new String[]{ar, en};
    }

    private static String t2(String ar, String en) {
        return Lang.isAr() ? ar : en;
    }

    static void show(final Activity a, final String surah, final String ayahNo, final String text, final String plain) {
        if (Build.VERSION.SDK_INT < 29 && a.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 7731);
        }
        final Typeface face = face(a);
        final String surahName = a.getString(R.string.card_surah, surah);
        final Opt o0 = loadOpt(a);
        final int[] sel = {Math.floorMod(Store.shareTheme(a), THEMES.length), Math.floorMod(Store.shareTpl(a), templateCount())};
        final int[] asp = {o0.aspect}, bg = {o0.bg}, size = {o0.size}, col = {o0.color}, br = {o0.brackets ? 1 : 0};
        if (!fits(sel[1], asp[0])) sel[1] = 0;
        final int[] gen = {0};
        final boolean[] busy = {false};

        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(Ui.dp(a, 20), Ui.dp(a, 18), Ui.dp(a, 20), Ui.dp(a, 8));
        sv.addView(root, new ViewGroup.LayoutParams(-1, -2));

        final ImageView img = new ImageView(a);
        img.setAdjustViewBounds(true);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        final LinearLayout.LayoutParams imgLp = new LinearLayout.LayoutParams(Ui.dp(a, 190), Ui.dp(a, 338));
        root.addView(img, imgLp);

        final Runnable[] rerender = new Runnable[1];
        final Runnable sizePreview = () -> {
            int h = asp[0] == 1 ? 238 : asp[0] == 2 ? 190 : 338;
            imgLp.height = Ui.dp(a, h);
            img.setLayoutParams(imgLp);
        };
        sizePreview.run();
        final Runnable persist = () -> saveOpt(a, new Opt(asp[0], bg[0], size[0], col[0], br[0] == 1));
        rerender[0] = () -> {
            final int mine = ++gen[0];
            final int th = sel[0], tp = sel[1];
            final Opt snap = new Opt(asp[0], bg[0], size[0], col[0], br[0] == 1);
            img.animate().cancel();
            img.animate().alpha(0.5f).setDuration(Anim.D_TAP).start();
            new Thread(() -> {
                Bitmap bm = null;
                try {
                    bm = render(surahName, ayahNo, text, th, tp, face, 0.4f, snap);
                } catch (Throwable ignored) {
                }
                final Bitmap res = bm;
                a.runOnUiThread(() -> {
                    if (mine != gen[0] || a.isFinishing() || a.isDestroyed()) return;
                    if (res != null) img.setImageBitmap(res);
                    img.animate().alpha(1f).setDuration(Anim.D_SHORT).start();
                });
            }, "share-card-preview").start();
        };

        // size
        root.addView(label(a, t2("المقاس", "Size")), new LinearLayout.LayoutParams(-1, -2));
        final TextView[][] chipsRef = new TextView[1][];
        final Runnable styleChips = () -> {
            TextView[] chips = chipsRef[0];
            if (chips == null) return;
            for (int i = 0; i < chips.length; i++) {
                styleChip(a, chips[i], i == sel[1]);
                chips[i].setVisibility(fits(i, asp[0]) ? View.VISIBLE : View.GONE);
            }
        };
        root.addView(choiceRow(a, new String[]{t2("حالة 9:16", "Status 9:16"), t2("عمودي 4:5", "Portrait 4:5"), t2("مربع 1:1", "Square 1:1")},
                asp, () -> {
                    if (!fits(sel[1], asp[0])) {
                        sel[1] = 0;
                        Store.setShareTpl(a, 0);
                    }
                    styleChips.run();
                    sizePreview.run();
                    persist.run();
                    rerender[0].run();
                }), new LinearLayout.LayoutParams(-1, -2));

        // template
        LinearLayout tplRow = new LinearLayout(a);
        tplRow.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] chips = new TextView[templateCount()];
        for (int i = 0; i < chips.length; i++) {
            final int idx = i;
            chips[i] = Ui.chipView(a, tplLabel(a, i), v -> {
                if (sel[1] == idx) return;
                Ui.tick(v);
                sel[1] = idx;
                Store.setShareTpl(a, idx);
                styleChips.run();
                rerender[0].run();
            });
            tplRow.addView(chips[i]);
        }
        chipsRef[0] = chips;
        styleChips.run();
        root.addView(label(a, a.getString(R.string.card_template)), new LinearLayout.LayoutParams(-1, -2));
        root.addView(scroller(a, tplRow), new LinearLayout.LayoutParams(-1, -2));

        // colour
        LinearLayout dots = new LinearLayout(a);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER_VERTICAL);
        final View[] dv = new View[THEMES.length];
        final Runnable styleDots = () -> {
            for (int i = 0; i < dv.length; i++) {
                int[] th = THEMES[i];
                GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{th[BG1], th[BG0]});
                g.setShape(GradientDrawable.OVAL);
                boolean on = i == sel[0];
                g.setStroke(Ui.dp(a, on ? 3 : 1), on ? Ui.color(a, R.color.accent) : Ui.color(a, R.color.stroke));
                dv[i].setBackground(g);
                dv[i].animate().scaleX(on ? 1.14f : 1f).scaleY(on ? 1.14f : 1f).setDuration(Anim.D_MED).setInterpolator(Anim.SPRING).start();
            }
        };
        for (int i = 0; i < dv.length; i++) {
            final int idx = i;
            View v = new View(a);
            dv[i] = v;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(a, 36), Ui.dp(a, 36));
            lp.setMargins(Ui.dp(a, 5), Ui.dp(a, 4), Ui.dp(a, 5), Ui.dp(a, 4));
            dots.addView(v, lp);
            v.setOnClickListener(x -> {
                if (sel[0] == idx) return;
                Ui.tick(x);
                sel[0] = idx;
                Store.setShareTheme(a, idx);
                styleDots.run();
                rerender[0].run();
            });
        }
        styleDots.run();
        root.addView(label(a, a.getString(R.string.card_color)), new LinearLayout.LayoutParams(-1, -2));
        root.addView(scroller(a, dots), new LinearLayout.LayoutParams(-1, -2));

        // background, text size, text colour, brackets
        final Runnable changed = () -> {
            persist.run();
            rerender[0].run();
        };
        root.addView(label(a, t2("الخلفية", "Background")), new LinearLayout.LayoutParams(-1, -2));
        root.addView(choiceRow(a, new String[]{t2("تدرج", "Gradient"), t2("سادة", "Solid"), t2("شفق", "Aurora"), t2("نقاط", "Dots"), t2("خطوط", "Lines")},
                bg, changed), new LinearLayout.LayoutParams(-1, -2));
        root.addView(label(a, t2("حجم الخط", "Text size")), new LinearLayout.LayoutParams(-1, -2));
        root.addView(choiceRow(a, new String[]{t2("صغير", "Small"), t2("متوسط", "Medium"), t2("كبير", "Large")}, size, changed),
                new LinearLayout.LayoutParams(-1, -2));
        root.addView(label(a, t2("لون النص", "Text colour")), new LinearLayout.LayoutParams(-1, -2));
        root.addView(choiceRow(a, new String[]{t2("تلقائي", "Auto"), t2("أبيض", "White"), t2("ذهبي", "Gold"), t2("داكن", "Dark")}, col, changed),
                new LinearLayout.LayoutParams(-1, -2));
        root.addView(label(a, t2("الأقواس", "Verse brackets")), new LinearLayout.LayoutParams(-1, -2));
        root.addView(choiceRow(a, new String[]{t2("بدون", "None"), "\uFD3F \uFD3E"}, br, changed), new LinearLayout.LayoutParams(-1, -2));

        // actions
        final AlertDialog[] dlg = new AlertDialog[1];
        final Runnable[] go = new Runnable[1];
        final int[] mode = {0};
        TextView wa = button(a, R.string.card_whatsapp, R.drawable.btn_primary, R.color.on_accent);
        wa.setOnClickListener(x -> export(a, surahName, ayahNo, text, sel, face, 1, new Opt(asp[0], bg[0], size[0], col[0], br[0] == 1), dlg[0], busy));
        LinearLayout apps = new LinearLayout(a);
        String[] appLabels = {"Instagram", "Telegram", "Facebook"};
        for (int i = 0; i < 3; i++) {
            final int m = 2 + i;
            TextView b = button(a, appLabels[i], R.drawable.btn_secondary, R.color.text_primary);
            b.setTextSize(14);
            b.setOnClickListener(x -> export(a, surahName, ayahNo, text, sel, face, m, new Opt(asp[0], bg[0], size[0], col[0], br[0] == 1), dlg[0], busy));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(a, 46), 1f);
            if (i < 2) lp.setMarginEnd(Ui.dp(a, 8));
            apps.addView(b, lp);
        }
        TextView sh = button(a, a.getString(R.string.card_share_image), R.drawable.btn_secondary, R.color.text_primary);
        sh.setOnClickListener(x -> export(a, surahName, ayahNo, text, sel, face, 0, new Opt(asp[0], bg[0], size[0], col[0], br[0] == 1), dlg[0], busy));
        TextView sv2 = button(a, a.getString(R.string.card_save), R.drawable.btn_secondary, R.color.text_primary);
        sv2.setOnClickListener(x -> export(a, surahName, ayahNo, text, sel, face, 5, new Opt(asp[0], bg[0], size[0], col[0], br[0] == 1), dlg[0], busy));
        TextView wp = button(a, t2("ضبط كخلفية للشاشة", "Set as wallpaper"), R.drawable.btn_secondary, R.color.text_primary);
        wp.setOnClickListener(x -> export(a, surahName, ayahNo, text, sel, face, 6, new Opt(asp[0], bg[0], size[0], col[0], br[0] == 1), dlg[0], busy));
        TextView tx = button(a, a.getString(R.string.card_share_text), R.drawable.btn_secondary, R.color.text_primary);
        tx.setOnClickListener(x -> {
            dlg[0].dismiss();
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, plain);
            a.startActivity(Intent.createChooser(i, a.getString(R.string.quran_share)));
        });
        TextView cp = button(a, t2("نسخ النص", "Copy text"), R.drawable.btn_secondary, R.color.text_primary);
        cp.setOnClickListener(x -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) a.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("quran", plain));
            Ui.toast(a, a.getString(R.string.quran_copied));
        });
        root.addView(label(a, t2("مشاركة", "Share")), new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams first = new LinearLayout.LayoutParams(-1, Ui.dp(a, 48));
        root.addView(wa, first);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, -2);
        al.topMargin = Ui.dp(a, 10);
        root.addView(apps, al);
        for (TextView b : new TextView[]{sh, sv2, wp, tx, cp}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(a, 48));
            lp.topMargin = Ui.dp(a, 10);
            root.addView(b, lp);
        }
        dlg[0] = new Dlg(a).setView(sv).create();
        dlg[0].setOnDismissListener(d -> gen[0]++);
        dlg[0].show();
        rerender[0].run();
    }

    /** mode: 0 share sheet, 1 WhatsApp, 2 Instagram, 3 Telegram, 4 Facebook, 5 save only, 6 wallpaper. */
    private static void export(final Activity a, final String surahName, final String ayahNo, final String text, final int[] sel,
                               final Typeface face, final int mode, final Opt opt, final AlertDialog d, final boolean[] busy) {
        if (busy[0]) return;
        busy[0] = true;
        final int th = sel[0], tp = sel[1];
        new Thread(() -> {
            Uri u = null;
            boolean gal = false;
            try {
                Bitmap bm = render(surahName, ayahNo, text, th, tp, face, 1f, opt);
                if (mode == 5) gal = saveToGallery(a, bm);
                else u = save(a, bm);
                bm.recycle();
            } catch (Throwable ignored) {
            }
            final Uri fu = u;
            final boolean saved = gal;
            a.runOnUiThread(() -> {
                busy[0] = false;
                if (a.isFinishing() || a.isDestroyed()) return;
                if (mode == 5) {
                    Ui.toast(a, a.getString(saved ? R.string.card_saved : R.string.card_failed));
                    return;
                }
                if (fu == null) {
                    Ui.toast(a, a.getString(R.string.card_failed));
                    return;
                }
                d.dismiss();
                if (mode == 1) sendImage(a, fu, true);
                else if (mode == 2) sendTo(a, fu, "com.instagram.android");
                else if (mode == 3) sendTo(a, fu, "org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram");
                else if (mode == 4) sendTo(a, fu, "com.facebook.katana", "com.facebook.lite");
                else if (mode == 6) setWallpaper(a, fu);
                else sendImage(a, fu, false);
            });
        }, "share-card-save").start();
    }

    private static TextView button(Activity a, CharSequence label, int bg, int colorRes) {
        TextView t = Ui.text(a, label, 16, colorRes);
        t.setTypeface(Ui.medium());
        t.setGravity(Gravity.CENTER);
        t.setBackgroundResource(bg);
        Ui.press(a, t);
        return t;
    }

    private static TextView button(Activity a, int label, int bg, int colorRes) {
        TextView t = Ui.text(a, a.getString(label), 16, colorRes);
        t.setTypeface(Ui.medium());
        t.setGravity(Gravity.CENTER);
        t.setBackgroundResource(bg);
        Ui.press(a, t);
        return t;
    }
}
