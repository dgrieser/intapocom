package dev.intapocom;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.graphics.Rect;
import android.view.DragEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.ScrollView;

import java.util.List;
import java.util.function.BiConsumer;

// Drag by the grip. A tap offers the same move by position for keyboard and screen reader users.
final class TileOrder implements View.OnDragListener {
    private final UiActivity ui;
    private final ScrollView scroll;
    private final List<TileView> views;
    private final List<TalkTarget> targets;
    private final BiConsumer<Integer, Integer> move;
    private int from, target = -1;
    private float x, y;
    private final Rect rect = new Rect();
    private final Runnable edgeScroll = new Runnable() {
        @Override public void run() {
            if (target < 0 || !scroll.isAttachedToWindow()) return;
            int edge = Math.min(ui.dp(54), scroll.getHeight() / 4);
            int direction = y < edge ? -1 : y > scroll.getHeight() - edge ? 1 : 0;
            if (direction != 0 && scroll.canScrollVertically(direction)) {
                scroll.scrollBy(0, ui.dp(8) * direction);
                locate();
                scroll.postOnAnimation(this);
            }
        }
    };

    TileOrder(UiActivity ui, ScrollView scroll, List<TileView> views, List<TalkTarget> targets,
              BiConsumer<Integer, Integer> move) {
        this.ui = ui;
        this.scroll = scroll;
        this.views = views;
        this.targets = targets;
        this.move = move;
        scroll.setOnDragListener(this);
        for (int i = 0; i < views.size(); i++) bind(i);
    }

    @SuppressLint("ClickableViewAccessibility")
    private void bind(int index) {
        TileView tile = views.get(index);
        if (views.size() < 2) {
            tile.grip.setVisibility(View.GONE);
            return;
        }
        tile.grip.setOnClickListener(v -> {
            String[] positions = new String[targets.size()];
            for (int i = 0; i < positions.length; i++) positions[i] = (i + 1) + "   " + targets.get(i).label();
            new AlertDialog.Builder(ui).setTitle("Move " + targets.get(index).label() + " to")
                    .setItems(positions, (d, to) -> move.accept(index, to)).show();
        });
        int slop = ViewConfiguration.get(ui).getScaledTouchSlop();
        tile.grip.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            boolean dragging;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getX();
                        downY = e.getY();
                        dragging = false;
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (!dragging && Math.hypot(e.getX()-downX, e.getY()-downY) >= slop) {
                            from = index;
                            dragging = v.startDragAndDrop(null, new View.DragShadowBuilder(tile), TileOrder.this, 0);
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                        if (!dragging) v.performClick();
                        break;
                }
                return true;
            }
        });
    }

    @Override public boolean onDrag(View view, DragEvent event) {
        if (event.getLocalState() != this) return false;
        switch (event.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED:
                views.get(from).setAlpha(.28f);
                break;
            case DragEvent.ACTION_DRAG_LOCATION:
            case DragEvent.ACTION_DROP:
                x = event.getX();
                y = event.getY();
                locate();
                scroll.removeCallbacks(edgeScroll);
                if (event.getAction() == DragEvent.ACTION_DROP) {
                    int to = target;
                    clear();
                    move.accept(from, to);
                } else scroll.postOnAnimation(edgeScroll);
                break;
            case DragEvent.ACTION_DRAG_EXITED:
            case DragEvent.ACTION_DRAG_ENDED:
                clear();
                break;
        }
        return true;
    }

    private void locate() {
        double nearest = Double.MAX_VALUE;
        int next = from;
        for (int i = 0; i < views.size(); i++) {
            TileView tile = views.get(i);
            tile.getDrawingRect(rect);
            scroll.offsetDescendantRectToMyCoords(tile, rect);
            double distance = Math.hypot(rect.centerX() - x, rect.centerY() - scroll.getScrollY() - y);
            if (distance < nearest) {
                nearest = distance;
                next = i;
            }
        }
        if (next != target) {
            if (target >= 0) highlight(target, 1);
            target = next;
            highlight(next, .90f);
        }
    }

    private void highlight(int index, float scale) {
        views.get(index).setScaleX(scale);
        views.get(index).setScaleY(scale);
    }

    private void clear() {
        scroll.removeCallbacks(edgeScroll);
        if (target >= 0) highlight(target, 1);
        target = -1;
        views.get(from).setAlpha(1);
    }
}
