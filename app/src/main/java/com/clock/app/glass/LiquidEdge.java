package com.clock.app.glass;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

final class LiquidEdge extends Drawable {
    private final Paint mSheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLens = stroke();
    private final Paint mShade = stroke();
    private final Paint mRim = stroke();
    private final RectF mRect = new RectF();
    private final float mCorner;
    private final float mDensity;
    private final boolean mNight;

    LiquidEdge(@NonNull Context context, float corner, boolean night) {
        mCorner = corner;
        mDensity = context.getResources().getDisplayMetrics().density;
        mNight = night;
    }

    private static Paint stroke() {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        return paint;
    }

    private static int white(float alpha) {
        return Math.round(alpha * 255f) << 24 | 0x00FFFFFF;
    }

    @Override
    protected void onBoundsChange(@NonNull Rect b) {
        if (b.isEmpty()) {
            return;
        }
        float l = b.left;
        float t = b.top;
        float r = b.right;
        float bottom = b.bottom;
        mSheen.setShader(new LinearGradient(0, t, 0, t + Math.min(b.height() * 0.6f, 72 * mDensity),
                white(mNight ? 0.10f : 0.26f), 0x00FFFFFF, Shader.TileMode.CLAMP));
        mLens.setShader(new LinearGradient(l, t, r, bottom,
                new int[] {white(mNight ? 0.20f : 0.42f), white(mNight ? 0.03f : 0.06f), 0x00FFFFFF,
                        white(mNight ? 0.12f : 0.26f)},
                new float[] {0f, 0.38f, 0.62f, 1f}, Shader.TileMode.CLAMP));
        int shade = mNight ? white(0.07f) : 0x0D000000;
        mShade.setShader(new LinearGradient(l, t, r, bottom,
                new int[] {shade & 0x00FFFFFF, shade & 0x00FFFFFF, shade},
                new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        float high = mNight ? 0.46f : 0.95f;
        float low = mNight ? 0.05f : 0.12f;
        mRim.setShader(new LinearGradient(l, t, r, bottom,
                new int[] {white(high), white(low), white(low), white(high * 0.72f)},
                new float[] {0f, 0.32f, 0.68f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) {
            return;
        }
        float corner = Math.min(mCorner, Math.min(b.width(), b.height()) / 2f);
        mRect.set(b);
        canvas.drawRoundRect(mRect, corner, corner, mSheen);
        ring(canvas, b, corner, 3f * mDensity, mLens);
        ring(canvas, b, corner, 1.5f * mDensity, mShade);
        ring(canvas, b, corner, 0.55f * mDensity, mRim);
    }

    private void ring(Canvas canvas, Rect b, float corner, float width, Paint paint) {
        float half = width / 2f;
        mRect.set(b.left + half, b.top + half, b.right - half, b.bottom - half);
        float r = Math.max(0f, corner - half);
        paint.setStrokeWidth(width);
        canvas.drawRoundRect(mRect, r, r, paint);
    }

    @Override
    public void setAlpha(int alpha) {
        mSheen.setAlpha(alpha);
        mLens.setAlpha(alpha);
        mShade.setAlpha(alpha);
        mRim.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
