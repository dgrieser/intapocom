package dev.intapocom;

import android.graphics.Color;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;

import static dev.intapocom.UiActivity.*;

/** One choice per screen so the watch needs no nested scrolling dialogs. */
final class WatchAppearance {
    private final UiActivity ui;
    private final LinearLayout body;
    private final Function<TileStyle, View> preview;
    private final Consumer<TileStyle> apply;
    private final Runnable cancel;
    private TileStyle style;

    WatchAppearance(UiActivity ui, LinearLayout body, TileStyle current, Function<TileStyle, View> preview,
                    Consumer<TileStyle> apply, Runnable cancel) {
        this.ui = ui;
        this.body = body;
        this.style = current;
        this.preview = preview;
        this.apply = apply;
        this.cancel = cancel;
        render();
    }

    private void page(String title) {
        body.removeAllViews();
        ((ScrollView) body.getParent()).scrollTo(0, 0);
        TextView heading = ui.label(title, 15, WHITE, true);
        heading.setGravity(Gravity.CENTER);
        ui.pad(heading, 0, 0, 0, 6);
        body.addView(heading, FILL, WRAP);
    }

    private Button option(String text, Runnable click) {
        Button item = ui.button(text, CARD, WHITE);
        item.setTextSize(14);
        ui.pad(item, 6, 0, 6, 0);
        item.setOnClickListener(v -> click.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(FILL, ui.dp(48));
        lp.topMargin = ui.dp(5);
        body.addView(item, lp);
        return item;
    }

    private void render() {
        page("Tile style");
        body.addView(preview.apply(style));
        Button color = option("Color", this::colors);
        color.setTextColor(Honeycomb.ink(style.color()));
        color.setBackground(ui.ripple(style.color()));
        option("Choose glyph", this::glyphs);
        option("Show · " + display(style.display()), this::displays);
        option("Size · " + style.size().label(), this::sizes);
        Button save = option("Apply", () -> apply.accept(style));
        save.setBackground(ui.ripple(MINT));
        save.setTextColor(INK);
        option("Cancel", cancel);
    }

    private String display(TileStyle.Display type) {
        return switch (type) {
            case BOTH -> "Both";
            case GLYPH -> "Glyph";
            case TITLE -> "Title";
        };
    }

    private void displays() {
        page("Show on tile");
        for (TileStyle.Display type : TileStyle.Display.values()) {
            option(display(type), () -> {
                style = new TileStyle(style.color(), style.glyph(), type, style.size());
                render();
            }).setSelected(style.display() == type);
        }
        option("Back", this::render);
    }

    private void sizes() {
        page("Tile size");
        for (TileStyle.Size size : TileStyle.Size.values()) {
            option(size.label(), () -> {
                style = new TileStyle(style.color(), style.glyph(), style.display(), size);
                render();
            }).setSelected(style.size() == size);
        }
        option("Back", this::render);
    }

    private void color(int color) {
        style = new TileStyle(color, style.glyph(), style.display(), style.size());
        render();
    }

    private void colors() {
        page("Tile color");
        for (int i = 0; i < TileStyle.COLORS.length; i += 3) {
            LinearLayout row = ui.row();
            body.addView(row, FILL, ui.dp(48));
            for (int j = i; j < i + 3; j++) {
                int value = TileStyle.COLORS[j];
                TextView swatch = ui.glyphs.icon(ui, "check", 19, Honeycomb.ink(value));
                swatch.setSelected(value == style.color());
                if (!swatch.isSelected()) swatch.setText("");
                swatch.setContentDescription(String.format(Locale.ROOT, "#%06X", value & 0xffffff));
                swatch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
                swatch.setFocusable(true);
                swatch.setBackground(new android.graphics.drawable.InsetDrawable(ui.shape(value, 24), ui.dp(4)));
                swatch.setOnClickListener(v -> color(value));
                row.addView(swatch, new LinearLayout.LayoutParams(0, FILL, 1));
            }
        }
        EditText code = ui.field(body, "Custom color", "#80E4CA", InputType.TYPE_CLASS_TEXT);
        option("Use color", () -> {
            String hex = code.getText().toString().trim();
            if (!hex.matches("#?[0-9a-fA-F]{6}")) {
                code.setError("Use #RRGGBB");
                return;
            }
            color(Color.parseColor(hex.startsWith("#") ? hex : "#" + hex));
        });
        option("Back", this::render);
    }

    private void glyphs() {
        page("Choose glyph");
        EditText search = ui.field(body, "Search glyphs", "bed, tree…", InputType.TYPE_CLASS_TEXT);
        LinearLayout results = ui.column();
        option("Search", () -> {
            results.removeAllViews();
            String query = search.getText().toString().trim().toLowerCase(Locale.ROOT).replace(' ', '-');
            matches(results, ui.glyphs.search(query), 0);
        });
        option("Back", this::render);
        body.addView(results, FILL, WRAP);
        matches(results, ui.glyphs.search(""), 0);
    }

    private void matches(LinearLayout results, List<String> items, int start) {
        if (items.isEmpty()) results.addView(ui.label("No matches", 14, MUTED, false));
        int end = Math.min(items.size(), start + 24);
        for (int i = start; i < end; i += 3) {
            LinearLayout row = ui.row();
            results.addView(row, FILL, ui.dp(48));
            for (int j = i; j < Math.min(end, i + 3); j++) {
                String key = items.get(j);
                TextView glyph = ui.glyphs.icon(ui, key, 24, key.equals(style.glyph()) ? MINT : WHITE);
                glyph.setContentDescription(key.replace('-', ' '));
                glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
                glyph.setFocusable(true);
                glyph.setOnClickListener(v -> {
                    style = new TileStyle(style.color(), key, style.display(), style.size());
                    render();
                });
                row.addView(glyph, new LinearLayout.LayoutParams(0, FILL, 1));
            }
        }
        if (end < items.size()) {
            Button more = ui.button("More", CARD, MINT);
            more.setOnClickListener(v -> {
                results.removeView(more);
                matches(results, items, end);
            });
            results.addView(more, FILL, ui.dp(48));
        }
    }
}
