package dev.intapocom;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;

import androidx.wear.protolayout.ActionBuilders;
import androidx.wear.protolayout.ModifiersBuilders.*;
import androidx.wear.protolayout.ResourceBuilders.AndroidImageResourceByResId;
import androidx.wear.protolayout.ResourceBuilders.ImageResource;
import androidx.wear.protolayout.ResourceBuilders.InlineImageResource;
import androidx.wear.protolayout.ResourceBuilders.Resources;
import androidx.wear.protolayout.TimelineBuilders.Timeline;
import androidx.wear.tiles.RequestBuilders.ResourcesRequest;
import androidx.wear.tiles.RequestBuilders.TileRequest;
import androidx.wear.tiles.TileBuilders.Tile;
import androidx.wear.tiles.TileService;

import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static androidx.wear.protolayout.ColorBuilders.argb;
import static androidx.wear.protolayout.DimensionBuilders.dp;
import static androidx.wear.protolayout.DimensionBuilders.expand;
import static androidx.wear.protolayout.DimensionBuilders.sp;
import static androidx.wear.protolayout.LayoutElementBuilders.*;

public abstract class RoomTile extends TileService {
    static final String PICK = "dev.intapocom.PICK";
    static final String ROOM = "dev.intapocom.ROOM";
    public static final class One extends RoomTile {}
    public static final class Two extends RoomTile {}
    public static final class Three extends RoomTile {}
    public static final class Four extends RoomTile {}
    static final List<Class<? extends RoomTile>> SLOTS =
            List.of(One.class, Two.class, Three.class, Four.class);
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    static void update(Context context) {
        for (var service : SLOTS) getUpdater(context).requestUpdate(service);
    }

    static void assign(Context context, int slot, List<Camera> cameras) {
        var edit = context.getSharedPreferences("roomTiles", MODE_PRIVATE).edit().remove("slot" + slot);
        Set<String> ids = new HashSet<>();
        for (Camera c : cameras) ids.add(c.id);
        edit.putStringSet("rooms" + slot, ids.isEmpty() ? null : ids).apply();
        getUpdater(context).requestUpdate(SLOTS.get(slot));
    }

    static List<Camera> rooms(Context context, int slot, List<Camera> cameras) {
        var prefs = context.getSharedPreferences("roomTiles", MODE_PRIVATE);
        Set<String> ids = prefs.getStringSet("rooms" + slot, null);
        List<Camera> result = new ArrayList<>();
        if (ids != null) {
            for (Camera c : cameras) {
                if (ids.contains(c.id)) result.add(c);
                if (result.size() == Honeycomb.CAPACITY) break;
            }
            return result;
        }
        // Keep the room pinned by older versions first, then fill the remaining bubbles.
        Camera pinned = selected(context, slot, cameras);
        if (pinned != null) result.add(pinned);
        else if (prefs.contains("slot" + slot)) return result; // A removed pin needs a new choice.
        int start = slot * Honeycomb.CAPACITY;
        if (start >= cameras.size()) start = 0;
        for (int i = start; i < cameras.size() && result.size() < Honeycomb.CAPACITY; i++) {
            if (cameras.get(i) != pinned) result.add(cameras.get(i));
        }
        return result;
    }

    static Camera selected(Context context, int slot, List<Camera> cameras) {
        String id = context.getSharedPreferences("roomTiles", MODE_PRIVATE)
                .getString("slot" + slot, null);
        for (Camera c : cameras) if (c.id.equals(id)) return c;
        return null;
    }

    @Override public void onDestroy() {
        worker.shutdown();
        super.onDestroy();
    }

    @Override protected ListenableFuture<Resources> onTileResourcesRequest(ResourcesRequest request) {
        return Futures.submit(() -> resources(request.getVersion()), worker);
    }

    @Override protected ListenableFuture<Tile> onTileRequest(TileRequest request) {
        int slot = SLOTS.indexOf(getClass());
        var device = request.getDeviceConfiguration();
        int side = Math.min(device.getScreenWidthDp(), device.getScreenHeightDp());
        return Futures.submit(() -> {
            List<Camera> cameras;
            try {
                cameras = new CameraStore(this).load();
            } catch (Exception unavailable) {
                cameras = Collections.emptyList();
            }
            return layout(rooms(this, slot, cameras), slot, side > 0 ? side : 192);
        }, worker);
    }

    Tile layout(List<Camera> rooms, int slot, int side) {
        Honeycomb grid = new Honeycomb(side, rooms.size());
        Set<String> icons = new LinkedHashSet<>();
        Box.Builder root = new Box.Builder().setWidth(expand()).setHeight(expand());
        if (rooms.isEmpty()) {
            String title = "Choose rooms";
            root.addContent(new Box.Builder().setWidth(dp(side * .75f)).setHeight(dp(48))
                    .setModifiers(link(title, PICK, String.valueOf(slot), 0xff80e4ca, 24))
                    .addContent(text(title, 14, UiActivity.INK, 1)).build());
        } else {
            Box.Builder cluster = new Box.Builder().setWidth(dp(side)).setHeight(dp(grid.height))
                    .setHorizontalAlignment(HORIZONTAL_ALIGN_START).setVerticalAlignment(VERTICAL_ALIGN_TOP);
            for (int i = 0; i < rooms.size(); i++) {
                Honeycomb.Cell cell = grid.cells.get(i);
                // Only the inner circle handles taps. The outer box positions it in the staggered row.
                cluster.addContent(new Box.Builder().setWidth(dp(cell.left() + grid.diameter))
                        .setHeight(dp(cell.top() + grid.diameter))
                        .setHorizontalAlignment(HORIZONTAL_ALIGN_END).setVerticalAlignment(VERTICAL_ALIGN_BOTTOM)
                        .addContent(bubble(rooms.get(i), grid.diameter, icons)).build());
            }
            root.addContent(cluster.build());
        }
        return new Tile.Builder().setResourcesVersion("icons:" + String.join(",", icons))
                .setTileTimeline(Timeline.fromLayoutElement(root.build())).build();
    }

    private Box bubble(Camera room, int size, Set<String> icons) {
        int fill = room.style.color(), ink = Honeycomb.ink(fill);
        TileStyle.Display display = room.style.display();
        Column.Builder content = new Column.Builder().setWidth(dp(size * .82f))
                .setHorizontalAlignment(HORIZONTAL_ALIGN_CENTER);
        if (display != TileStyle.Display.TITLE) {
            String id = (ink == UiActivity.WHITE ? "light-" : "dark-") + room.style.glyph();
            icons.add(id);
            int icon = Honeycomb.iconSize(size, display);
            content.addContent(new Image.Builder().setResourceId(id)
                    .setWidth(dp(icon)).setHeight(dp(icon)).build());
        }
        if (display != TileStyle.Display.GLYPH) {
            boolean titleOnly = display == TileStyle.Display.TITLE;
            int font = Math.min(titleOnly ? 14 : 12, size / 5);
            if (!titleOnly) {
                Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
                label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                label.setTextSize(font);
                while (font > 9 && label.measureText(room.name) > size * .80f) label.setTextSize(--font);
            }
            content.addContent(text(room.name, font, ink, titleOnly ? 2 : 1));
        }
        return new Box.Builder().setWidth(dp(size)).setHeight(dp(size))
                .setModifiers(link("Talk to " + room.name, ROOM, room.id, 0, size / 2f))
                .addContent(new Image.Builder().setResourceId("disk").setWidth(dp(size)).setHeight(dp(size))
                        .setColorFilter(new ColorFilter.Builder().setTint(argb(fill)).build()).build())
                .addContent(content.build()).build();
    }

    private static Text text(String title, int size, int ink, int lines) {
        return new Text.Builder().setText(title).setMaxLines(lines).setOverflow(TEXT_OVERFLOW_ELLIPSIZE_END)
                .setFontStyle(new FontStyle.Builder().setSize(sp(size))
                        .setColor(argb(ink)).build()).build();
    }

    private Modifiers link(String title, String key, String value, int fill, float radius) {
        var activity = new ActionBuilders.AndroidActivity.Builder()
                .setPackageName(getPackageName()).setClassName(MainActivity.class.getName())
                .addKeyToExtraMapping(key, ActionBuilders.stringExtra(value)).build();
        var action = new ActionBuilders.LaunchAction.Builder().setAndroidActivity(activity).build();
        return new Modifiers.Builder()
                .setClickable(new Clickable.Builder().setId(key + "/" + value).setOnClick(action).build())
                .setSemantics(new Semantics.Builder().setContentDescription(title).build())
                .setBackground(new Background.Builder().setColor(argb(fill))
                        .setCorner(new Corner.Builder().setRadius(dp(radius)).build()).build()).build();
    }

    // Wear OS renders tiles outside the app and cannot load our Lucide font. The version
    // names only the glyphs required, so a later resource request needs no camera credentials.
    Resources resources(String version) {
        Resources.Builder result = new Resources.Builder().setVersion(version)
                .addIdToImageMapping("disk", new ImageResource.Builder().setAndroidResourceByResId(
                        new AndroidImageResourceByResId.Builder().setResourceId(R.drawable.tile_disk).build()).build());
        if (!version.startsWith("icons:") || version.equals("icons:")) return result.build();
        Glyphs glyphs = new Glyphs(this);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(glyphs.font);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(88);
        for (String id : version.substring(6).split(",")) {
            int split = id.indexOf('-');
            if (split < 0) continue;
            paint.setColor(id.startsWith("light-") ? UiActivity.WHITE : 0xff0c1721);
            Bitmap bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
            new Canvas(bitmap).drawText(glyphs.symbol(id.substring(split + 1)), 48,
                    48 - (paint.ascent() + paint.descent()) / 2, paint);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes);
            result.addIdToImageMapping(id, new ImageResource.Builder().setInlineResource(
                    new InlineImageResource.Builder().setWidthPx(96).setHeightPx(96)
                            .setData(bytes.toByteArray()).build()).build());
        }
        return result.build();
    }
}
