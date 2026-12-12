package dev.intapocom;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

@android.annotation.SuppressLint("ViewConstructor") // Created programmatically with required style parameters.
final class LevelMeter extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TileStyle.Meter type;
    private final float dp;
    private int peak = -1;
    private float fraction;
    private long lastTime;

    LevelMeter(Context context, TileStyle.Meter type, int ink) {
        super(context);
        this.type = type;
        paint.setColor(ink);
        dp = getResources().getDisplayMetrics().density;
        if (type == TileStyle.Meter.HIDDEN) setVisibility(GONE);
    }

    void level(int value) {
        if (peak == value || type == TileStyle.Meter.HIDDEN) return;
        peak = value;
        lastTime = android.os.SystemClock.uptimeMillis();
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        float goal = peak <= 8 ? 0 : (float) Math.min(1, Math.log(peak / 8.0) / Math.log(2048));
        long now = android.os.SystemClock.uptimeMillis();
        float decay = Math.max(0.016f, (now - lastTime) / 340f);
        lastTime = now;
        fraction = peak < 0 ? 0 : Math.max(goal, fraction - decay);
        if (fraction > goal) postInvalidateOnAnimation();
        float y = getHeight() / 2f, width = getWidth();
        if (type == TileStyle.Meter.LINE) {
            paint.setAlpha(48);
            canvas.drawRoundRect(0, y - 2*dp, width, y + 2*dp, 2*dp, 2*dp, paint);
            paint.setAlpha(220);
            if (fraction > 0) canvas.drawRoundRect(0, y - 2*dp, width * fraction, y + 2*dp, 2*dp, 2*dp, paint);
            return;
        }
        int count = type == TileStyle.Meter.DOTS ? 10 : 14;
        for (int i = 0; i < count; i++) {
            float x = (i + 0.5f) * width / count;
            float radius = Math.min(width / count * 0.29f, 2.2f*dp);
            paint.setAlpha(i < fraction * count ? 224 : 52);
            if (type == TileStyle.Meter.DOTS) canvas.drawCircle(x, y, radius, paint);
            else {
                float half = (2.5f + 5.5f * i / (count - 1)) * dp;
                canvas.drawRoundRect(x-radius, y-half, x+radius, y+half, radius, radius, paint);
            }
        }
    }
}
