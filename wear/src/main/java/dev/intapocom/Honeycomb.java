package dev.intapocom;

import android.graphics.Color;

import java.util.ArrayList;
import java.util.List;

/** Shared coordinates in dp. Staggered rows keep neighboring circle centers one pitch apart. */
final class Honeycomb {
    static final int CAPACITY = 7;
    record Cell(int left, int top) {}

    final List<Cell> cells = new ArrayList<>();
    final int diameter, height, firstScreenHeight;
    private final boolean hasLarge;

    Honeycomb(int side, List<? extends TalkTarget> targets) {
        this(side, targets.size(), targets.stream().anyMatch(t -> t.style().size() == TileStyle.Size.LARGE));
    }

    // Keep the full cell tappable. On dense screens a large bubble fills the cell
    // and its neighbors scale down instead of colliding or disappearing off the edge.
    int bubbleSize(TileStyle style) {
        return switch (style.size()) {
            case SMALL -> Math.max(40, diameter * (hasLarge ? 75 : 82) / 100);
            case STANDARD -> hasLarge ? diameter * 89 / 100 : diameter;
            case LARGE -> diameter;
        };
    }

    static int badgeSize(int size) { return Math.max(12, size * 27 / 100); }

    static int badgeInset(int size) { return Math.round(size * .075f); }


    Honeycomb(int side, int count) {
        this(side, count, false);
    }

    private Honeycomb(int side, int count, boolean hasLarge) {
        this.hasLarge = hasLarge;
        int percent = switch (count) {
            case 1 -> hasLarge ? 58 : 46;
            case 2 -> hasLarge ? 45 : 40;
            case 3 -> 35;
            case 4 -> 32;
            case 5 -> 29; // The widest row sits below the equator.
            default -> 30;
        };
        diameter = Math.min(hasLarge ? 116 : 96, Math.max(48, side * percent / 100));
        int pitch = diameter + Math.max(3, side / 48);
        double rise = pitch * Math.sqrt(3) / 2;
        // A diamond for four. Larger collections continue 2, 3, 2, 3 … below the fold.
        int wide = count <= 4 ? 2 : 3;
        for (int row = 0; cells.size() < count; row++) {
            boolean narrow = (row % 2 == 0) == (count >= 4);
            int columns = narrow ? wide - 1 : wide;
            int left = (side - diameter - (columns - 1) * pitch) / 2;
            if (count == 1) left = (side - diameter) / 2;
            for (int i = 0; i < columns && cells.size() < count; i++) {
                if (count == 6 && row == 1 && i == 1) continue; // Ring around an empty center.
                cells.add(new Cell(left + i * pitch, (int) Math.round(row * rise)));
            }
        }
        height = cells.isEmpty() ? 0 : cells.get(cells.size() - 1).top() + diameter;
        firstScreenHeight = count > CAPACITY ? cells.get(CAPACITY - 1).top() + diameter : height;
    }

    static int ink(int color) {
        return Color.luminance(color) > .21 ? 0xff0c1721 : UiActivity.WHITE;
    }

    static int iconSize(int size, TileStyle.Display display) {
        return display == TileStyle.Display.GLYPH ? size / 2 : size / 3;
    }
}
