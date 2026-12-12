package dev.intapocom;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

abstract class UiActivity extends Activity {
    Glyphs glyphs;
    static final int MINT = 0xff64e7c3, INK = 0xff092921, WHITE = 0xfff0f5fc;
    static final int CARD = 0xff19232f, MUTED = 0xffa4b4c6, CORAL = 0xffff968a;
    static final int FILL = -1, WRAP = -2;
    EditText field(LinearLayout parent, String title, String hint, int input) {
        TextView label = label(title, 14, MUTED, true);
        pad(label, 0, 12, 0, 0);
        parent.addView(label);
        EditText field = new EditText(this);
        field.setId(View.generateViewId());
        label.setLabelFor(field.getId());
        field.setSingleLine();
        field.setInputType(input);
        field.setHint(hint);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(255)});
        parent.addView(field, FILL, WRAP);
        return field;
    }

    LinearLayout column() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }

    LinearLayout row() {
        LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER_VERTICAL);
        return box;
    }

    TextView label(String text, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(color);
        view.setTextSize(size);
        if (bold) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return view;
    }

    Button button(String text, int fill, int color) {
        Button view = new Button(this);
        view.setAllCaps(false);
        view.setText(text);
        view.setTextSize(17);
        view.setTextColor(color);
        view.setBackground(ripple(fill));
        view.setStateListAnimator(null);
        pad(view, 18, 0, 18, 0);
        return view;
    }

    GradientDrawable shape(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    final class BroadcastMark {
        final TextView view;
        private final GradientDrawable circle = new GradientDrawable();
        private final int fill;
        private boolean checked;

        BroadcastMark(int iconSize, int fill, int ink) {
            this.fill = fill;
            circle.setShape(GradientDrawable.OVAL);
            circle.setStroke(dp(2), fill);
            view = glyphs.icon(UiActivity.this, "radio", iconSize, ink);
            view.setText("");
            view.setBackground(circle);
        }

        void setChecked(boolean value) {
            if (checked == value) return;
            checked = value;
            circle.setColor(checked ? fill : android.graphics.Color.TRANSPARENT);
            view.setText(checked ? glyphs.symbol("radio") : "");
        }
    }

    RippleDrawable ripple(int fill) {
        return new RippleDrawable(ColorStateList.valueOf(0x33ffffff), shape(fill, 16), null);
    }

    int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    void pad(View v, int l, int t, int r, int b) { v.setPadding(dp(l), dp(t), dp(r), dp(b)); }
    LinearLayout.LayoutParams stretch() { return new LinearLayout.LayoutParams(0, WRAP, 1); }
}
