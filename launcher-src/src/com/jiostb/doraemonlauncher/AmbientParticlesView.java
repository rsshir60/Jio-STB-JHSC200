package com.jiostb.doraemonlauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import java.util.Random;

/**
 * Lightweight GPU-drawn drifting starlight motes for anime atmosphere.
 * Pauses cleanly when detached or hidden to preserve STB CPU/GPU budget.
 */
public class AmbientParticlesView extends View {
    private static final int COUNT = 26;
    private final float[] x = new float[COUNT];
    private final float[] y = new float[COUNT];
    private final float[] radius = new float[COUNT];
    private final float[] speed = new float[COUNT];
    private final float[] drift = new float[COUNT];
    private final int[] alpha = new int[COUNT];
    private final boolean[] cyan = new boolean[COUNT];

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random rng = new Random(42L);
    private boolean running = true;
    private boolean initialized = false;
    private int widthPx = 0;
    private int heightPx = 0;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            step();
            invalidate();
            postDelayed(this, 33L); // ~30fps smooth ambient drift
        }
    };

    public AmbientParticlesView(Context context) {
        super(context);
        setWillNotDraw(false);
    }

    public void setParticlesEnabled(boolean enabled) {
        this.running = enabled;
        removeCallbacks(ticker);
        setVisibility(enabled ? VISIBLE : GONE);
        if (enabled && isAttachedToWindow()) {
            post(ticker);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        widthPx = w;
        heightPx = h;
        if (w > 0 && h > 0 && !initialized) {
            for (int i = 0; i < COUNT; i++) {
                resetParticle(i, true);
            }
            initialized = true;
        }
    }

    private void resetParticle(int i, boolean randomY) {
        float maxH = Math.max(1f, heightPx * 0.78f);
        x[i] = rng.nextFloat() * Math.max(1f, widthPx);
        y[i] = randomY ? (rng.nextFloat() * maxH) : maxH;
        radius[i] = 1.6f + rng.nextFloat() * 3.0f;
        speed[i] = 0.28f + rng.nextFloat() * 0.55f;
        drift[i] = (rng.nextFloat() - 0.5f) * 0.25f;
        alpha[i] = 55 + rng.nextInt(135);
        cyan[i] = rng.nextInt(3) != 0;
    }

    private void step() {
        if (!initialized) return;
        for (int i = 0; i < COUNT; i++) {
            y[i] -= speed[i];
            x[i] += drift[i];
            if (y[i] < -10f || x[i] < -10f || x[i] > widthPx + 10f) {
                resetParticle(i, false);
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!running || !initialized) return;
        for (int i = 0; i < COUNT; i++) {
            paint.setColor(cyan[i] ? 0xFF00C2FF : 0xFFFFFFFF);
            paint.setAlpha(alpha[i]);
            canvas.drawCircle(x[i], y[i], radius[i], paint);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (running) {
            removeCallbacks(ticker);
            post(ticker);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(ticker);
        super.onDetachedFromWindow();
    }
}
