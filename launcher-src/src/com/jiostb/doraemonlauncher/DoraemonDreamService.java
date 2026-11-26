package com.jiostb.doraemonlauncher;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.service.dreams.DreamService;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import java.util.Random;

/**
 * OLED-safe minimal Doraemon starlight ambient screensaver.
 * Gently shifts container position periodically to avoid static panel retention.
 */
public class DoraemonDreamService extends DreamService {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random rng = new Random();
    private LinearLayout clockGroup;
    private AmbientParticlesView particles;

    private final Runnable shiftTask = new Runnable() {
        @Override
        public void run() {
            if (clockGroup != null) {
                float dx = (rng.nextFloat() - 0.5f) * 160f;
                float dy = (rng.nextFloat() - 0.5f) * 90f;
                clockGroup.animate().translationX(dx).translationY(dy).setDuration(2400L).start();
            }
            handler.postDelayed(this, 45000L);
        }
    };

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        setScreenBright(false);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        particles = new AmbientParticlesView(this);
        root.addView(particles, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        clockGroup = new LinearLayout(this);
        clockGroup.setOrientation(LinearLayout.VERTICAL);
        clockGroup.setGravity(Gravity.CENTER);

        DoraBellBadge bell = new DoraBellBadge(this);
        LinearLayout.LayoutParams bellLp = new LinearLayout.LayoutParams(96, 96);
        bellLp.bottomMargin = 20;
        clockGroup.addView(bell, bellLp);

        TextClock timeClock = new TextClock(this);
        timeClock.setFormat12Hour("hh:mm");
        timeClock.setFormat24Hour("HH:mm");
        timeClock.setTextSize(68f);
        timeClock.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        timeClock.setTextColor(0xFFEAF6FF);
        timeClock.setGravity(Gravity.CENTER);
        clockGroup.addView(timeClock);

        TextClock dateClock = new TextClock(this);
        dateClock.setFormat12Hour("EEEE, MMM d  •  a");
        dateClock.setFormat24Hour("EEEE, MMM d");
        dateClock.setTextSize(16f);
        dateClock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        dateClock.setTextColor(0x9900B8FF);
        dateClock.setLetterSpacing(0.14f);
        dateClock.setGravity(Gravity.CENTER);
        clockGroup.addView(dateClock);

        FrameLayout.LayoutParams centerLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        root.addView(clockGroup, centerLp);

        setContentView(root);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        handler.post(shiftTask);
    }

    @Override
    public void onDreamingStopped() {
        handler.removeCallbacks(shiftTask);
        super.onDreamingStopped();
    }

    private static final class DoraBellBadge extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF ring = new RectF();

        DoraBellBadge(android.content.Context ctx) {
            super(ctx);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float r = Math.min(cx, cy) * 0.85f;

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3f);
            paint.setColor(0xAA00A8FF);
            ring.set(cx - r, cy - r, cx + r, cy + r);
            canvas.drawOval(ring, paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFE53935);
            canvas.drawRect(cx - r * 0.45f, cy + r * 0.25f, cx + r * 0.45f, cy + r * 0.42f, paint);

            paint.setColor(0xFFFFD54F);
            canvas.drawCircle(cx, cy + r * 0.42f, r * 0.20f, paint);

            paint.setColor(0xFF060B18);
            canvas.drawCircle(cx, cy + r * 0.44f, r * 0.055f, paint);
        }
    }
}
