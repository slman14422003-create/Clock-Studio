package com.clock.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.LinearGradient;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import androidx.core.graphics.ColorUtils;

final class TallyView extends View {
    interface Listener {
        void onCount();

        void onReset();

        void onResetHint();
    }

    private static final int DIGITS = 5;
    private static final int[] SEG = {0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F};

    private Listener listener;
    private int value;
    private float frac, ringShown;
    private String title = "", countLabel = "", resetLabel = "", lcdLeft = "", lcdRight = "";
    private float press, smallPress, resetProg, flash = 1f;
    private ValueAnimator pressA, smallA, resetA, flashA, ringA;
    private boolean smallDown, resetFired;
    private int countPointer = -1;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path[] seg = new Path[7];
    private final Path body = new Path();
    private final RectF rf = new RectF();
    private final RectF bezel = new RectF();
    private final RectF lcd = new RectF();

    private Bitmap base;
    private float d, bw, bx, by, bh, cx;
    private float bigCx, bigCy, bigR, smCx, smCy, smR, ringR;
    private float cellW, cellH, cellGap, digX0, digY0;
    private Shader rimSh, faceSh, glossSh, smRimSh, smFaceSh;
    private boolean night, arabic;
    private int accent, ink, inkGhost, bodyTop, bodyBot;

    TallyView(Context c) {
        super(c);
        d = Ui.dpf(c, 1);
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        setContentDescription(c.getString(R.string.tasbih));
    }

    void setListener(Listener l) {
        listener = l;
    }

    void setTexts(String title, String count, String reset) {
        this.title = title;
        this.countLabel = count;
        this.resetLabel = reset;
        base = null;
        invalidate();
    }

    void setLcdInfo(String left, String right) {
        if (left.equals(lcdLeft) && right.equals(lcdRight)) return;
        lcdLeft = left;
        lcdRight = right;
        invalidate();
    }

    void setValue(int v, float fraction, boolean animate) {
        boolean changed = v != value;
        value = v;
        frac = Math.max(0f, Math.min(1f, fraction));
        if (animate && changed) {
            if (flashA != null) flashA.cancel();
            flashA = ValueAnimator.ofFloat(0f, 1f);
            flashA.setDuration(Anim.D_SHORT);
            flashA.setInterpolator(Anim.OUT);
            flashA.addUpdateListener(a -> {
                flash = (float) a.getAnimatedValue();
                invalidate();
            });
            flashA.start();
        }
        if (ringA != null) ringA.cancel();
        if (animate && frac >= ringShown) {
            ringA = ValueAnimator.ofFloat(ringShown, frac);
            ringA.setDuration(Anim.D_MED);
            ringA.setInterpolator(Anim.OUT);
            ringA.addUpdateListener(a -> {
                ringShown = (float) a.getAnimatedValue();
                invalidate();
            });
            ringA.start();
        } else {
            ringShown = frac;
        }
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w);
        float b = Math.min(width - 32 * d, 300 * d);
        setMeasuredDimension(width, (int) (b * 1.12f + 34 * d));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        bw = Math.min(w - 32 * d, 300 * d);
        bh = bw * 1.12f;
        cx = w / 2f;
        bx = cx - bw / 2f;
        by = 10 * d;
        bigCx = cx - 0.07f * bw;
        bigCy = by + 0.87f * bw;
        bigR = 0.16f * bw;
        ringR = bigR + 0.045f * bw;
        smCx = cx + 0.30f * bw;
        smCy = by + 0.80f * bw;
        smR = 0.058f * bw;
        bezel.set(cx - 0.38f * bw, by + 0.10f * bw, cx + 0.38f * bw, by + 0.68f * bw);
        lcd.set(cx - 0.335f * bw, by + 0.195f * bw, cx + 0.335f * bw, by + 0.505f * bw);
        float pad = 0.035f * bw;
        float areaW = lcd.width() - 2 * pad;
        cellW = areaW / DIGITS * 0.80f;
        cellGap = (areaW - DIGITS * cellW) / (DIGITS - 1);
        cellH = lcd.height() - 0.075f * bw - 0.03f * bw;
        digX0 = lcd.left + pad + 0.05f * cellH;
        digY0 = lcd.top + 0.075f * bw;
        buildSegments(cellW, cellH);
        body.reset();
        float t = 0.30f * bw, bt = 0.5f * bw;
        rf.set(bx, by, bx + bw, by + bh);
        body.addRoundRect(rf, new float[]{t, t, t, t, bt, bt, bt, bt}, Path.Direction.CW);
        buildShaders();
        base = null;
    }

    private void buildShaders() {
        rimSh = new LinearGradient(0, -bigR, 0, bigR, new int[]{0xFFFAFBFC, 0xFFB9BFC6, 0xFF7C838B}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        faceSh = new SweepGradient(0, 0, new int[]{0xFFEEF0F3, 0xFFB3B9C0, 0xFFF6F7F9, 0xFFA8AEB5, 0xFFEEF0F3}, new float[]{0f, 0.25f, 0.5f, 0.75f, 1f});
        glossSh = new RadialGradient(-bigR * 0.30f, -bigR * 0.36f, bigR * 0.95f, new int[]{0x8CFFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP);
        smRimSh = new LinearGradient(0, -smR, 0, smR, new int[]{0xFFF4F6F8, 0xFFA7ADB4, 0xFF737A82}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        smFaceSh = new SweepGradient(0, 0, new int[]{0xFFE4E7EB, 0xFFA9AFB6, 0xFFEFF1F4, 0xFF9EA4AB, 0xFFE4E7EB}, new float[]{0f, 0.25f, 0.5f, 0.75f, 1f});
    }

    private void buildSegments(float w, float h) {
        float t = h * 0.13f, half = t / 2f, gap = t * 0.10f;
        seg[0] = hseg(half + gap, w - half - gap, half, t);
        seg[1] = vseg(w - half, half + gap, h / 2f - gap, t);
        seg[2] = vseg(w - half, h / 2f + gap, h - half - gap, t);
        seg[3] = hseg(half + gap, w - half - gap, h - half, t);
        seg[4] = vseg(half, h / 2f + gap, h - half - gap, t);
        seg[5] = vseg(half, half + gap, h / 2f - gap, t);
        seg[6] = hseg(half + gap, w - half - gap, h / 2f, t);
    }

    private static Path hseg(float x0, float x1, float yc, float t) {
        float h = t / 2f;
        Path s = new Path();
        s.moveTo(x0, yc);
        s.lineTo(x0 + h, yc - h);
        s.lineTo(x1 - h, yc - h);
        s.lineTo(x1, yc);
        s.lineTo(x1 - h, yc + h);
        s.lineTo(x0 + h, yc + h);
        s.close();
        return s;
    }

    private static Path vseg(float xc, float y0, float y1, float t) {
        float h = t / 2f;
        Path s = new Path();
        s.moveTo(xc, y0);
        s.lineTo(xc + h, y0 + h);
        s.lineTo(xc + h, y1 - h);
        s.lineTo(xc, y1);
        s.lineTo(xc - h, y1 - h);
        s.lineTo(xc - h, y0 + h);
        s.close();
        return s;
    }

    private void theme() {
        Context c = getContext();
        night = Appearance.isNight(c);
        arabic = Lang.isAr();
        accent = Ui.color(c, R.color.accent);
        bodyTop = ColorUtils.blendARGB(night ? 0xFF3C414A : 0xFFFFFFFF, accent, night ? 0.10f : 0.06f);
        bodyBot = ColorUtils.blendARGB(night ? 0xFF1F2227 : 0xFFD9E0E8, accent, night ? 0.10f : 0.06f);
        ink = night ? 0xFF7DF7CE : 0xFF1B241A;
        inkGhost = night ? 0x147DF7CE : 0x141B241A;
    }

    private void buildBase() {
        if (getWidth() <= 0 || getHeight() <= 0) return;
        theme();
        if (base != null) base.recycle();
        base = Bitmap.createBitmap(getWidth(), getHeight(), Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(base);

        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        for (int k = 8; k >= 1; k--) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(k * 2.2f * d);
            p.setColor(night ? 0x16000000 : 0x0E1A2A44);
            cv.save();
            cv.translate(0, 9 * d);
            cv.drawPath(body, p);
            cv.restore();
        }
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, by, 0, by + bh, bodyTop, bodyBot, Shader.TileMode.CLAMP));
        cv.drawPath(body, p);
        p.setShader(new LinearGradient(0, by, 0, by + bh * 0.45f, night ? 0x30FFFFFF : 0xB0FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        cv.drawPath(body, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.4f * d);
        p.setColor(night ? 0x40FFFFFF : 0x331A2A44);
        cv.drawPath(body, p);

        p.setStyle(Paint.Style.FILL);
        p.setColor(night ? 0xFF090A0C : 0xFF15181C);
        cv.drawRoundRect(bezel, 0.07f * bw, 0.07f * bw, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1f * d);
        p.setColor(0x26FFFFFF);
        cv.drawRoundRect(bezel, 0.07f * bw, 0.07f * bw, p);

        tp.setStyle(Paint.Style.FILL);
        tp.setColor(0xFFE9ECEF);
        tp.setTextSize(0.052f * bw);
        tp.setLetterSpacing(arabic ? 0f : 0.14f);
        cv.drawText(title, cx, by + 0.158f * bw, tp);
        tp.setTextSize(0.056f * bw);
        float ly = by + 0.608f * bw;
        tp.setColor(0xFFF2F4F6);
        cv.drawText(countLabel, cx - 0.20f * bw, ly, tp);
        cv.drawText(resetLabel, cx + 0.22f * bw, ly, tp);
        tp.setLetterSpacing(0f);

        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, lcd.top, 0, lcd.bottom,
                night ? 0xFF133A32 : 0xFFCBD6C2, night ? 0xFF0B2822 : 0xFFB5C3AA, Shader.TileMode.CLAMP));
        cv.drawRoundRect(lcd, 0.03f * bw, 0.03f * bw, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * d);
        p.setColor(0x55000000);
        cv.drawRoundRect(lcd, 0.03f * bw, 0.03f * bw, p);

        p.setStyle(Paint.Style.FILL);
        p.setColor(inkGhost);
        for (int i = 0; i < DIGITS; i++) {
            cv.save();
            cv.translate(digX0 + i * (cellW + cellGap), digY0);
            cv.skew(-0.1f, 0f);
            for (int s = 0; s < 7; s++) cv.drawPath(seg[s], p);
            cv.restore();
        }

        p.setColor(0x33000000);
        cv.drawCircle(bigCx, bigCy + 1.5f * d, bigR * 1.12f, p);
        cv.drawCircle(smCx, smCy + 1f * d, smR * 1.18f, p);
    }

    @Override
    protected void onDraw(Canvas cv) {
        if (bw <= 0) return;
        if (base == null) buildBase();
        if (base == null) return;
        cv.drawBitmap(base, 0, 0, null);

        int a = (int) (255 * (0.45f + 0.55f * flash));
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        String s = String.valueOf(Math.max(0, value) % (int) Math.pow(10, DIGITS));
        int off = DIGITS - s.length();
        for (int i = off; i < DIGITS; i++) {
            int digit = s.charAt(i - off) - '0';
            int bits = SEG[digit];
            cv.save();
            cv.translate(digX0 + i * (cellW + cellGap), digY0);
            cv.skew(-0.1f, 0f);
            if (night) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.2f * d);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setColor(ColorUtils.setAlphaComponent(ink, (int) (a * 0.28f)));
                for (int k = 0; k < 7; k++) if ((bits & (1 << k)) != 0) cv.drawPath(seg[k], p);
                p.setStyle(Paint.Style.FILL);
            }
            p.setColor(ColorUtils.setAlphaComponent(ink, a));
            for (int k = 0; k < 7; k++) if ((bits & (1 << k)) != 0) cv.drawPath(seg[k], p);
            cv.restore();
        }
        tp.setStyle(Paint.Style.FILL);
        tp.setLetterSpacing(0f);
        tp.setTextSize(0.04f * bw);
        tp.setColor(ColorUtils.setAlphaComponent(ink, 170));
        float ty = lcd.top + 0.058f * bw;
        tp.setTextAlign(Paint.Align.LEFT);
        cv.drawText(lcdLeft, lcd.left + 0.035f * bw, ty, tp);
        tp.setTextAlign(Paint.Align.RIGHT);
        cv.drawText(lcdRight, lcd.right - 0.035f * bw, ty, tp);
        tp.setTextAlign(Paint.Align.CENTER);

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(0.02f * bw);
        p.setColor(night ? 0x22FFFFFF : 0x1A1A2A44);
        cv.drawCircle(bigCx, bigCy, ringR, p);
        if (ringShown > 0.002f) {
            p.setColor(accent);
            rf.set(bigCx - ringR, bigCy - ringR, bigCx + ringR, bigCy + ringR);
            cv.drawArc(rf, -90f, 360f * ringShown, false, p);
        }
        p.setStrokeCap(Paint.Cap.BUTT);

        drawButton(cv, bigCx, bigCy, bigR, press, rimSh, faceSh, true);
        drawButton(cv, smCx, smCy, smR, smallPress, smRimSh, smFaceSh, false);

        if (resetProg > 0.01f) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(0.016f * bw);
            p.setColor(Ui.color(getContext(), R.color.bad));
            float rr = smR * 1.55f;
            rf.set(smCx - rr, smCy - rr, smCx + rr, smCy + rr);
            cv.drawArc(rf, -90f, 360f * resetProg, false, p);
            p.setStrokeCap(Paint.Cap.BUTT);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private void drawButton(Canvas cv, float x, float y, float r, float pr, Shader rim, Shader face, boolean big) {
        float sc = 1f - 0.045f * pr;
        cv.save();
        cv.translate(x, y + 1.5f * d * pr);
        cv.scale(sc, sc);
        p.setStyle(Paint.Style.FILL);
        p.setShader(rim);
        cv.drawCircle(0, 0, r, p);
        p.setShader(face);
        cv.drawCircle(0, 0, r * 0.86f, p);
        if (big) {
            p.setShader(glossSh);
            cv.drawCircle(0, 0, r * 0.86f, p);
        }
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, 0.012f * bw));
        p.setColor(0x33000000);
        cv.drawCircle(0, 0, r * 0.62f, p);
        p.setColor(0x66FFFFFF);
        cv.drawCircle(-0.5f * d, -0.7f * d, r * 0.62f, p);
        if (pr > 0.01f) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(ColorUtils.setAlphaComponent(0xFF000000, (int) (46 * pr)));
            cv.drawCircle(0, 0, r, p);
            p.setColor(ColorUtils.setAlphaComponent(accent, (int) (60 * pr)));
            cv.drawCircle(0, 0, r * 0.86f, p);
        }
        cv.restore();
        p.setStyle(Paint.Style.FILL);
    }

    private void animPress(boolean down) {
        if (pressA != null) pressA.cancel();
        pressA = ValueAnimator.ofFloat(press, down ? 1f : 0f);
        pressA.setDuration(down ? 70 : Anim.D_MED);
        pressA.setInterpolator(down ? Anim.OUT : Anim.SPRING);
        pressA.addUpdateListener(a -> {
            press = (float) a.getAnimatedValue();
            invalidate();
        });
        pressA.start();
    }

    private void animSmall(boolean down) {
        if (smallA != null) smallA.cancel();
        smallA = ValueAnimator.ofFloat(smallPress, down ? 1f : 0f);
        smallA.setDuration(down ? 70 : Anim.D_MED);
        smallA.setInterpolator(down ? Anim.OUT : Anim.SPRING);
        smallA.addUpdateListener(a -> {
            smallPress = (float) a.getAnimatedValue();
            invalidate();
        });
        smallA.start();
    }

    private void startReset() {
        if (resetA != null) resetA.cancel();
        resetFired = false;
        resetA = ValueAnimator.ofFloat(resetProg, 1f);
        resetA.setDuration((long) (900 * (1f - resetProg)) + 1);
        resetA.setInterpolator(new android.view.animation.LinearInterpolator());
        resetA.addUpdateListener(a -> {
            resetProg = (float) a.getAnimatedValue();
            invalidate();
        });
        resetA.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (cancelled || !smallDown) return;
                resetFired = true;
                if (listener != null) listener.onReset();
                backReset();
            }
        });
        resetA.start();
    }

    private void backReset() {
        if (resetA != null) resetA.cancel();
        resetA = ValueAnimator.ofFloat(resetProg, 0f);
        resetA.setDuration(Anim.D_SHORT);
        resetA.addUpdateListener(a -> {
            resetProg = (float) a.getAnimatedValue();
            invalidate();
        });
        resetA.start();
    }

    private boolean inSmall(float x, float y) {
        float r = smR * 1.9f;
        return (x - smCx) * (x - smCx) + (y - smCy) * (y - smCy) <= r * r;
    }

    private boolean inBody(float x, float y) {
        return x >= bx && x <= bx + bw && y >= by && y <= by + bh;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int act = e.getActionMasked();
        int idx = e.getActionIndex();
        switch (act) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                float x = e.getX(idx), y = e.getY(idx);
                if (inSmall(x, y)) {
                    smallDown = true;
                    animSmall(true);
                    startReset();
                    return true;
                }
                if (inBody(x, y)) {
                    countPointer = e.getPointerId(idx);
                    animPress(true);
                    if (listener != null) listener.onCount();
                    return true;
                }
                return act != MotionEvent.ACTION_DOWN ? super.onTouchEvent(e) : false;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (smallDown && (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL)) {
                    smallDown = false;
                    animSmall(false);
                    if (!resetFired) {
                        if (resetA != null) resetA.cancel();
                        backReset();
                        if (act == MotionEvent.ACTION_UP && listener != null) listener.onResetHint();
                    }
                    resetFired = false;
                }
                if (countPointer != -1 && (act != MotionEvent.ACTION_POINTER_UP || e.getPointerId(idx) == countPointer)) {
                    countPointer = -1;
                    animPress(false);
                }
                return true;
            }
            default:
                return true;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (pressA != null) pressA.cancel();
        if (smallA != null) smallA.cancel();
        if (resetA != null) resetA.cancel();
        if (flashA != null) flashA.cancel();
        if (ringA != null) ringA.cancel();
        if (base != null) {
            base.recycle();
            base = null;
        }
    }
}
