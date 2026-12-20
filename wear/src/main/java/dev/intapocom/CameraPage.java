package dev.intapocom;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;

import java.util.function.IntConsumer;

/** Cancel the control under the finger before switching rooms or talk modes. */
@android.annotation.SuppressLint("ViewConstructor") // Built with the current room and its navigation callback.
final class CameraPage extends LinearLayout {
    private final int slop, index, count, accent;
    private final IntConsumer select;
    private final Runnable switchMode;
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float startX, startY;
    private boolean dragging, multiTouch;

    CameraPage(Context context, int index, int count, int accent, IntConsumer select, Runnable switchMode) {
        super(context);
        this.index = index;
        this.count = count;
        this.accent = accent;
        this.select = select;
        this.switchMode = switchMode;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setOrientation(VERTICAL);
        setWillNotDraw(false);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (count < 2) return;
        float dp = getResources().getDisplayMetrics().density;
        int visible = Math.min(count, 7);
        int start = Math.max(0, Math.min(index - visible / 2, count - visible));
        for (int i = 0; i < visible; i++) {
            boolean current = start + i == index;
            float y = getHeight() / 2f + (i - (visible - 1) / 2f) * 9 * dp;
            dot.setColor(current ? accent : 0xff465364);
            canvas.drawCircle(getWidth() - 13 * dp, y, (current ? 3 : 2) * dp, dot);
        }
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            startX = event.getX();
            startY = event.getY();
            dragging = multiTouch = false;
        }
        float dx = event.getX() - startX;
        float dy = event.getY() - startY;
        if (action == MotionEvent.ACTION_POINTER_DOWN) multiTouch = true;
        if (!dragging && (multiTouch || Math.abs(dy) > slop || Math.abs(dx) > slop)) {
            dragging = true;
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
        }
        if (!dragging) {
            super.dispatchTouchEvent(event);
        } else if (action == MotionEvent.ACTION_UP && !multiTouch) {
            if (count > 1 && Math.abs(dy) > getHeight() / 6f && Math.abs(dy) > Math.abs(dx) * 1.4f) {
                select.accept(Math.floorMod(index + (dy < 0 ? 1 : -1), count));
            } else if (Math.abs(dx) > getWidth() / 6f && Math.abs(dx) > Math.abs(dy) * 1.4f) {
                switchMode.run();
            }
        }
        return true;
    }
}
