package dev.intapocom;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import static dev.intapocom.UiActivity.*;

@android.annotation.SuppressLint("ViewConstructor") // Created programmatically with required style parameters.
final class TileView extends FrameLayout {
    final LevelMeter meter;
    final TextView state;
    final TextView grip;
    private final LinearLayout content;
    private TextView glyph;
    private View selectionArea;
    private final GradientDrawable surface;
    private final int ink;
    private final UiActivity ui;

    static int foreground(int color) {
        return Color.luminance(color) > 0.21 ? 0xff0c1721 : Color.WHITE;
    }

    TileView(UiActivity ui, String name, TileStyle style, TileStyle.Meter type, boolean edit, boolean group) {
        super(ui);
        this.ui = ui;
        ink = foreground(style.color());
        surface = ui.shape(style.color(), 22);
        setBackground(new RippleDrawable(ColorStateList.valueOf(ink & 0x22ffffff), surface, null));
        int scale = switch (style.size()) {
            case SMALL -> -1;
            case STANDARD -> 0;
            case LARGE -> 1;
            case XL -> 2;
        };
        setMinimumHeight(ui.dp(174 + 44 * scale));
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        content = ui.column();
        content.setGravity(Gravity.CENTER);
        content.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        ui.pad(content, 9, edit ? 32 : 20, 9, 20);
        if (style.display() != TileStyle.Display.TITLE) {
            int size = (style.display() == TileStyle.Display.GLYPH ? 50 : 36) + scale * 6;
            glyph = ui.glyphs.icon(ui, style.glyph(), size, ink);
            content.addView(glyph, FILL, ui.dp(size + 6));
        }
        if (style.display() != TileStyle.Display.GLYPH) {
            TextView title = ui.label(name, style.display() == TileStyle.Display.TITLE ? 22 : 18, ink, true);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setGravity(Gravity.CENTER);
            if (style.display() == TileStyle.Display.BOTH) ui.pad(title, 0, 7, 0, 0);
            content.addView(title, FILL, WRAP);
        }
        state = ui.label("", 13, ink, true);
        state.setGravity(Gravity.CENTER);
        state.setVisibility(GONE);
        ui.pad(state, 0, 4, 0, 0);
        content.addView(state, FILL, WRAP);
        meter = new LevelMeter(ui, edit ? TileStyle.Meter.HIDDEN : type, ink);
        LinearLayout.LayoutParams level = new LinearLayout.LayoutParams(ui.dp(82), ui.dp(18));
        level.topMargin = ui.dp(10);
        content.addView(meter, level);
        addView(content, new LayoutParams(FILL, WRAP, Gravity.CENTER));

        if (group) {
            TextView badge = ui.glyphs.icon(ui, "layers", 16, style.color());
            badge.setBackground(ui.shape(ink, 14));
            LayoutParams mark = new LayoutParams(ui.dp(28), ui.dp(28),
                    Gravity.TOP | (edit ? Gravity.CENTER_HORIZONTAL : Gravity.END));
            mark.topMargin = ui.dp(9);
            if (!edit) mark.setMarginEnd(ui.dp(10));
            addView(badge, mark);
        }
        if (edit) {
            addView(ui.glyphs.icon(ui, "pencil", 17, ink),
                    new LayoutParams(ui.dp(44), ui.dp(44), Gravity.TOP | Gravity.START));
            grip = ui.glyphs.icon(ui, "grip-vertical", 23, ink);
            grip.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            grip.setContentDescription("Move " + name);
            grip.setFocusable(true);
            grip.setBackground(ui.ripple(0x14000000));
            addView(grip, new LayoutParams(ui.dp(48), ui.dp(48), Gravity.TOP | Gravity.END));
        } else grip = null;
    }

    void enableGroupShortcut(boolean openLine, Runnable select) {
        setOnLongClickListener(v -> {
            select.run();
            return true;
        });
        if (openLine) return;
        // Keep this whole gesture off the push-to-talk listener, including
        // ACTION_DOWN. No microphone or camera is opened while waiting.
        selectionArea = new View(ui);
        selectionArea.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        selectionArea.setOnLongClickListener(v -> performLongClick());
        addView(selectionArea, new LayoutParams(FILL, ui.dp(48)));
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (selectionArea == null) return;
        int edge = glyph == null ? ui.dp(48) : content.getTop() + glyph.getBottom();
        selectionArea.layout(0, 0, getWidth(), Math.max(ui.dp(48), edge));
    }

    void update(String status, boolean talking, boolean listening, int peak) {
        if (!status.contentEquals(state.getText())) {
            state.setText(status);
            state.setVisibility(status.isEmpty() ? GONE : VISIBLE);
        }
        if (isActivated() != talking || isSelected() != listening) {
            setActivated(talking);
            setSelected(listening);
            surface.setStroke(ui.dp(talking ? 4 : listening ? 2 : 0), talking ? Color.WHITE : ink & 0x80ffffff);
            setScaleX(talking ? 0.96f : 1);
            setScaleY(talking ? 0.96f : 1);
        }
        meter.level(peak);
    }

    @Override public CharSequence getAccessibilityClassName() { return "android.widget.Button"; }
}
