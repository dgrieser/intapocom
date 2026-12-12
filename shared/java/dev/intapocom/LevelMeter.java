package dev.intapocom;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

import java.util.Arrays;

@android.annotation.SuppressLint("ViewConstructor") // Created programmatically with required style parameters.
final class LevelMeter extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TileStyle.Meter type;
    private final float dp;
    private final float[] history = new float[17];
    private int peak = -1;
    private float fraction;
    private long lastTime;
    private boolean preview;

    LevelMeter(Context context, TileStyle.Meter type, int ink) {
        super(context);
        this.type = type;
        paint.setColor(ink);
        dp = getResources().getDisplayMetrics().density;
        if (type == TileStyle.Meter.HIDDEN) setVisibility(GONE);
    }

    void preview() {
        preview = true;
        invalidate();
    }

    void level(int value) {
        if (type == TileStyle.Meter.HIDDEN || preview) return;
        if (type == TileStyle.Meter.WAVE && value >= 0) {
            System.arraycopy(history, 1, history, 0, history.length - 1);
            history[history.length - 1] = strength(value);
        } else if (peak == value) return;
        if (value < 0) Arrays.fill(history, 0);
        peak = value;
        invalidate();
    }

    private static float strength(int value) {
        return value <= 8 ? 0 : (float) Math.min(1, Math.log(value / 8.0) / Math.log(2048));
    }

    // Repeat the same envelope on each preview so the styles can be compared.
    private static float demo(long time) {
        double phase = (time % 4800) * Math.PI / 2400;
        return (float) (.50 + .24 * Math.sin(2 * phase) + .16 * Math.sin(5 * phase) + .08 * Math.cos(9 * phase));
    }

    @Override protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        if (preview) {
            boolean animate = ValueAnimator.areAnimatorsEnabled();
            if (!animate) now = 280;
            fraction = demo(now);
            if (type == TileStyle.Meter.WAVE) {
                for (int i = 0; i < history.length; i++) history[i] = demo(now - (history.length - 1 - i) * 100L);
            }
            // Only schedule another frame while this preview is being drawn.
            if (animate) postInvalidateDelayed(40);
        } else {
            float goal = strength(peak);
            float decay = Math.max(.016f, (now - lastTime) / 340f);
            lastTime = now;
            fraction = peak < 0 ? 0 : Math.max(goal, fraction - decay);
            if (fraction > goal && type != TileStyle.Meter.WAVE) postInvalidateOnAnimation();
        }
        float y = getHeight() / 2f, width = getWidth();
        switch (type) {
            case LINE, SPLIT -> {
                float half = 2 * dp;
                paint.setAlpha(48);
                canvas.drawRoundRect(0, y - half, width, y + half, half, half, paint);
                paint.setAlpha(220);
                float left = type == TileStyle.Meter.SPLIT ? (1 - fraction) * width / 2 : 0;
                canvas.drawRoundRect(left, y - half, left + width * fraction, y + half, half, half, paint);
                if (type == TileStyle.Meter.SPLIT) {
                    paint.setAlpha(160);
                    canvas.drawCircle(width / 2, y, 3.5f * dp, paint);
                }
            }
            case HIDDEN -> { }
            default -> drawSteps(canvas, width, y);
        }
    }

    private void drawSteps(Canvas canvas, float width, float y) {
        int count = switch (type) {
            case WAVE -> history.length;
            case DOTS -> 10;
            case SEGMENTS -> 9;
            default -> 14;
        };
        float step = width / count;
        float radius = Math.min(step * .29f, 2.2f * dp);
        for (int i = 0; i < count; i++) {
            float x = (i + .5f) * step;
            paint.setAlpha(i < fraction * count ? 224 : 52);
            switch (type) {
                case DOTS -> canvas.drawCircle(x, y, radius, paint);
                case SEGMENTS -> {
                    float half = step * .39f;
                    canvas.drawRoundRect(x-half, y-3*dp, x+half, y+3*dp, dp, dp, paint);
                }
                case WAVE -> {
                    float half = dp * (1.5f + 6.5f * history[i]);
                    paint.setAlpha(52 + (int) (172 * history[i]));
                    canvas.drawRoundRect(x-radius, y-half, x+radius, y+half, radius, radius, paint);
                }
                case BARS, RISING -> {
                    float height = dp * (5f + 11f * i / (count - 1));
                    float bottom = type == TileStyle.Meter.RISING ? y + 8*dp : y + height / 2;
                    canvas.drawRoundRect(x-radius, bottom-height, x+radius, bottom, radius, radius, paint);
                }
                default -> throw new IllegalStateException();
            }
        }
    }
}
