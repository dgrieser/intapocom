package dev.intapocom;

import android.app.AlertDialog;
import android.graphics.Color;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import static dev.intapocom.UiActivity.*;

final class Appearance {
    private final UiActivity ui;
    private final String name;
    private final TileStyle.Meter meter;
    private final boolean group;
    private final Consumer<TileStyle> apply;
    private TileStyle style;
    private final LinearLayout preview, choices, sizes, palette;
    private final Button glyph, custom;

    Appearance(UiActivity ui, String name, TileStyle current, TileStyle.Meter meter, boolean group, Consumer<TileStyle> apply) {
        this.ui = ui;
        this.group = group;
        this.name = name.isEmpty() ? (group ? "Group" : "Camera") : name;
        this.style = current;
        this.meter = meter;
        this.apply = apply;
        preview = ui.row();
        preview.setGravity(Gravity.CENTER);
        choices = ui.row();
        sizes = ui.row();
        palette = ui.column();
        glyph = ui.button("Choose glyph", CARD, MINT);
        glyph.setOnClickListener(v -> chooseGlyph());
        custom = ui.button("Custom color", CARD, MINT);
        custom.setOnClickListener(v -> pickColor());
    }

    private void section(LinearLayout form, String title) {
        TextView heading = ui.label(title, 14, MUTED, true);
        ui.pad(heading, 0, 14, 0, 6);
        form.addView(heading);
    }

    void show() {
        LinearLayout form = ui.column();
        ui.pad(form, 20, 10, 20, 4);
        form.addView(preview);
        section(form, "Show on tile");
        form.addView(choices);
        form.addView(new View(ui), 1, ui.dp(8));
        form.addView(glyph, FILL, ui.dp(48));
        section(form, "Tile size");
        form.addView(sizes);
        section(form, "Tile color");
        form.addView(palette);
        form.addView(custom, FILL, ui.dp(48));
        ScrollView scroll = new ScrollView(ui);
        scroll.addView(form);
        render();
        new AlertDialog.Builder(ui).setTitle("Tile style").setView(scroll)
                .setPositiveButton("Apply", (d, w) -> apply.accept(style)).setNegativeButton("Cancel", null).show();
    }

    private void render() {
        preview.removeAllViews();
        TileView tile = new TileView(ui, name, style, meter, false, group);
        tile.meter.preview();
        tile.setContentDescription(name);
        preview.addView(tile, ui.dp(170), WRAP);
        choices.removeAllViews();
        for (TileStyle.Display type : TileStyle.Display.values()) {
            boolean on = type == style.display();
            Button option = ui.button(switch (type) {
                case BOTH -> "Both";
                case GLYPH -> "Glyph";
                case TITLE -> "Title";
            }, on ? 0xff244745 : CARD, on ? MINT : MUTED);
            option.setSelected(on);
            ui.pad(option, 0, 0, 0, 0);
            option.setTextSize(15);
            option.setOnClickListener(v -> {
                style = new TileStyle(style.color(), style.glyph(), type, style.size());
                render();
            });
            choices.addView(option, new LinearLayout.LayoutParams(0, ui.dp(48), 1));
        }
        sizes.removeAllViews();
        for (TileStyle.Size size : TileStyle.Size.values()) {
            boolean on = size == style.size();
            String label = size == TileStyle.Size.XL ? "XL" : size.label().substring(0, 1);
            Button option = ui.button(label, on ? 0xff244745 : CARD, on ? MINT : MUTED);
            option.setContentDescription(size.label());
            option.setSelected(on);
            ui.pad(option, 0, 0, 0, 0);
            option.setTextSize(15);
            option.setOnClickListener(v -> {
                style = new TileStyle(style.color(), style.glyph(), style.display(), size);
                render();
            });
            sizes.addView(option, new LinearLayout.LayoutParams(0, ui.dp(48), 1));
        }
        glyph.setText(ui.getString(R.string.glyph_name, style.glyph().replace('-', ' ')));
        glyph.setContentDescription("Choose glyph");
        glyph.setEnabled(style.display() != TileStyle.Display.TITLE);
        glyph.setAlpha(glyph.isEnabled() ? 1f : .45f);
        palette.removeAllViews();
        String[] colors = {"Mint", "Sky", "Apricot", "Lilac", "Rose", "Lime",
                "Turquoise", "Blue", "Coral", "Purple", "Berry", "Slate"};
        int across = ui.getResources().getConfiguration().screenWidthDp < 360 ? 4 : 6;
        for (int i = 0; i < TileStyle.COLORS.length; i += across) {
            LinearLayout row = ui.row();
            for (int j = i; j < i + across; j++) {
                int color = TileStyle.COLORS[j];
                boolean selected = color == style.color();
                TextView swatch = ui.glyphs.icon(ui, "check", 19, TileView.foreground(color));
                swatch.setSelected(selected);
                swatch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
                swatch.setContentDescription(colors[j]);
                if (!selected) swatch.setText("");
                swatch.setBackground(new android.graphics.drawable.InsetDrawable(ui.shape(color, 24), ui.dp(5)));
                swatch.setOnClickListener(v -> color(color));
                row.addView(swatch, new LinearLayout.LayoutParams(0, ui.dp(48), 1));
            }
            palette.addView(row);
        }
    }

    private void color(int value) {
        style = new TileStyle(value, style.glyph(), style.display(), style.size());
        render();
    }

    private void pickColor() {
        LinearLayout form = ui.column();
        ui.pad(form, 22, 12, 22, 4);
        TextView sample = ui.label("", 18, WHITE, true);
        sample.setGravity(Gravity.CENTER);
        form.addView(sample, FILL, ui.dp(66));
        String[] labels = {"Red", "Green", "Blue"};
        int[] rgb = {Color.red(style.color()), Color.green(style.color()), Color.blue(style.color())};
        Runnable update = () -> {
            int value = Color.rgb(rgb[0], rgb[1], rgb[2]);
            sample.setText(String.format(Locale.ROOT, "#%06X", value & 0xffffff));
            sample.setBackground(ui.shape(value, 16));
            sample.setTextColor(TileView.foreground(value));
        };
        for (int i = 0; i < rgb.length; i++) {
            int index = i;
            section(form, labels[i]);
            SeekBar slider = new SeekBar(ui);
            slider.setContentDescription(labels[i]);
            slider.setMax(255);
            slider.setProgress(rgb[i]);
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                    rgb[index] = value;
                    update.run();
                }
                public void onStartTrackingTouch(SeekBar bar) {}
                public void onStopTrackingTouch(SeekBar bar) {}
            });
            form.addView(slider, FILL, ui.dp(48));
        }
        update.run();
        ScrollView scroll = new ScrollView(ui);
        scroll.addView(form);
        new AlertDialog.Builder(ui).setTitle("Custom color").setView(scroll)
                .setPositiveButton("Use color", (d, w) -> color(Color.rgb(rgb[0], rgb[1], rgb[2])))
                .setNegativeButton("Cancel", null).show();
    }

    private void chooseGlyph() {
        LinearLayout form = ui.column();
        ui.pad(form, 16, 0, 16, 0);
        EditText search = ui.field(form, "Search glyphs", "Try bed, tree or door", InputType.TYPE_CLASS_TEXT);
        GridView grid = new GridView(ui);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(ui.dp(52));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        GlyphAdapter adapter = new GlyphAdapter();
        grid.setAdapter(adapter);
        form.addView(grid, new LinearLayout.LayoutParams(FILL, 0, 1));
        TextView empty = ui.label("No matching glyphs", 16, MUTED, false);
        ui.pad(empty, 0, 14, 0, 14);
        form.addView(empty);
        grid.setEmptyView(empty);
        AlertDialog dialog = new AlertDialog.Builder(ui).setTitle("Choose glyph").setView(form)
                .setNegativeButton("Cancel", null).create();
        grid.setOnItemClickListener((parent, view, pos, id) -> {
            style = new TileStyle(style.color(), adapter.getItem(pos), style.display(), style.size());
            render();
            dialog.dismiss();
        });
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) {
                adapter.items = ui.glyphs.search(s.toString().trim().toLowerCase(Locale.ROOT).replace(' ', '-'));
                adapter.notifyDataSetChanged();
                grid.setSelection(0);
            }
        });
        dialog.show();
        dialog.getWindow().setLayout(FILL, Math.round(ui.getResources().getDisplayMetrics().heightPixels * .83f));
        dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    private final class GlyphAdapter extends BaseAdapter {
        List<String> items = ui.glyphs.search("");
        public int getCount() { return items.size(); }
        public String getItem(int i) { return items.get(i); }
        public long getItemId(int i) { return i; }

        public View getView(int i, View convert, ViewGroup parent) {
            TextView icon = convert instanceof TextView text ? text : ui.glyphs.icon(ui, "mic", 27, WHITE);
            String key = getItem(i);
            icon.setText(ui.glyphs.symbol(key));
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            icon.setContentDescription(key.replace('-', ' '));
            icon.setBackground(ui.ripple(key.equals(style.glyph()) ? 0xff244745 : 0x00000000));
            icon.setHeight(ui.dp(56));
            return icon;
        }
    }
}
