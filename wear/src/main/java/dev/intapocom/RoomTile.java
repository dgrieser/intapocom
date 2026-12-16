package dev.intapocom;

import android.content.Context;
import android.graphics.Color;

import androidx.wear.protolayout.ActionBuilders;
import androidx.wear.protolayout.LayoutElementBuilders.*;
import androidx.wear.protolayout.ModifiersBuilders.*;
import androidx.wear.protolayout.ResourceBuilders.Resources;
import androidx.wear.protolayout.TimelineBuilders.Timeline;
import androidx.wear.tiles.RequestBuilders.ResourcesRequest;
import androidx.wear.tiles.RequestBuilders.TileRequest;
import androidx.wear.tiles.TileBuilders.Tile;
import androidx.wear.tiles.TileService;

import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static androidx.wear.protolayout.ColorBuilders.argb;
import static androidx.wear.protolayout.DimensionBuilders.dp;
import static androidx.wear.protolayout.DimensionBuilders.sp;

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

    static void assign(Context context, int slot, Camera camera) {
        context.getSharedPreferences("roomTiles", MODE_PRIVATE).edit()
                .putString("slot" + slot, camera.id).apply();
        getUpdater(context).requestUpdate(SLOTS.get(slot));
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
        return Futures.immediateFuture(new Resources.Builder().setVersion("1").build());
    }

    @Override protected ListenableFuture<Tile> onTileRequest(TileRequest request) {
        int slot = SLOTS.indexOf(getClass());
        float width = Math.min(164, request.getDeviceConfiguration().getScreenWidthDp() * .76f);
        return Futures.submit(() -> {
            List<Camera> cameras;
            try {
                cameras = new CameraStore(this).load();
            } catch (Exception unavailable) {
                cameras = Collections.emptyList();
            }
            Camera room = selected(this, slot, cameras);
            Column.Builder column = new Column.Builder();
            String label = room == null ? "Choose room" : room.name;
            int color = room == null ? 0xff80e4ca : room.style.color();
            column.addContent(button(label, color, width, room == null ? PICK : ROOM,
                    room == null ? String.valueOf(slot) : room.id));
            if (room != null) {
                column.addContent(new Spacer.Builder().setHeight(dp(6)).build());
                column.addContent(button("Change room", 0xff23303c, width * .88f, PICK, String.valueOf(slot)));
            }
            Box root = new Box.Builder().setWidth(androidx.wear.protolayout.DimensionBuilders.expand())
                    .setHeight(androidx.wear.protolayout.DimensionBuilders.expand())
                    .addContent(column.build()).build();
            return new Tile.Builder().setResourcesVersion("1")
                    .setTileTimeline(Timeline.fromLayoutElement(root)).build();
        }, worker);
    }

    private Box button(String title, int fill, float width, String key, String value) {
        var activity = new ActionBuilders.AndroidActivity.Builder()
                .setPackageName(getPackageName()).setClassName(MainActivity.class.getName())
                .addKeyToExtraMapping(key, ActionBuilders.stringExtra(value)).build();
        var action = new ActionBuilders.LaunchAction.Builder().setAndroidActivity(activity).build();
        var modifiers = new Modifiers.Builder()
                .setClickable(new Clickable.Builder().setId(key).setOnClick(action).build())
                .setSemantics(new Semantics.Builder().setContentDescription(title).build())
                .setBackground(new Background.Builder().setColor(argb(fill))
                        .setCorner(new Corner.Builder().setRadius(dp(24)).build()).build()).build();
        int ink = Color.luminance(fill) > .21 ? 0xff0c1721 : Color.WHITE;
        Text text = new Text.Builder().setText(title).setMaxLines(2)
                .setFontStyle(new FontStyle.Builder().setSize(sp(14)).setColor(argb(ink)).build()).build();
        return new Box.Builder().setWidth(dp(width)).setHeight(dp(48)).setModifiers(modifiers)
                .addContent(new Box.Builder().setWidth(dp(width - 20)).addContent(text).build()).build();
    }
}
