package dev.intapocom;

import android.graphics.Color;

import java.util.ArrayList;
import java.util.List;

/** Shared app and tile geometry in dp. Touch targets stay put as the faces scale. */
final class Honeycomb {
    static final int CAPACITY = 7;
    private static final double RISE = Math.sqrt(3) / 2;

    record Cell(int left, int top, int touch, int diameter) {
        double x() { return left + touch / 2.0; }
        double y() { return top + touch / 2.0; }
    }

    private record Point(double x, double y) {}

    final List<Cell> cells = new ArrayList<>();
    final int height, firstScreenHeight;
    private final int side;

    Honeycomb(int side, List<? extends TalkTarget> targets) {
        this.side = side;
        int count = targets.size();
        double[] weights = new double[count];
        for (int i = 0; i < count; i++) {
            weights[i] = switch (targets.get(i).style().size()) {
                case SMALL -> .82;
                case STANDARD -> 1;
                case LARGE -> 1.16;
                case XL -> 1.36;
            };
        }
        // Six has one focal bubble and five neighbors. Seven starts a hexagonal
        // lattice that continues down the scroll view without a missing center.
        if (count == 6) weights[3] *= 1.16;
        if (count == 7) weights[3] *= 1.08;
        Point[] points = positions(count);
        double gap = Math.max(3, side * .019);
        double max = side * switch (count) {
            case 1 -> .46;
            case 2 -> .40;
            case 3, 4 -> .38;
            default -> .32;
        };
        // Fit the requested proportions to both the round perimeter and the
        // closest pair of neighbors. Reserve 48 dp even for a small face.
        double low = 0;
        for (int attempt = 0; attempt < 12; attempt++) {
            double mid = (low + max) / 2;
            double pitch = pitch(points, weights, mid, gap);
            boolean fits = true;
            for (int i = 0; i < count; i++) {
                // Later rows must fit across the display when scrolled to its equator.
                double distance = i < CAPACITY ? Math.hypot(points[i].x, points[i].y) : Math.abs(points[i].x);
                if (distance * pitch + touch(weights[i], mid) / 2.0 > side / 2.0 - 1.5) {
                    fits = false;
                    break;
                }
            }
            if (fits) low = mid;
            else max = mid;
        }
        double pitch = pitch(points, weights, low, gap);
        int maxTouch = 0;
        for (double weight : weights) maxTouch = Math.max(maxTouch, touch(weight, low));
        firstScreenHeight = count < 3 ? maxTouch : side;
        int bottom = firstScreenHeight;
        for (int i = 0; i < count; i++) {
            int hit = touch(weights[i], low);
            int size = Math.min(hit, Math.max(40, (int) Math.round(weights[i] * low)));
            int left = (int) Math.round((side - hit) / 2.0 + points[i].x * pitch);
            int top = (int) Math.round((firstScreenHeight - hit) / 2.0 + points[i].y * pitch);
            cells.add(new Cell(left, top, hit, size));
            bottom = Math.max(bottom, top + hit);
        }
        height = bottom;
    }

    private static int touch(double weight, double scale) {
        return Math.max(48, (int) Math.round(weight * scale));
    }

    private static double pitch(Point[] points, double[] weights, double scale, double gap) {
        double pitch = 0;
        for (int i = 0; i < points.length; i++) {
            // At most three items in a row. More distant rows cannot touch.
            for (int j = Math.max(0, i - 5); j < i; j++) {
                double d = Math.hypot(points[i].x - points[j].x, points[i].y - points[j].y);
                double extent = (touch(weights[i], scale) + touch(weights[j], scale)) / 2.0;
                pitch = Math.max(pitch, (extent + gap) / d);
            }
        }
        return pitch;
    }

    private static Point[] positions(int count) {
        if (count == 1) return new Point[]{new Point(0, 0)};
        if (count == 2) return new Point[]{new Point(-.5, 0), new Point(.5, 0)};
        if (count == 3) return new Point[]{new Point(-.5, -RISE / 3), new Point(.5, -RISE / 3),
                new Point(0, 2 * RISE / 3)};
        if (count == 4) return new Point[]{new Point(-.5, -.5), new Point(.5, -.5),
                new Point(-.5, .5), new Point(.5, .5)};
        if (count == 5) return new Point[]{new Point(-.5, -RISE * .7), new Point(.5, -RISE * .7),
                new Point(-1, RISE * .3), new Point(0, RISE * .3), new Point(1, RISE * .3)};
        if (count == 6) return new Point[]{polar(-126), polar(-54), polar(162),
                new Point(0, 0), polar(18), polar(90)};
        Point[] points = new Point[count];
        int i = 0;
        for (int row = 0; i < count; row++) {
            int width = row % 2 == 0 ? 2 : 3;
            int columns = Math.min(width, count - i);
            double y = (row - 1) * RISE;
            // A short final row can align directly below the previous row.
            if (columns == width - 1) y += 1 - RISE;
            for (int col = 0; col < columns; col++) {
                points[i++] = new Point(col - (columns - 1) / 2.0, y);
            }
        }
        return points;
    }

    private static Point polar(int degrees) {
        double angle = Math.toRadians(degrees);
        return new Point(Math.cos(angle), Math.sin(angle));
    }

    // The effect is strongest as the crown moves a row through the curved edge.
    float scale(Cell cell, double centerY) {
        double radius = Math.hypot(cell.x() - side / 2.0, cell.y() - centerY) / (side / 2.0);
        double edge = Math.max(0, Math.min(1, (radius - .4) / .7));
        return (float) (1 - .35 * edge * edge);
    }

    static int ink(int color) {
        return Color.luminance(color) > .21 ? 0xff0c1721 : UiActivity.WHITE;
    }

    static int labelWidth(int size, boolean group) {
        return Math.round(size * (group ? .68f : .8f));
    }

    static int iconSize(int size, TileStyle.Display display) {
        return display == TileStyle.Display.GLYPH ? size / 2 : size / 3;
    }
}
