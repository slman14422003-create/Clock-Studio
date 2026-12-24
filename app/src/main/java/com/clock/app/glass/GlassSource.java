package com.clock.app.glass;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RenderNode;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

public final class GlassSource extends FrameLayout {
    final RenderNode node = Build.VERSION.SDK_INT >= 31 ? new RenderNode("glass-source") : null;

    private boolean dirty = true;
    private int recordedEpoch = -1;

    public GlassSource(Context context) {
        super(context);
    }

    int ground() {
        return getBackground() instanceof ColorDrawable ? ((ColorDrawable) getBackground()).getColor() : 0;
    }

    @Override
    public void onDescendantInvalidated(View child, View target) {
        dirty = true;
        super.onDescendantInvalidated(child, target);
    }

    @Override
    public void invalidate() {
        dirty = true;
        super.invalidate();
    }

    @Override
    public void onViewAdded(View child) {
        dirty = true;
        super.onViewAdded(child);
    }

    @Override
    public void onViewRemoved(View child) {
        dirty = true;
        super.onViewRemoved(child);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (changed) dirty = true;
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (Build.VERSION.SDK_INT < 31 || getWidth() <= 0 || getHeight() <= 0
                || !canvas.isHardwareAccelerated() || !GlassEngine.liveBlur()) {
            super.dispatchDraw(canvas);
            return;
        }
        boolean resized = node.getWidth() != getWidth() || node.getHeight() != getHeight();
        if (dirty || resized || recordedEpoch != GlassEngine.epoch() || !node.hasDisplayList()) {
            dirty = false;
            recordedEpoch = GlassEngine.epoch();
            node.setPosition(0, 0, getWidth(), getHeight());
            Canvas recording = node.beginRecording();
            try {
                super.dispatchDraw(recording);
            } finally {
                node.endRecording();
            }
        }
        canvas.drawRenderNode(node);
    }
}
