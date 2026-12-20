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

    Honeycomb(int side, int count) {
        int percent = switch (count) {
            case 1 -> 46;
            case 2 -> 40;
            case 3 -> 35;
            case 4 -> 32;
            case 5 -> 29; // The widest row sits below the equator.
            default -> 30;
        };
        diameter = Math.min(96, Math.max(48, side * percent / 100));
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
