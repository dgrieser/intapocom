package dev.intapocom;

import org.json.JSONException;
import org.json.JSONObject;

record TileStyle(int color, String glyph, Display display, Size size) {
    enum Size {
        SMALL, STANDARD, LARGE, XL;

        String label() {
            return switch (this) {
                case SMALL -> "Small";
                case STANDARD -> "Medium";
                case LARGE -> "Large";
                case XL -> "XL";
            };
        }
    }

    TileStyle(int color, String glyph, Display display) {
        this(color, glyph, display, Size.STANDARD);
    }

    static TileStyle group() {
        return new TileStyle(COLORS[3], "users", Display.BOTH);
    }

    JSONObject encode(JSONObject target) throws JSONException {
        return target.put("color", color).put("glyph", glyph)
                .put("display", display.name()).put("size", size.name());
    }

    static TileStyle decode(JSONObject item) throws JSONException {
        if (!(item.get("glyph") instanceof String glyph) || glyph.length() > 255
                || !glyph.matches("[a-z0-9-]+")) throw new JSONException("Invalid glyph");
        return new TileStyle(item.getInt("color") | 0xff000000, glyph,
                Display.valueOf(item.getString("display")), Size.valueOf(item.optString("size", "STANDARD")));
    }

    enum Display { BOTH, GLYPH, TITLE }
    enum Meter {
        DOTS, BARS, LINE, WAVE, SEGMENTS, SPLIT, HIDDEN;

        static Meter fromStored(String name) {
            // Version 1.3.1 saved the bottom-aligned bars as RISING.
            return "RISING".equals(name) ? BARS : valueOf(name);
        }
    }

    static final int[] COLORS = {
            0xff80e4ca, 0xffa9cbff, 0xffffce89, 0xffcbb4ff, 0xffffaeb2, 0xffb5e991,
            0xff4bb5cc, 0xff4578bf, 0xffed9164, 0xff8857b6, 0xffbd4969, 0xff394a5d
    };

    static TileStyle initial(int index) {
        return new TileStyle(COLORS[index % COLORS.length], "mic", Display.BOTH);
    }
}
