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
    private static float SIZE_K = 1f, LINE_K = 1.7f;
    private static boolean SHOW_HEAD = true, SHOW_REF = true;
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
            {"بطاقة ورقية", "Paper card"}, {"شريط", "Bands"}, {"دائرة", "Circle"},
            {"إشراقة", "Sunburst"}, {"نجمة ثمانية", "Octagram"}, {"لفافة", "Scroll"},
            {"كتاب مفتوح", "Open book"}, {"كثبان", "Dunes"}, {"زليج", "Zellige"}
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

    static final class Opt {
        int aspect = 0, bg = 0, size = 1, color = 0, spacing = 1, frame = 0, back = 0, accent = 0;
        boolean brackets = false, head = true, ref = true;
        String sign = "";

        Opt copy() {
            Opt o = new Opt();
            o.aspect = aspect;
            o.bg = bg;
            o.size = size;
            o.color = color;
            o.spacing = spacing;
            o.frame = frame;
            o.back = back;
            o.accent = accent;
            o.brackets = brackets;
            o.head = head;
            o.ref = ref;
            o.sign = sign;
            return o;
        }
    }

    private static final int[][] BACKS = {
            {0xFF0B0B0D, 0xFF2A2A30}, {0xFF052E2B, 0xFF0F766E}, {0xFF0C1445, 0xFF3447B5}, {0xFF3B0764, 0xFF9D4EDD},
            {0xFF450A0A, 0xFFB91C1C}, {0xFF422006, 0xFFB45309}, {0xFF0F172A, 0xFF475569}, {0xFF500724, 0xFFDB2777}
    };
    private static final int[] ACCENTS = {0xFFF2D58B, 0xFFFFFFFF, 0xFF7EF0C6, 0xFF9CC8FF, 0xFFFFA8C5, 0xFFFF9E64, 0xFFD2B8FF};

    private static int ri(Activity a, String k, int def, int max) {
        try {
            String v = Store.raw(a, k);
            return v == null || v.isEmpty() ? def : Math.max(0, Math.min(max, Integer.parseInt(v)));
        } catch (Exception e) {
            return def;
        }
    }

    private static Opt loadOpt(Activity a) {
        Opt o = new Opt();
        o.aspect = ri(a, "share_aspect", 0, 2);
        o.bg = ri(a, "share_bg", 0, 4);
        o.size = ri(a, "share_size", 1, 2);
        o.color = ri(a, "share_color", 0, 3);
        o.spacing = ri(a, "share_spacing", 1, 2);
        o.frame = ri(a, "share_frame", 0, 4);
        o.back = ri(a, "share_back", 0, BACKS.length);
        o.accent = ri(a, "share_accent", 0, ACCENTS.length);
        o.brackets = ri(a, "share_br", 0, 1) == 1;
        o.head = ri(a, "share_head", 1, 1) == 1;
        o.ref = ri(a, "share_ref", 1, 1) == 1;
        String sign = Store.raw(a, "share_sign");
        o.sign = sign == null ? "" : sign;
        return o;
    }

    private static void saveOpt(Activity a, Opt o) {
        Store.putRaw(a, "share_aspect", String.valueOf(o.aspect));
        Store.putRaw(a, "share_bg", String.valueOf(o.bg));
        Store.putRaw(a, "share_size", String.valueOf(o.size));
        Store.putRaw(a, "share_color", String.valueOf(o.color));
        Store.putRaw(a, "share_spacing", String.valueOf(o.spacing));
        Store.putRaw(a, "share_frame", String.valueOf(o.frame));
        Store.putRaw(a, "share_back", String.valueOf(o.back));
        Store.putRaw(a, "share_accent", String.valueOf(o.accent));
        Store.putRaw(a, "share_br", o.brackets ? "1" : "0");
        Store.putRaw(a, "share_head", o.head ? "1" : "0");
        Store.putRaw(a, "share_ref", o.ref ? "1" : "0");
        Store.putRaw(a, "share_sign", o.sign);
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

    private static StaticLayout build(String text, TextPaint tp, int w) {
        StaticLayout.Builder b = StaticLayout.Builder.obtain(text, 0, text.length(), tp, w)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(0f, LINE_K)
                .setIncludePad(false)
                .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                .setTextDirection(android.text.TextDirectionHeuristics.RTL);
        return b.build();
    }

    private static final class Block {
        StaticLayout lay;
        float header, footer, total;
    }

    private static Block layout(String text, Typeface face, int[] t, float textW, float maxH, boolean pill) {
        Block b = new Block();
        b.header = !SHOW_HEAD ? 20f : pill ? 150f : 100f;
        b.footer = 170f;
        float maxText = maxH - b.header - b.footer;
        TextPaint tp = textPaint(face, t);
        StaticLayout lay = null;
        for (float size = 78f * SIZE_K; size >= 12f; size -= 2f) {
            tp.setTextSize(size);
            lay = build(text, tp, (int) textW);
            if (lay.getHeight() <= maxText) break;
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
        if (!SHOW_HEAD) {
            pill = false;
        } else if (pill) {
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
        if (SHOW_REF) cv.drawText(surah + "  \u00B7  " + ayahNo, cx, fy + 100f, rp);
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

    private static void tplSunburst(Canvas cv, int[] t, Typeface face, String surah, String ayahNo, String text) {
        float cx = W / 2f, cy = H / 2f, r = (float) Math.hypot(W, H);
        Paint p = fill(orn(t, 0x14));
        RectF o = new RectF(cx - r, cy - r, cx + r, cy + r);
        for (int i = 0; i < 24; i++) cv.drawArc(o, i * 15f, 7f, true, p);
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
        g.setShader(new RadialGradient(cx, cy, W * 0.75f, new int[]{t[BG0], t[BG0] & 0x00FFFFFF | 0xE0000000, t[BG0] & 0x00FFFFFF}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, W, H, g);
        RectF area = new RectF(110f, H * 0.12f, W - 110f, H * 0.88f);
        centered(cv, layout(text, face, t, area.width(), area.height(), true), t, face, surah, ayahNo, area, true);
    }

    private static void tplOctagram(Canvas cv, int[] t, Typeface face, String surah, String ayahNo, String text) {
        float cx = W / 2f, cy = H / 2f;
        float[] rs = {W * 0.62f, W * 0.57f};
        for (int i = 0; i < rs.length; i++) {
            cv.drawPath(star(cx, cy, rs[i], rs[i] * 0.78f, 8, 0f), line(orn(t, i == 0 ? 0xD0 : 0x60), i == 0 ? 5f : 2f));
        }
        cv.drawPath(star(cx, cy, W * 0.55f, W * 0.43f, 8, 0f), fill(orn(t, 0x12)));
        float dy = H > 1500 ? 220f : 60f;
        if (H > 1200) {
            medallion(cv, t, cx, dy, 56f);
            medallion(cv, t, cx, H - dy, 56f);
        }
        RectF area = new RectF(190f, cy - Math.min(H, W * 1.15f) * 0.42f, W - 190f, cy + Math.min(H, W * 1.15f) * 0.42f);
        centered(cv, layout(text, face, t, area.width(), area.height(), false), t, face, surah, ayahNo, area, false);
    }

    private static void tplScroll(Canvas cv, int[] t, Typeface face, String surah, String ayahNo, String text) {
        int[] pt = t.clone();
        pt[TXT] = 0xFF33220E;
        pt[SUB] = 0xFF7C4F16;
        pt[ORN] = 0xFF8A5A1E;
        pt[BG0] = 0xFFF4E4BC;
        pt[LIGHT] = 1;
        float top = H * 0.09f, bottom = H * 0.91f;
        Paint paper = fill(0xFFF4E4BC);
        paper.setShadowLayer(40f, 0f, 16f, 0x88000000);
        cv.drawRect(110f, top, W - 110f, bottom, paper);
        for (float y : new float[]{top, bottom}) {
            Paint rod = fill(0);
            rod.setShader(new LinearGradient(0, y - 38f, 0, y + 38f, new int[]{0xFFEAD49C, 0xFFFFF2CF, 0xFFB8935A}, null, Shader.TileMode.CLAMP));
            cv.drawRoundRect(new RectF(72f, y - 38f, W - 72f, y + 38f), 38f, 38f, rod);
            cv.drawCircle(66f, y, 24f, fill(0xFF6B4217));
            cv.drawCircle(W - 66f, y, 24f, fill(0xFF6B4217));
        }
        cv.drawRect(140f, top + 60f, W - 140f, bottom - 60f, line(orn(pt, 0x80), 3f));
        RectF area = new RectF(170f, top + 70f, W - 170f, bottom - 70f);
        centered(cv, layout(text, face, pt, area.width(), area.height(), true), pt, face, surah, ayahNo, area, true);
    }

    private static void tplBook(Canvas cv, int[] t, Typeface face, String surah, String ayahNo, String text) {
        float by = H - (H > 1500 ? 260f : 110f);
        for (int i = 0; i < 4; i++) {
            float k = i * 16f;
            Path p = new Path();
            p.moveTo(W / 2f, by + k);
            p.cubicTo(W * 0.36f, by - 80f + k, W * 0.18f, by - 70f + k, 70f - k, by - 20f + k);
            p.moveTo(W / 2f, by + k);
            p.cubicTo(W * 0.64f, by - 80f + k, W * 0.82f, by - 70f + k, W - 70f + k, by - 20f + k);
            cv.drawPath(p, line(orn(t, 0xE0 - i * 0x30), i == 0 ? 7f : 3f));
        }
        float ty = H > 1500 ? 240f : 100f;
        divider(cv, t, W / 2f, ty, 280f);
        RectF area = new RectF(110f, ty + 40f, W - 110f, by - 100f);
        centered(cv, layout(text, face, t, area.width(), area.height(), true), t, face, surah, ayahNo, area, true);
    }

    private static void tplDunes(Canvas cv, int[] t, Typeface face, String surah, String ayahNo, String text) {
        scatter(cv, t, 77L, 50, 20f, H * 0.6f);
        crescent(cv, fill(orn(t, 0xF0)), 200f, H > 1500 ? 260f : 110f, 54f);
        for (int i = 0; i < 3; i++) {
            float base = H * (0.8f + i * 0.065f);
            Path p = new Path();
            p.moveTo(0, H);
            p.lineTo(0, base);
            p.cubicTo(W * 0.25f, base - 150f + i * 90f, W * 0.55f, base + 90f - i * 60f, W, base - 70f + i * 40f);
            p.lineTo(W, H);
            p.close();
            cv.drawPath(p, fill(orn(t, 0x30 + i * 0x24)));
        }
        RectF area = new RectF(110f, H * 0.12f, W - 110f, H * 0.76f);
        centered(cv, layout(text, face, t, area.width(), area.height(), true), t, face, surah, ayahNo, area, true);
    }

    private static void tplZellige(Canvas cv, int[] t, Typeface face, String surah, String ayahNo, String text) {
        float cell = 108f;
        for (float y = cell / 2f; y < H; y += cell) {
            for (float x = cell / 2f; x < W; x += cell) {
                if (x > cell && x < W - cell && y > cell && y < H - cell) continue;
                cv.drawPath(star(x, y, cell * 0.46f, cell * 0.3f, 8, 0f), fill(orn(t, 0x55)));
                cv.drawPath(star(x, y, cell * 0.46f, cell * 0.3f, 8, 0f), line(orn(t, 0xE0), 3f));
                diamond(cv, fill(glow(t, 0xC0)), x, y, cell * 0.14f);
            }
        }
        RectF in = new RectF(cell + 18f, cell + 18f, W - cell - 18f, H - cell - 18f);
        cv.drawRoundRect(in, 30f, 30f, line(orn(t, 0xF0), 5f));
        RectF area = new RectF(in.left + 50f, in.top + 30f, in.right - 50f, in.bottom - 30f);
        centered(cv, layout(text, face, t, area.width(), area.height(), true), t, face, surah, ayahNo, area, true);
    }

    private static void overlay(Canvas cv, int[] t, int frame) {
        if (frame == 1) {
            cv.drawRoundRect(new RectF(30f, 30f, W - 30f, H - 30f), 30f, 30f, line(orn(t, 0xE0), 5f));
        } else if (frame == 2) {
            cv.drawRoundRect(new RectF(24f, 24f, W - 24f, H - 24f), 34f, 34f, line(orn(t, 0xE0), 7f));
            cv.drawRoundRect(new RectF(46f, 46f, W - 46f, H - 46f), 20f, 20f, line(orn(t, 0x90), 2f));
        } else if (frame == 3) {
            cornerOrn(cv, t, 34f, 34f, 1f, 1f, 110f);
            cornerOrn(cv, t, W - 34f, 34f, -1f, 1f, 110f);
            cornerOrn(cv, t, 34f, H - 34f, 1f, -1f, 110f);
            cornerOrn(cv, t, W - 34f, H - 34f, -1f, -1f, 110f);
        } else if (frame == 4) {
            Paint d = fill(orn(t, 0xD0));
            for (float x = 36f; x <= W - 36f; x += 42f) {
                diamond(cv, d, x, 30f, 10f);
                diamond(cv, d, x, H - 30f, 10f);
            }
            for (float y = 72f; y <= H - 72f; y += 42f) {
                diamond(cv, d, 30f, y, 10f);
                diamond(cv, d, W - 30f, y, 10f);
            }
        }
    }

    static synchronized Bitmap render(String surah, String ayahNo, String text, int theme, int tpl, Typeface face, float scale, Opt o) {
        int[] t = THEMES[Math.floorMod(theme, THEMES.length)].clone();
        if (o.back > 0) {
            t[BG0] = BACKS[o.back - 1][0];
            t[BG1] = BACKS[o.back - 1][1];
            t[GLOW] = BACKS[o.back - 1][1];
            t[TXT] = 0xFFFFFFFF;
            t[LIGHT] = 0;
            t[ORN] = t[SUB] = ACCENTS[0];
        }
        if (o.accent > 0) t[ORN] = t[SUB] = ACCENTS[o.accent - 1];
        if (o.color == 1) t[TXT] = 0xFFFFFFFF;
        else if (o.color == 2) t[TXT] = 0xFFF2D58B;
        else if (o.color == 3) t[TXT] = 0xFF1B1B1B;
        W = 1080;
        H = o.aspect == 1 ? 1350 : o.aspect == 2 ? 1080 : 1920;
        SIZE_K = o.size == 0 ? 0.86f : o.size == 2 ? 1.14f : 1f;
        LINE_K = o.spacing == 0 ? 1.45f : o.spacing == 2 ? 2f : 1.7f;
        SHOW_HEAD = o.head;
        SHOW_REF = o.ref;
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
            case 14:
                tplSunburst(cv, t, face, surah, ayahNo, body);
                break;
            case 15:
                tplOctagram(cv, t, face, surah, ayahNo, body);
                break;
            case 16:
                tplScroll(cv, t, face, surah, ayahNo, body);
                break;
            case 17:
                tplBook(cv, t, face, surah, ayahNo, body);
                break;
            case 18:
                tplDunes(cv, t, face, surah, ayahNo, body);
                break;
            case 19:
                tplZellige(cv, t, face, surah, ayahNo, body);
                break;
            default:
                tplGlass(cv, t, face, surah, ayahNo, body);
                break;
        }
        overlay(cv, t, o.frame);
        if (!o.sign.isEmpty()) {
            TextPaint sp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            sp.setTypeface(Ui.medium());
            sp.setTextSize(36f);
            sp.setColor(t[SUB]);
            sp.setTextAlign(Paint.Align.CENTER);
            cv.drawText(o.sign, W / 2f, H - 66f, sp);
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

    private static String t2(String ar, String en) {
        return Lang.isAr() ? ar : en;
    }

    private static View dots(Activity a, int[][] colors, int current, Ui.IntCb cb) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        final TextView[] all = new TextView[colors.length];
        final Ui.IntCb paint = sel -> {
            for (int i = 0; i < all.length; i++) {
                GradientDrawable g = colors[i] == null ? new GradientDrawable()
                        : new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{colors[i][1], colors[i][0]});
                if (colors[i] == null) g.setColor(Ui.color(a, R.color.neutral_soft));
                g.setShape(GradientDrawable.OVAL);
                boolean on = i == sel;
                g.setStroke(Ui.dp(a, on ? 3 : 1), Ui.color(a, on ? R.color.accent : R.color.stroke));
                all[i].setBackground(g);
            }
        };
        for (int i = 0; i < all.length; i++) {
            final int idx = i;
            all[i] = Ui.text(a, colors[i] == null ? "A" : "", 14, R.color.text_primary);
            all[i].setGravity(Gravity.CENTER);
            all[i].setOnClickListener(v -> {
                Ui.tick(v);
                paint.on(idx);
                cb.on(idx);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(a, 36), Ui.dp(a, 36));
            lp.setMargins(Ui.dp(a, 5), Ui.dp(a, 4), Ui.dp(a, 5), Ui.dp(a, 4));
            row.addView(all[i], lp);
        }
        paint.on(current);
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(row);
        return hs;
    }

    private static int findAyah(Activity a, String text) {
        QuranData d = QuranData.peek(a);
        if (d == null) return -1;
        for (int i = 0; i < QuranData.AYAHS; i++) if (text.equals(d.text[i])) return i;
        return -1;
    }

    static void show(final Activity a, final String surah, final String ayahNo, final String text, final String plain) {
        if (Build.VERSION.SDK_INT < 29 && a.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 7731);
        }
        final Typeface face = face(a);
        final String surahName = a.getString(R.string.card_surah, surah);
        final Opt o = loadOpt(a);
        final int[] sel = {Math.floorMod(Store.shareTheme(a), THEMES.length), Math.floorMod(Store.shareTpl(a), templateCount())};
        if (!fits(sel[1], o.aspect)) sel[1] = 0;
        final int[] gen = {0};
        final boolean[] busy = {false};
        final AlertDialog[] dlg = new AlertDialog[1];

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(Ui.dp(a, 18), Ui.dp(a, 14), Ui.dp(a, 18), Ui.dp(a, 8));

        final ImageView img = new ImageView(a);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(img, new LinearLayout.LayoutParams(-1, Math.min(Ui.dp(a, 270), a.getResources().getDisplayMetrics().heightPixels * 3 / 10)));

        final Runnable render = () -> {
            saveOpt(a, o);
            final int mine = ++gen[0];
            final int th = sel[0], tp = sel[1];
            final Opt snap = o.copy();
            img.setAlpha(0.5f);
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
                    img.setAlpha(1f);
                });
            }, "share-card-preview").start();
        };

        final LinearLayout[] pages = new LinearLayout[4];
        for (int i = 0; i < pages.length; i++) {
            pages[i] = new LinearLayout(a);
            pages[i].setOrientation(LinearLayout.VERTICAL);
            pages[i].setVisibility(i == 0 ? View.VISIBLE : View.GONE);
        }
        LinearLayout tabs = Ui.segmented(a, new CharSequence[]{t2("القالب", "Layout"), t2("الألوان", "Colors"), t2("النص", "Text"), t2("إضافات", "Extras")}, 0, i -> {
            for (int k = 0; k < pages.length; k++) pages[k].setVisibility(k == i ? View.VISIBLE : View.GONE);
        });
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.topMargin = Ui.dp(a, 10);
        root.addView(tabs, tl);

        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout holder = new LinearLayout(a);
        holder.setOrientation(LinearLayout.VERTICAL);
        for (LinearLayout p : pages) holder.addView(p, new LinearLayout.LayoutParams(-1, -2));
        sv.addView(holder, new ViewGroup.LayoutParams(-1, -2));
        root.addView(sv, new LinearLayout.LayoutParams(-1, Math.min(Ui.dp(a, 190), a.getResources().getDisplayMetrics().heightPixels / 4)));

        final LinearLayout tplRow = new LinearLayout(a);
        final TextView[] chips = new TextView[templateCount()];
        final Runnable styleChips = () -> {
            for (int i = 0; i < chips.length; i++) {
                PageShare.mark(a, chips[i], i == sel[1]);
                chips[i].setVisibility(fits(i, o.aspect) ? View.VISIBLE : View.GONE);
            }
        };
        for (int i = 0; i < chips.length; i++) {
            final int idx = i;
            chips[i] = Ui.chipView(a, tplLabel(a, i), v -> {
                Ui.tick(v);
                sel[1] = idx;
                Store.setShareTpl(a, idx);
                styleChips.run();
                render.run();
            });
            tplRow.addView(chips[i]);
        }
        styleChips.run();
        HorizontalScrollView tplScroll = new HorizontalScrollView(a);
        tplScroll.setHorizontalScrollBarEnabled(false);
        tplScroll.addView(tplRow);

        pages[0].addView(label(a, a.getString(R.string.card_template)));
        pages[0].addView(tplScroll);
        pages[0].addView(label(a, t2("المقاس", "Size")));
        pages[0].addView(PageShare.chips(a, new String[]{t2("حالة 9:16", "Status 9:16"), t2("عمودي 4:5", "Portrait 4:5"), t2("مربع 1:1", "Square 1:1")}, o.aspect, i -> {
            o.aspect = i;
            if (!fits(sel[1], i)) {
                sel[1] = 0;
                Store.setShareTpl(a, 0);
            }
            styleChips.run();
            render.run();
        }));
        pages[0].addView(label(a, t2("الإطار", "Frame")));
        pages[0].addView(PageShare.chips(a, new String[]{t2("بدون", "None"), t2("بسيط", "Simple"), t2("مزدوج", "Double"), t2("زوايا", "Corners"), t2("معيّنات", "Diamonds")}, o.frame, i -> {
            o.frame = i;
            render.run();
        }));

        int[][] themes = new int[THEMES.length][];
        for (int i = 0; i < themes.length; i++) themes[i] = new int[]{THEMES[i][BG0], THEMES[i][BG1]};
        int[][] backs = new int[BACKS.length + 1][];
        for (int i = 0; i < BACKS.length; i++) backs[i + 1] = BACKS[i];
        int[][] accents = new int[ACCENTS.length + 1][];
        for (int i = 0; i < ACCENTS.length; i++) accents[i + 1] = new int[]{ACCENTS[i], ACCENTS[i]};
        pages[1].addView(label(a, a.getString(R.string.card_color)));
        pages[1].addView(dots(a, themes, sel[0], i -> {
            sel[0] = i;
            Store.setShareTheme(a, i);
            render.run();
        }));
        pages[1].addView(label(a, t2("لون خلفية مخصص", "Custom background")));
        pages[1].addView(dots(a, backs, o.back, i -> {
            o.back = i;
            render.run();
        }));
        pages[1].addView(label(a, t2("لون الزخرفة", "Ornament color")));
        pages[1].addView(dots(a, accents, o.accent, i -> {
            o.accent = i;
            render.run();
        }));
        pages[1].addView(label(a, t2("نمط الخلفية", "Background pattern")));
        pages[1].addView(PageShare.chips(a, new String[]{t2("تدرج", "Gradient"), t2("سادة", "Solid"), t2("شفق", "Aurora"), t2("نقاط", "Dots"), t2("خطوط", "Lines")}, o.bg, i -> {
            o.bg = i;
            render.run();
        }));

        pages[2].addView(label(a, t2("حجم الخط", "Text size")));
        pages[2].addView(PageShare.chips(a, new String[]{t2("صغير", "Small"), t2("متوسط", "Medium"), t2("كبير", "Large")}, o.size, i -> {
            o.size = i;
            render.run();
        }));
        pages[2].addView(label(a, t2("تباعد الأسطر", "Line spacing")));
        pages[2].addView(PageShare.chips(a, new String[]{t2("متقارب", "Tight"), t2("عادي", "Normal"), t2("واسع", "Wide")}, o.spacing, i -> {
            o.spacing = i;
            render.run();
        }));
        pages[2].addView(label(a, t2("لون النص", "Text colour")));
        pages[2].addView(PageShare.chips(a, new String[]{t2("تلقائي", "Auto"), t2("أبيض", "White"), t2("ذهبي", "Gold"), t2("داكن", "Dark")}, o.color, i -> {
            o.color = i;
            render.run();
        }));
        pages[2].addView(label(a, t2("الأقواس", "Verse brackets")));
        pages[2].addView(PageShare.chips(a, new String[]{t2("بدون", "None"), "\uFD3F \uFD3E"}, o.brackets ? 1 : 0, i -> {
            o.brackets = i == 1;
            render.run();
        }));

        pages[3].addView(label(a, t2("اسم السورة بالأعلى", "Surah title")));
        pages[3].addView(PageShare.chips(a, new String[]{t2("إظهار", "Show"), t2("إخفاء", "Hide")}, o.head ? 0 : 1, i -> {
            o.head = i == 0;
            render.run();
        }));
        pages[3].addView(label(a, t2("المرجع أسفل الآية", "Reference")));
        pages[3].addView(PageShare.chips(a, new String[]{t2("إظهار", "Show"), t2("إخفاء", "Hide")}, o.ref ? 0 : 1, i -> {
            o.ref = i == 0;
            render.run();
        }));
        pages[3].addView(label(a, t2("توقيعك أو إهداء (اختياري)", "Signature (optional)")));
        final android.widget.EditText sign = new android.widget.EditText(a);
        sign.setSingleLine(true);
        sign.setText(o.sign);
        sign.setTextSize(15);
        sign.setTextColor(Ui.color(a, R.color.text_primary));
        sign.setHintTextColor(Ui.color(a, R.color.text_hint));
        sign.setHint(t2("اكتب هنا", "Type here"));
        sign.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int st, int c, int af) {
            }

            @Override
            public void onTextChanged(CharSequence s, int st, int before, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                o.sign = s.toString().trim();
                render.run();
            }
        });
        pages[3].addView(sign);

        final int ayah = findAyah(a, text);
        if (ayah >= 0) {
            TextView page = button(a, t2("مشاركة صفحة كاملة أو عدة آيات", "Share a full page or several ayahs"), R.drawable.btn_secondary, R.color.accent_text);
            page.setTextSize(14);
            page.setOnClickListener(v -> {
                dlg[0].dismiss();
                PageShare.show(a, ayah);
            });
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, Ui.dp(a, 44));
            pl.topMargin = Ui.dp(a, 8);
            root.addView(page, pl);
        }

        String[] first = {t2("واتساب", "WhatsApp"), t2("مشاركة", "Share"), t2("حفظ", "Save"), t2("المزيد", "More")};
        LinearLayout bar = new LinearLayout(a);
        for (int i = 0; i < first.length; i++) {
            final int m = i;
            TextView b = button(a, first[i], i == 0 ? R.drawable.btn_primary : R.drawable.btn_secondary, i == 0 ? R.color.on_accent : R.color.text_primary);
            b.setTextSize(14);
            b.setSingleLine(true);
            b.setOnClickListener(v -> {
                if (m < 3) {
                    export(a, surahName, ayahNo, text, sel, face, m == 0 ? 1 : m == 1 ? 0 : 5, o.copy(), dlg[0], busy);
                    return;
                }
                String[] more = {"Instagram", "Telegram", "Facebook", t2("ضبط كخلفية للشاشة", "Set as wallpaper"),
                        a.getString(R.string.card_share_text), t2("نسخ النص", "Copy text")};
                new Dlg(a).setItems(more, (x, w) -> {
                    if (w < 3) export(a, surahName, ayahNo, text, sel, face, 2 + w, o.copy(), dlg[0], busy);
                    else if (w == 3) export(a, surahName, ayahNo, text, sel, face, 6, o.copy(), dlg[0], busy);
                    else if (w == 4) {
                        dlg[0].dismiss();
                        Intent in = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, plain);
                        a.startActivity(Intent.createChooser(in, a.getString(R.string.quran_share)));
                    } else {
                        android.content.ClipboardManager cm = (android.content.ClipboardManager) a.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("quran", plain));
                        Ui.toast(a, a.getString(R.string.quran_copied));
                    }
                }).show();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(a, 46), 1f);
            if (i < first.length - 1) lp.setMarginEnd(Ui.dp(a, 6));
            bar.addView(b, lp);
        }
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, -2);
        bl.topMargin = Ui.dp(a, 8);
        root.addView(bar, bl);

        dlg[0] = new Dlg(a).setView(root).create();
        dlg[0].setOnDismissListener(d -> gen[0]++);
        dlg[0].show();
        render.run();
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
}
