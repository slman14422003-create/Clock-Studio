package com.clock.app.glass;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlendMode;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import java.util.Random;

public class GlassView extends FrameLayout {
    private static final float SATURATION = 1.5f;
    private static final float LENS_MAX_SCREEN_SHARE = 0.4f;
    private static final int NOISE_ALPHA = 10;
    private static final int FALLBACK_ALPHA = 0xEB;
    private static Bitmap sNoise;

    private final float mDensity;
    private final Paint mTintPaint = new Paint();
    private final Paint mNoisePaint = new Paint();
    private final Paint mRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRimRect = new RectF();
    private final int[] mLoc = new int[2];
    private final int[] mSourceLoc = new int[2];
    private LiquidEdge mEdge;
    private GlassSource mSource;
    private RenderNode mNode;
    private Object mLens;
    private Object mHighlight;
    private int mTint = 0x66121212;
    private float mCorner;
    private float mBlurDp = 4f;
    private int mRecordedX = Integer.MIN_VALUE;
    private int mRecordedY = Integer.MIN_VALUE;
    private int mEffectW = -1;
    private int mEffectH = -1;
    private int mEffectEpoch = -1;
    private int mLensQuality = -1;
    private int mSeenVersion = -1;
    private float mStampX = Float.NaN;
    private float mStampY = Float.NaN;
    private boolean mInsideSource;

    public GlassView(@NonNull Context context) {
        super(context);
        mDensity = getResources().getDisplayMetrics().density;
        mCorner = 24 * mDensity;
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        mEdge = new LiquidEdge(context, mCorner, night);
        setWillNotDraw(false);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius(view.getWidth(), view.getHeight()));
                outline.setAlpha(0.4f);
            }
        });
        setClipToOutline(true);
        mNoisePaint.setShader(new BitmapShader(noise(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        mNoisePaint.setAlpha(NOISE_ALPHA);
        mRimPaint.setStyle(Paint.Style.STROKE);
        mRimPaint.setStrokeWidth(mDensity);
        mRimPaint.setMaskFilter(new BlurMaskFilter(0.25f * mDensity, BlurMaskFilter.Blur.NORMAL));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            mRimPaint.setBlendMode(BlendMode.PLUS);
        }
    }

    public void setSource(GlassSource source) {
        if (mSource != source && mSource != null) {
            mSource.unregister(this);
        }
        mSource = source;
        if (source != null && isAttachedToWindow()) {
            source.register(this);
        }
        if (source != null && source.node != null && mNode == null) {
            mNode = new RenderNode("glass");
        }
        mRecordedX = Integer.MIN_VALUE;
        mSeenVersion = -1;
        invalidate();
    }

    public void setTint(int tint) {
        mTint = tint;
        invalidate();
    }

    public void setCorner(float px) {
        mCorner = px;
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        setEdgeNight(night);
        mEffectW = -1;
        invalidateOutline();
        invalidate();
    }

    public void setEdgeNight(boolean night) {
        mEdge = new LiquidEdge(getContext(), mCorner, night);
        if (getWidth() > 0) {
            mEdge.setBounds(0, 0, getWidth(), getHeight());
        }
        invalidate();
    }

    public void setBlurDp(float dp) {
        mBlurDp = dp;
        mEffectW = -1;
        invalidate();
    }

    private float radius(int w, int h) {
        return Math.min(mCorner, Math.min(w, h) / 2f);
    }

    void trackPosition() {
        GlassSource source = mSource;
        if (source != null && mNode != null && isShown() && GlassEngine.liveBlur() && changedSinceCheck(source)
                && hasMoved()) {
            invalidate();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mInsideSource = false;
        for (ViewParent p = getParent(); p != null; p = p.getParent()) {
            if (p instanceof GlassSource) {
                mInsideSource = true;
            }
        }
        if (mSource != null) {
            mSource.register(this);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mSource != null) {
            mSource.unregister(this);
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        mRimRect.set(0, 0, w, h);
        mEdge.setBounds(0, 0, w, h);
    }

    private void updateRim(int w, int h) {
        float r = radius(w, h);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            applyHighlight(w, h, r);
        } else {
            mRimPaint.setShader(new LinearGradient(0, 0, 0, h,
                    new int[] {0x66FFFFFF, 0x14FFFFFF, 0x0AFFFFFF, 0x2EFFFFFF},
                    new float[] {0f, 0.35f, 0.7f, 1f}, Shader.TileMode.CLAMP));
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private void applyHighlight(int w, int h, float r) {
        RuntimeShader shader = (RuntimeShader) mHighlight;
        if (shader == null) {
            shader = new RuntimeShader(GlassShaders.HIGHLIGHT_AGSL);
            shader.setColorUniform("color", 0x80FFFFFF);
            shader.setFloatUniform("angle", (float) Math.toRadians(45));
            shader.setFloatUniform("falloff", 1f);
            mHighlight = shader;
        }
        shader.setFloatUniform("size", w, h);
        shader.setFloatUniform("radius", r);
        mRimPaint.setShader(shader);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        boolean live = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !mInsideSource && mNode != null
                && mSource != null && mSource.node != null && !mSource.scrollPaused()
                && GlassEngine.liveBlur() && canvas.isHardwareAccelerated();
        if (live) {
            drawBackdrop(canvas, w, h);
            mTintPaint.setColor(mTint);
        } else {
            mTintPaint.setColor((mTint & 0x00FFFFFF) | (FALLBACK_ALPHA << 24));
        }
        canvas.drawRect(0, 0, w, h, mTintPaint);
        if (GlassEngine.quality() == GlassEngine.QUALITY_FULL) {
            canvas.drawRect(0, 0, w, h, mNoisePaint);
        }
        if (GlassEngine.quality() != GlassEngine.QUALITY_FLAT) {
            updateRim(w, h);
            float r = radius(w, h);
            canvas.drawRoundRect(mRimRect, r, r, mRimPaint);
            mEdge.draw(canvas);
        }
        super.onDraw(canvas);
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    private void drawBackdrop(Canvas canvas, int w, int h) {
        if (mRecordedX == Integer.MIN_VALUE || changedSinceCheck(mSource)) {
            hasMoved();
        }
        mRecordedX = mLoc[0] - mSourceLoc[0];
        mRecordedY = mLoc[1] - mSourceLoc[1];
        mNode.setPosition(0, 0, w, h);
        if (w != mEffectW || h != mEffectH || mEffectEpoch != GlassEngine.epoch()) {
            mEffectW = w;
            mEffectH = h;
            mEffectEpoch = GlassEngine.epoch();
            mNode.setRenderEffect(effect(w, h));
        }
        Canvas recording = mNode.beginRecording();
        recording.translate(-mRecordedX, -mRecordedY);
        Drawable ground = mSource.getBackground();
        if (ground != null) {
            ground.draw(recording);
        }
        recording.drawRenderNode(mSource.node);
        mNode.endRecording();
        canvas.drawRenderNode(mNode);
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    private RenderEffect effect(int w, int h) {
        float blur = mBlurDp * mDensity * (GlassEngine.quality() == GlassEngine.QUALITY_FULL ? 1f : 0.75f);
        ColorMatrix saturate = new ColorMatrix();
        saturate.setSaturation(SATURATION);
        RenderEffect frost = RenderEffect.createBlurEffect(blur, blur,
                RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(saturate)), Shader.TileMode.CLAMP);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !lensAllowed(w, h)) {
            return frost;
        }
        return lensEffect(w, h, frost);
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private RenderEffect lensEffect(int w, int h, RenderEffect frost) {
        int quality = GlassEngine.quality();
        if (mLens == null || mLensQuality != quality) {
            mLens = new RuntimeShader(quality == GlassEngine.QUALITY_FULL
                    ? GlassShaders.REFRACTION_AGSL : GlassShaders.REFRACTION_LITE_AGSL);
            mLensQuality = quality;
        }
        RuntimeShader lens = (RuntimeShader) mLens;
        lens.setFloatUniform("size", w, h);
        lens.setFloatUniform("radius", radius(w, h));
        lens.setFloatUniform("refractionHeight", 24 * mDensity);
        lens.setFloatUniform("refractionAmount", -24 * mDensity);
        lens.setFloatUniform("depthEffect", 1f);
        lens.setFloatUniform("chromaticAberration", 1f);
        return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(lens, "content"), frost);
    }

    private boolean lensAllowed(int w, int h) {
        if (GlassEngine.quality() == GlassEngine.QUALITY_FLAT) {
            return false;
        }
        android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        return (long) w * h <= LENS_MAX_SCREEN_SHARE * metrics.widthPixels * metrics.heightPixels;
    }

    private boolean changedSinceCheck(@NonNull GlassSource source) {
        int version = source.version();
        float x = 0f;
        float y = 0f;
        View v = this;
        while (true) {
            x += v.getLeft() + v.getTranslationX() - v.getScrollX();
            y += v.getTop() + v.getTranslationY() - v.getScrollY();
            ViewParent parent = v.getParent();
            if (!(parent instanceof View)) {
                break;
            }
            v = (View) parent;
        }
        if (version == mSeenVersion && x == mStampX && y == mStampY) {
            return false;
        }
        mSeenVersion = version;
        mStampX = x;
        mStampY = y;
        return true;
    }

    private boolean hasMoved() {
        if (mSource == null) {
            return false;
        }
        getLocationInWindow(mLoc);
        mSource.windowLocation(mSourceLoc);
        return mLoc[0] - mSourceLoc[0] != mRecordedX || mLoc[1] - mSourceLoc[1] != mRecordedY;
    }

    public static Bitmap noise() {
        if (sNoise == null) {
            int size = 96;
            int[] px = new int[size * size];
            Random random = new Random(7);
            for (int i = 0; i < px.length; i++) {
                int v = random.nextInt(256);
                px[i] = 0xFF000000 | (v << 16) | (v << 8) | v;
            }
            sNoise = Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888);
        }
        return sNoise;
    }
}
