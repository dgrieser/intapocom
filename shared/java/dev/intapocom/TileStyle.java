package dev.intapocom;

record TileStyle(int color, String glyph, Display display) {
    enum Display { BOTH, GLYPH, TITLE }
    enum Meter { BARS, RISING, DOTS, LINE, WAVE, SEGMENTS, SPLIT, HIDDEN }

    static final int[] COLORS = {
            0xff80e4ca, 0xffa9cbff, 0xffffce89, 0xffcbb4ff, 0xffffaeb2, 0xffb5e991,
            0xff4bb5cc, 0xff4578bf, 0xffed9164, 0xff8857b6, 0xffbd4969, 0xff394a5d
    };

    static TileStyle initial(int index) {
        return new TileStyle(COLORS[index % COLORS.length], "mic", Display.BOTH);
    }
}
