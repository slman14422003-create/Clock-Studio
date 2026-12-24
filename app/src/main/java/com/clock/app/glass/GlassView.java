package com.clock.app.glass;

import android.content.Context;
import android.graphics.BlendMode;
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
import android.os.Build;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

public class GlassView extends FrameLayout {
    private final float density;
    private final RenderNode node = Build.VERSION.SDK_INT >= 31 ? new RenderNode("glass") : null;
    private final Paint tintPaint = new Paint();
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rimRect = new RectF();
    private final int[] loc = new int[2];
    private final int[] srcLoc = new int[2];
    private GlassSource source;
    private int tint = 0x66121212;
    private float corner;
    private float blurDp = 4f;
    private int lastX = Integer.MIN_VALUE;
    private int lastY;
    private int lastSrcX;
    private int lastSrcY;
    private boolean insideSource;
    private boolean effectDirty = true;
    private int effectEpoch = -1;
    private Object lens;
    private int lensQuality = -1;
    private Object highlight;

    private final ViewTreeObserver.OnPreDrawListener preDraw = () -> {
        if (source != null && isShown()) {
            getLocationInWindow(loc);
            source.getLocationInWindow(srcLoc);
            if (loc[0] != lastX || loc[1] != lastY || srcLoc[0] != lastSrcX || srcLoc[1] != lastSrcY) {
                lastX = loc[0];
                lastY = loc[1];
                lastSrcX = srcLoc[0];
                lastSrcY = srcLoc[1];
                invalidate();
            }
        }
        return true;
    };

    public GlassView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        corner = 24f * density;
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(density);
        if (Build.VERSION.SDK_INT >= 29) rimPaint.setBlendMode(BlendMode.PLUS);
        setWillNotDraw(false);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius(view.getWidth(), view.getHeight()));
                outline.setAlpha(0.4f);
            }
        });
        setClipToOutline(true);
    }

    public void setSource(GlassSource value) {
        if (source != value) {
            source = value;
            lastX = Integer.MIN_VALUE;
            invalidate();
        }
    }

    public void setTint(int value) {
        if (tint != value) {
            tint = value;
            invalidate();
        }
    }

    public void setCorner(float px) {
        if (corner != px) {
            corner = px;
            effectDirty = true;
            rebuildRim();
            invalidateOutline();
            invalidate();
        }
    }

    public void setBlurDp(float value) {
        if (blurDp != value) {
            blurDp = value;
            effectDirty = true;
            invalidate();
        }
    }

    private float radius(int w, int h) {
        return Math.min(corner, Math.min(w, h) / 2f);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        insideSource = false;
        for (ViewParent p = getParent(); p != null; p = p.getParent()) {
            if (p instanceof GlassSource) insideSource = true;
        }
        getViewTreeObserver().addOnPreDrawListener(preDraw);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (getViewTreeObserver().isAlive()) getViewTreeObserver().removeOnPreDrawListener(preDraw);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        effectDirty = true;
        rebuildRim();
    }

    private void rebuildRim() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        rimRect.set(0f, 0f, w, h);
        if (Build.VERSION.SDK_INT >= 33) {
            RuntimeShader shader = (RuntimeShader) highlight;
            if (shader == null) {
                shader = new RuntimeShader(GlassShaders.HIGHLIGHT);
                shader.setColorUniform("color", 0x80FFFFFF);
                shader.setFloatUniform("angle", (float) Math.toRadians(45.0));
                shader.setFloatUniform("falloff", 1f);
                highlight = shader;
            }
            shader.setFloatUniform("size", (float) w, (float) h);
            shader.setFloatUniform("radius", radius(w, h));
            rimPaint.setShader(shader);
        } else {
            rimPaint.setShader(new LinearGradient(0f, 0f, 0f, h,
                    new int[]{0x66FFFFFF, 0x14FFFFFF, 0x0AFFFFFF, 0x2EFFFFFF},
                    new float[]{0f, 0.35f, 0.7f, 1f}, Shader.TileMode.CLAMP));
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        boolean live = Build.VERSION.SDK_INT >= 31 && source != null && !insideSource
                && source.node.hasDisplayList() && GlassEngine.liveBlur() && canvas.isHardwareAccelerated();
        if (live) {
            drawBackdrop(canvas, w, h);
            tintPaint.setColor(tint);
        } else {
            tintPaint.setColor((tint & 0x00FFFFFF) | (0xEB << 24));
        }
        canvas.drawRect(0f, 0f, w, h, tintPaint);
        if (GlassEngine.quality() != GlassEngine.QUALITY_FLAT) {
            float r = radius(w, h);
            canvas.drawRoundRect(rimRect, r, r, rimPaint);
        }
    }

    private void drawBackdrop(Canvas canvas, int w, int h) {
        getLocationInWindow(loc);
        source.getLocationInWindow(srcLoc);
        lastX = loc[0];
        lastY = loc[1];
        lastSrcX = srcLoc[0];
        lastSrcY = srcLoc[1];
        node.setPosition(0, 0, w, h);
        if (effectDirty || effectEpoch != GlassEngine.epoch()) {
            effectDirty = false;
            effectEpoch = GlassEngine.epoch();
            node.setRenderEffect(buildEffect(w, h));
        }
        Canvas recording = node.beginRecording();
        try {
            int ground = source.ground();
            if (ground != 0) recording.drawColor(ground);
            recording.translate(srcLoc[0] - loc[0], srcLoc[1] - loc[1]);
            recording.drawRenderNode(source.node);
        } finally {
            node.endRecording();
        }
        canvas.drawRenderNode(node);
    }

    private RenderEffect buildEffect(int w, int h) {
        boolean full = GlassEngine.quality() == GlassEngine.QUALITY_FULL;
        float blur = blurDp * density * (full ? 1f : 0.75f);
        ColorMatrix saturate = new ColorMatrix();
        saturate.setSaturation(1.5f);
        RenderEffect frost = RenderEffect.createBlurEffect(blur, blur,
                RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(saturate)), Shader.TileMode.CLAMP);
        if (Build.VERSION.SDK_INT < 33 || !lensAllowed(w, h)) return frost;
        if (lens == null || lensQuality != GlassEngine.quality()) {
            lens = new RuntimeShader(full ? GlassShaders.REFRACTION : GlassShaders.LITE);
            lensQuality = GlassEngine.quality();
        }
        RuntimeShader shader = (RuntimeShader) lens;
        shader.setFloatUniform("size", (float) w, (float) h);
        shader.setFloatUniform("radius", radius(w, h));
        shader.setFloatUniform("refractionHeight", 24f * density);
        shader.setFloatUniform("refractionAmount", -24f * density);
        shader.setFloatUniform("depthEffect", 1f);
        if (full) shader.setFloatUniform("chromaticAberration", 1f);
        return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"), frost);
    }

    private boolean lensAllowed(int w, int h) {
        if (GlassEngine.quality() == GlassEngine.QUALITY_FLAT) return false;
        int sw = getResources().getDisplayMetrics().widthPixels;
        int sh = getResources().getDisplayMetrics().heightPixels;
        return (long) w * h <= 0.4f * sw * sh;
    }
}
