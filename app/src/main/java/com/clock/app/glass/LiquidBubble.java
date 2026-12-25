package com.clock.app.glass;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;

public final class LiquidBubble extends View {
    public interface Host {
        void begin();

        void hover(int index);

        void commit(int index);

        void end();
    }

    public interface Touch {
        boolean send(MotionEvent e);
    }

    private static final float ZOOM = 1.22f;
    private final ViewGroup bar;
    private final View row;
    private final View[] items;
    private final Host host;
    private final float density;
    private final int slop;
    private final int fill;
    private final boolean night;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path clip = new Path();
    private LiquidEdge edge;
    private Object node;
    private Object lens;
    private float downX, downY, lastX;
    private boolean held, running;
    private float x, vx, size, vsize, target;
    private int hover = -1;
    private long last;
    private final Runnable longPress = () -> start(lastX);
    private final Runnable frame = this::step;

    public LiquidBubble(ViewGroup bar, View row, View[] items, int fill, boolean night, Host host) {
        super(bar.getContext());
        this.bar = bar;
        this.row = row;
        this.items = items;
        this.fill = fill;
        this.night = night;
        this.host = host;
        density = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public boolean dispatch(MotionEvent e, Touch children) {
        lastX = e.getX();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                held = false;
                bar.removeCallbacks(longPress);
                bar.postDelayed(longPress, 220);
                children.send(e);
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = Math.abs(e.getX() - downX), dy = Math.abs(e.getY() - downY);
                if (!held && (dx > slop || dy > slop)) {
                    bar.removeCallbacks(longPress);
                    if (dx > dy) {
                        start(e.getX());
                    }
                }
                if (held) {
                    if (!running) return true;
                    MotionEvent c = MotionEvent.obtain(e);
                    c.setAction(MotionEvent.ACTION_CANCEL);
                    children.send(c);
                    c.recycle();
                    follow(e.getX());
                    return true;
                }
                return children.send(e);
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                bar.removeCallbacks(longPress);
                if (held) {
                    MotionEvent c = MotionEvent.obtain(e);
                    c.setAction(MotionEvent.ACTION_CANCEL);
                    children.send(c);
                    c.recycle();
                    release(e.getActionMasked() == MotionEvent.ACTION_UP);
                    return true;
                }
                return children.send(e);
            default:
                return held || children.send(e);
        }
    }

    private int offset(View v, boolean horizontal) {
        int sum = 0;
        while (v != null && v != bar) {
            sum += horizontal ? v.getLeft() : v.getTop();
            v = (View) v.getParent();
        }
        return sum;
    }

    private float center(int i) {
        return offset(row, true) + items[i].getLeft() + items[i].getWidth() / 2f;
    }

    private int nearest(float at) {
        int best = 0;
        for (int i = 1; i < items.length; i++) {
            if (Math.abs(center(i) - at) < Math.abs(center(best) - at)) best = i;
        }
        return best;
    }

    private void start(float at) {
        ViewGroup parent = (ViewGroup) bar.getParent();
        if (held || parent == null || items[0].getWidth() == 0) return;
        held = true;
        parent.requestDisallowInterceptTouchEvent(true);
        parent.setClipChildren(false);
        parent.setClipToPadding(false);
        int w = Math.round(Math.max(items[0].getWidth() * 1.5f, bar.getHeight() * 1.6f));
        int h = Math.round(bar.getHeight() * 1.34f);
        if (getParent() == null) {
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
            lp.gravity = android.view.Gravity.TOP | android.view.Gravity.LEFT;
            parent.addView(this, lp);
            edge = new LiquidEdge(getContext(), h / 2f, night);
            edge.setBounds(0, 0, w, h);
            size = 0.66f;
            x = center(nearest(at));
            vx = vsize = 0f;
            hover = -1;
            setAlpha(0f);
            host.begin();
        }
        bar.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        follow(at);
        if (!running) {
            running = true;
            last = SystemClock.uptimeMillis();
            postOnAnimation(frame);
        }
    }

    private void follow(float at) {
        target = Math.max(Math.min(center(0), center(items.length - 1)),
                Math.min(Math.max(center(0), center(items.length - 1)), at));
        int n = nearest(target);
        if (n != hover) {
            hover = n;
            bar.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            host.hover(n);
        }
    }

    private void release(boolean commit) {
        held = false;
        int n = nearest(target);
        target = center(n);
        host.commit(commit ? n : -1);
    }

    private void step() {
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.032f, (now - last) / 1000f);
        last = now;
        float goal = held ? 1f : 0.66f;
        for (int i = 0; i < 4; i++) {
            float t = dt / 4f;
            vx += (520f * (target - x) - 34f * vx) * t;
            x += vx * t;
            vsize += (380f * (goal - size) - 26f * vsize) * t;
            size += vsize * t;
        }
        if (!held && size < 0.72f) {
            running = false;
            if (getParent() != null) ((ViewGroup) getParent()).removeView(this);
            host.end();
            return;
        }
        float stretch = Math.min(0.2f, Math.abs(vx) / (density * 4200f));
        setScaleX(size * (1f + stretch));
        setScaleY(size * (1f - stretch * 0.55f));
        setAlpha(Math.max(0f, Math.min(1f, (size - 0.7f) / 0.2f)));
        setX(bar.getX() + x - getLayoutParams().width / 2f);
        setY(bar.getY() + (bar.getHeight() - getLayoutParams().height) / 2f);
        invalidate();
        postOnAnimation(frame);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(frame);
        running = false;
        super.onDetachedFromWindow();
    }

    private void content(Canvas c, int w, int h) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(fill);
        c.drawRect(0, 0, w, h, paint);
        c.save();
        c.translate(w / 2f, h / 2f);
        c.scale(ZOOM, ZOOM);
        c.translate(-(x - offset(row, true)), -row.getHeight() / 2f);
        row.draw(c);
        c.restore();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0 || edge == null) return;
        rect.set(0, 0, w, h);
        clip.rewind();
        clip.addRoundRect(rect, h / 2f, h / 2f, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clip);
        if (Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated() && GlassEngine.liveBlur()) {
            refract(canvas, w, h);
        } else {
            content(canvas, w, h);
        }
        canvas.restore();
        edge.draw(canvas);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f * density);
        paint.setColor(night ? 0x73FFFFFF : 0x40000000);
        canvas.drawRoundRect(rect, h / 2f, h / 2f, paint);
    }

    @androidx.annotation.RequiresApi(33)
    private void refract(Canvas canvas, int w, int h) {
        if (node == null) {
            node = new RenderNode("bubble");
            lens = new RuntimeShader(GlassShaders.REFRACTION_AGSL);
        }
        RenderNode n = (RenderNode) node;
        RuntimeShader s = (RuntimeShader) lens;
        n.setPosition(0, 0, w, h);
        s.setFloatUniform("size", w, h);
        s.setFloatUniform("radius", h / 2f);
        s.setFloatUniform("refractionHeight", 20 * density);
        s.setFloatUniform("refractionAmount", -26 * density);
        s.setFloatUniform("depthEffect", 1f);
        s.setFloatUniform("chromaticAberration", 1f);
        n.setRenderEffect(RenderEffect.createRuntimeShaderEffect(s, "content"));
        Canvas rec = n.beginRecording();
        try {
            content(rec, w, h);
        } finally {
            n.endRecording();
        }
        canvas.drawRenderNode(n);
    }
}
