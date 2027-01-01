package com.clock.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import java.util.Random;

final class PageArt {
    private PageArt() {
    }

    private static final int PLAIN = 0, DOUBLE = 1, ORNATE = 2, CORNERS = 3, STARS = 4, NIGHT = 5, MARBLE = 6, PARCHMENT = 7, PAPYRUS = 8, ARCH = 9;

    static final class Style {
        final String ar, en;
        final int top, bottom, text, orn, deco, kind;

        Style(String ar, String en, int top, int bottom, int text, int orn, int deco, int kind) {
            this.ar = ar;
            this.en = en;
            this.top = top;
            this.bottom = bottom;
            this.text = text;
            this.orn = orn;
            this.deco = deco;
            this.kind = kind;
        }

        String name() {
            return Lang.isAr() ? ar : en;
        }

        int sub() {
            return (text & 0xFFFFFF) | 0xAA000000;
        }

        float inset() {
            switch (kind) {
                case ORNATE:
                    return 22f;
                case DOUBLE:
                case ARCH:
                    return 14f;
                case CORNERS:
                    return 12f;
                default:
                    return 2f;
            }
        }
    }

    static final Style[] STYLES = {
            new Style("ورقي", "Paper", 0xFFF3E7CF, 0xFFF3E7CF, 0xFF3B2A1A, 0xFF8A6320, 0xFFB08A45, PLAIN),
            new Style("أسود عميق", "Deep black", 0xFF0B0B0D, 0xFF0B0B0D, 0xFFE9E6DD, 0xFFD9B86A, 0xFF8C7440, PLAIN),
            new Style("أخضر فاتح", "Mint", 0xFFE3EFE0, 0xFFE3EFE0, 0xFF1E3320, 0xFF2E7D4F, 0xFF5A9A6E, PLAIN),
            new Style("أخضر داكن", "Forest", 0xFF0E1F17, 0xFF0E1F17, 0xFFE4EFE6, 0xFF8FD3A8, 0xFF3F7A59, PLAIN),
            new Style("كحلي", "Navy", 0xFF101A2E, 0xFF101A2E, 0xFFE3E9F7, 0xFF9DB8F0, 0xFF45598A, PLAIN),
            new Style("وردي", "Rose", 0xFFF8ECEC, 0xFFF8ECEC, 0xFF3D2226, 0xFFA8475A, 0xFFC57A88, PLAIN),
            new Style("أبيض", "White", 0xFFFFFFFF, 0xFFFFFFFF, 0xFF111111, 0xFF0F766E, 0xFF9AA5A4, PLAIN),
            new Style("مصحف المدينة", "Madinah", 0xFFFDF8E9, 0xFFFDF8E9, 0xFF1C1408, 0xFF1F7A5C, 0xFFC59B3C, ORNATE),
            new Style("رقّ قديم", "Parchment", 0xFFF1DFB4, 0xFFE6CC92, 0xFF33220E, 0xFF7C4F16, 0xFF9C6E2C, PARCHMENT),
            new Style("ملكي ذهبي", "Royal gold", 0xFF0F3B2E, 0xFF07211A, 0xFFF7EFD8, 0xFFF0CF7A, 0xFFC9A24B, ORNATE),
            new Style("أندلسي", "Andalusian", 0xFFFBF6EC, 0xFFF4EAD6, 0xFF24170C, 0xFF9B4A2A, 0xFF1D6F78, STARS),
            new Style("ليل ونجوم", "Starry night", 0xFF0B1230, 0xFF1A2454, 0xFFEFF2FF, 0xFFF2D58B, 0xFFB7C4FF, NIGHT),
            new Style("رخام", "Marble", 0xFFF7F6F3, 0xFFE9E7E2, 0xFF1D1D1F, 0xFF7A6A45, 0xFF8F8B82, MARBLE),
            new Style("فيروزي", "Turquoise", 0xFFF2FBFA, 0xFFE2F4F2, 0xFF0C2B2E, 0xFF0B7C86, 0xFF19A7A0, DOUBLE),
            new Style("بردي", "Papyrus", 0xFFEBD8A6, 0xFFDDC483, 0xFF2E2008, 0xFF6F4D12, 0xFF93702E, PAPYRUS),
            new Style("محراب", "Mihrab", 0xFF1B1030, 0xFF2D1B4E, 0xFFF4ECFF, 0xFFE8C77A, 0xFFB48CFF, ARCH),
            new Style("زوايا ذهبية", "Gilded corners", 0xFF17120B, 0xFF251C0F, 0xFFF5E9CC, 0xFFE2B857, 0xFFB98F35, CORNERS),
            new Style("عنّابي", "Burgundy", 0xFF3A0D18, 0xFF22060E, 0xFFFBEBDD, 0xFFF0C27B, 0xFFB9774A, DOUBLE)
    };

    static Style style(int i) {
        return STYLES[Math.max(0, Math.min(STYLES.length - 1, i))];
    }

    private static Paint fill(int c) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(c);
        return p;
    }

    private static Paint line(int c, float w) {
        Paint p = fill(c);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        return p;
    }

    private static int a(int c, int alpha) {
        return (c & 0xFFFFFF) | (alpha << 24);
    }

    private static Path star(float cx, float cy, float ro, float ri) {
        Path s = new Path();
        for (int i = 0; i < 16; i++) {
            double ang = Math.PI * i / 8 - Math.PI / 2;
            float r = i % 2 == 0 ? ro : ri;
            float x = cx + (float) Math.cos(ang) * r, y = cy + (float) Math.sin(ang) * r;
            if (i == 0) s.moveTo(x, y);
            else s.lineTo(x, y);
        }
        s.close();
        return s;
    }

    static void draw(Canvas cv, Style s, float w, float h, float u, float radius) {
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setShader(new LinearGradient(0, 0, 0, h, s.top, s.bottom, Shader.TileMode.CLAMP));
        RectF all = new RectF(0, 0, w, h);
        cv.drawRoundRect(all, radius, radius, bg);
        cv.save();
        Path clip = new Path();
        clip.addRoundRect(all, radius, radius, Path.Direction.CW);
        cv.clipPath(clip);
        Random r = new Random(29);
        switch (s.kind) {
            case DOUBLE:
                frame(cv, s, w, h, u, 5f, 2.2f);
                frame(cv, s, w, h, u, 10f, 0.8f);
                break;
            case ORNATE:
                ornate(cv, s, w, h, u);
                break;
            case CORNERS:
                frame(cv, s, w, h, u, 7f, 1f);
                corners(cv, s, w, h, u, 54f);
                break;
            case STARS: {
                Paint p = line(a(s.deco, 0x22), u);
                float cell = 64f * u;
                for (float y = cell / 2; y < h + cell; y += cell)
                    for (float x = cell / 2; x < w + cell; x += cell) cv.drawPath(star(x, y, cell * 0.44f, cell * 0.24f), p);
                frame(cv, s, w, h, u, 3f, 1.5f);
                break;
            }
            case NIGHT: {
                int n = (int) Math.min(220, w * h / (u * u * 2600f));
                for (int i = 0; i < n; i++)
                    cv.drawCircle(r.nextFloat() * w, r.nextFloat() * h, (0.5f + r.nextFloat() * 1.1f) * u, fill(a(s.deco, 0x30 + r.nextInt(0x60))));
                Path moon = new Path();
                moon.addCircle(w - 40 * u, 44 * u, 17 * u, Path.Direction.CW);
                Path cut = new Path();
                cut.addCircle(w - 33 * u, 40 * u, 15 * u, Path.Direction.CW);
                moon.op(cut, Path.Op.DIFFERENCE);
                cv.drawPath(moon, fill(a(s.orn, 0x88)));
                break;
            }
            case MARBLE: {
                int n = (int) Math.min(40, h / (u * 40f)) + 6;
                for (int i = 0; i < n; i++) {
                    Path v = new Path();
                    float x = r.nextFloat() * w, y = r.nextFloat() * h;
                    v.moveTo(x, y);
                    for (int k = 0; k < 3; k++) {
                        float nx = x + (r.nextFloat() - 0.3f) * 120 * u, ny = y + (r.nextFloat() - 0.5f) * 90 * u;
                        v.quadTo(x + (r.nextFloat() - 0.5f) * 80 * u, y + (r.nextFloat() - 0.5f) * 80 * u, nx, ny);
                        x = nx;
                        y = ny;
                    }
                    cv.drawPath(v, line(a(s.deco, 0x14 + r.nextInt(0x1C)), (0.4f + r.nextFloat() * 1.4f) * u));
                }
                break;
            }
            case PARCHMENT: {
                int n = (int) Math.min(1400, w * h / (u * u * 500f));
                for (int i = 0; i < n; i++)
                    cv.drawCircle(r.nextFloat() * w, r.nextFloat() * h, (0.3f + r.nextFloat()) * u, fill(a(s.deco, 0x10 + r.nextInt(0x28))));
                edges(cv, s, w, h, 36 * u);
                frame(cv, s, w, h, u, 5f, 1f);
                break;
            }
            case PAPYRUS: {
                for (float y = 0; y < h; y += 3.5f * u)
                    cv.drawLine(0, y, w, y + (r.nextFloat() - 0.5f) * 5 * u, line(a(s.deco, 0x08 + r.nextInt(0x18)), (0.5f + r.nextFloat()) * u));
                for (float x = 0; x < w; x += 9 * u)
                    cv.drawLine(x, 0, x + (r.nextFloat() - 0.5f) * 8 * u, h, line(a(s.deco, 0x06 + r.nextInt(0x10)), u));
                edges(cv, s, w, h, 22 * u);
                break;
            }
            case ARCH: {
                float m = 7 * u, peak = Math.min(h * 0.4f, 74 * u);
                Path p = new Path();
                p.moveTo(m, h - m);
                p.lineTo(m, peak);
                p.cubicTo(m, peak * 0.45f, w * 0.36f, peak * 0.45f, w / 2, m);
                p.cubicTo(w * 0.64f, peak * 0.45f, w - m, peak * 0.45f, w - m, peak);
                p.lineTo(w - m, h - m);
                p.close();
                cv.drawPath(p, line(a(s.orn, 0xD0), 1.8f * u));
                cv.save();
                cv.scale((w - 10 * u) / w, (h - 10 * u) / h, w / 2, h / 2);
                cv.drawPath(p, line(a(s.deco, 0x66), u));
                cv.restore();
                break;
            }
            default:
                break;
        }
        cv.restore();
    }

    private static void edges(Canvas cv, Style s, float w, float h, float e) {
        int c = a(s.deco, 0x55), z = a(s.deco, 0);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, e, 0, c, z, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, e, h, p);
        p.setShader(new LinearGradient(w, 0, w - e, 0, c, z, Shader.TileMode.CLAMP));
        cv.drawRect(w - e, 0, w, h, p);
        p.setShader(new LinearGradient(0, 0, 0, e, c, z, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, e, p);
        p.setShader(new LinearGradient(0, h, 0, h - e, c, z, Shader.TileMode.CLAMP));
        cv.drawRect(0, h - e, w, h, p);
    }

    private static void frame(Canvas cv, Style s, float w, float h, float u, float in, float stroke) {
        cv.drawRoundRect(new RectF(in * u, in * u, w - in * u, h - in * u), 10 * u, 10 * u, line(a(s.orn, 0xC8), stroke * u));
    }

    private static void ornate(Canvas cv, Style s, float w, float h, float u) {
        frame(cv, s, w, h, u, 4f, 2.4f);
        frame(cv, s, w, h, u, 18f, 1.4f);
        Paint gold = fill(a(s.deco, 0xE0));
        Paint green = fill(a(s.orn, 0x90));
        float step = 16 * u, m = 11 * u;
        int nx = Math.max(1, Math.round((w - 44 * u) / step));
        int ny = Math.max(1, Math.round((h - 44 * u) / step));
        for (int i = 0; i <= nx; i++) {
            float x = 22 * u + i * (w - 44 * u) / nx;
            Paint p = i % 2 == 0 ? gold : green;
            float rr = i % 2 == 0 ? 4.4f * u : 2.4f * u;
            cv.drawPath(star(x, m, rr, rr * 0.5f), p);
            cv.drawPath(star(x, h - m, rr, rr * 0.5f), p);
        }
        for (int i = 1; i < ny; i++) {
            float y = 22 * u + i * (h - 44 * u) / ny;
            Paint p = i % 2 == 0 ? gold : green;
            float rr = i % 2 == 0 ? 4.4f * u : 2.4f * u;
            cv.drawPath(star(m, y, rr, rr * 0.5f), p);
            cv.drawPath(star(w - m, y, rr, rr * 0.5f), p);
        }
        float[][] c = {{m, m}, {w - m, m}, {m, h - m}, {w - m, h - m}};
        for (float[] k : c) {
            cv.drawCircle(k[0], k[1], 10 * u, fill(s.top));
            cv.drawCircle(k[0], k[1], 10 * u, line(a(s.deco, 0xFF), 1.2f * u));
            cv.drawPath(star(k[0], k[1], 8 * u, 4 * u), fill(a(s.orn, 0xFF)));
            cv.drawCircle(k[0], k[1], 2 * u, gold);
        }
    }

    private static void corners(Canvas cv, Style s, float w, float h, float u, float size) {
        float[][] c = {{0, 0, 1, 1}, {w, 0, -1, 1}, {0, h, 1, -1}, {w, h, -1, -1}};
        float z = size * u;
        for (float[] k : c) {
            cv.save();
            cv.translate(k[0], k[1]);
            cv.scale(k[2], k[3]);
            for (float f : new float[]{1f, 0.72f, 0.44f})
                cv.drawArc(new RectF(-z * f, -z * f, z * f, z * f), 0, 90, false, line(a(s.deco, 0xB0), 1.4f * u));
            cv.drawPath(star(z * 0.34f, z * 0.34f, z * 0.17f, z * 0.08f), fill(s.orn));
            cv.restore();
        }
    }

    static final class Sheet extends Drawable {
        private final Style s;
        private final float u, radius;

        Sheet(Style s, float u, float radius) {
            this.s = s;
            this.u = u;
            this.radius = radius;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            canvas.save();
            canvas.translate(b.left, b.top);
            PageArt.draw(canvas, s, b.width(), b.height(), u, radius);
            canvas.restore();
        }

        @Override
        public void getOutline(Outline outline) {
            outline.setRoundRect(getBounds(), radius);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    static Drawable sheet(Context c, int style, float radiusDp) {
        return new Sheet(style(style), Ui.dpf(c, 1), Ui.dpf(c, radiusDp));
    }
}
