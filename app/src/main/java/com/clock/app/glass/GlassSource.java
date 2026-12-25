package com.clock.app.glass;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RenderNode;
import android.os.Build;
import android.view.View;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;

public final class GlassSource extends FrameLayout {
    static final boolean HARDWARE = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;

    @Nullable
    final RenderNode node = HARDWARE ? new RenderNode("glass-source") : null;
    boolean sampling = true;
    private final int[] mWindowLoc = new int[2];
    private int mLocVersion = -1;
    private int mNodeW = -1;
    private int mNodeH = -1;
    private int mVersion;
    private boolean mRecordDirty = true;
    private boolean mRecorded;
    private int mRecordedEpoch = -1;
    private float mStampX = Float.NaN;
    private float mStampY = Float.NaN;

    private final ArrayList<GlassView> mGlasses = new ArrayList<>();
    @Nullable
    private ViewTreeObserver mObserver;
    private final ViewTreeObserver.OnPreDrawListener mPreDraw = () -> {
        for (int i = mGlasses.size() - 1; i >= 0; i--) {
            GlassView glass = mGlasses.get(i);
            if (i < mGlasses.size() && mGlasses.get(i) == glass) {
                glass.trackPosition();
            }
        }
        return true;
    };

    public GlassSource(@NonNull Context context) {
        super(context);
    }

    int version() {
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
        if (x != mStampX || y != mStampY) {
            mStampX = x;
            mStampY = y;
            mVersion++;
        }
        return mVersion;
    }

    void windowLocation(int[] out) {
        int version = version();
        if (version != mLocVersion) {
            getLocationInWindow(mWindowLoc);
            mLocVersion = version;
        }
        out[0] = mWindowLoc[0];
        out[1] = mWindowLoc[1];
    }

    private boolean mScrollPaused;

    boolean scrollPaused() {
        return mScrollPaused;
    }

    public void setScrollPaused(boolean paused) {
        if (mScrollPaused == paused) {
            return;
        }
        mScrollPaused = paused;
        for (int i = mGlasses.size() - 1; i >= 0; i--) {
            mGlasses.get(i).invalidate();
        }
    }

    void register(@NonNull GlassView glass) {
        if (!mGlasses.contains(glass)) {
            mGlasses.add(glass);
        }
        listen();
    }

    void unregister(@NonNull GlassView glass) {
        mGlasses.remove(glass);
        if (mGlasses.isEmpty()) {
            unlisten();
        }
    }

    private void listen() {
        if (mObserver == null && isAttachedToWindow() && !mGlasses.isEmpty()) {
            mObserver = getViewTreeObserver();
            mObserver.addOnPreDrawListener(mPreDraw);
        }
    }

    private void unlisten() {
        if (mObserver != null) {
            if (mObserver.isAlive()) {
                mObserver.removeOnPreDrawListener(mPreDraw);
            }
            mObserver = null;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        listen();
    }

    @Override
    protected void onDetachedFromWindow() {
        unlisten();
        super.onDetachedFromWindow();
    }

    public void setSampling(boolean on) {
        if (sampling != on) {
            sampling = on;
            markDirty();
            invalidate();
        }
    }

    private void markDirty() {
        mRecordDirty = true;
        mVersion++;
    }

    @Override
    @SuppressLint("NewApi")
    public void onDescendantInvalidated(@NonNull View child, @NonNull View target) {
        markDirty();
        super.onDescendantInvalidated(child, target);
    }

    @Override
    public void invalidate() {
        markDirty();
        super.invalidate();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void invalidate(Rect dirty) {
        markDirty();
        super.invalidate(dirty);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void invalidate(int l, int t, int r, int b) {
        markDirty();
        super.invalidate(l, t, r, b);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (changed) {
            markDirty();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        markDirty();
    }

    @Override
    protected void onScrollChanged(int l, int t, int oldl, int oldt) {
        super.onScrollChanged(l, t, oldl, oldt);
        markDirty();
    }

    @Override
    public void onViewAdded(View child) {
        super.onViewAdded(child);
        markDirty();
    }

    @Override
    public void onViewRemoved(View child) {
        super.onViewRemoved(child);
        markDirty();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        markDirty();
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (node != null && sampling && GlassEngine.liveBlur() && canvas.isHardwareAccelerated()) {
            int w = getWidth();
            int h = getHeight();
            boolean resized = mNodeW != w || mNodeH != h;
            if (resized) {
                mNodeW = w;
                mNodeH = h;
                node.setPosition(0, 0, w, h);
            }
            int epoch = GlassEngine.epoch();
            if (mRecordDirty || resized || !mRecorded || mRecordedEpoch != epoch) {
                mRecordDirty = false;
                mRecordedEpoch = epoch;
                Canvas recording = node.beginRecording();
                try {
                    super.dispatchDraw(recording);
                } finally {
                    node.endRecording();
                }
                mRecorded = true;
                mVersion++;
            }
            canvas.drawRenderNode(node);
        } else {
            mRecorded = false;
            super.dispatchDraw(canvas);
        }
    }
}
