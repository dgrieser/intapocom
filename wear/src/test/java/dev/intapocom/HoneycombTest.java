package dev.intapocom;

import android.app.Application;

import androidx.wear.protolayout.ActionBuilders.AndroidStringExtra;
import androidx.wear.protolayout.ActionBuilders.LaunchAction;
import androidx.wear.protolayout.LayoutElementBuilders.Box;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 35)
public class HoneycombTest {
    @Test public void roundScreensFitSevenWithoutOverlapAndScrollForMore() {
        checkFit(rooms());
        var mixed = rooms();
        var sizes = TileStyle.Size.values();
        for (int i = 0; i < mixed.size(); i++) {
            mixed.set(i, sized(i, sizes[i % sizes.length]));
        }
        checkFit(mixed);
        var lowerRow = rooms();
        lowerRow.set(9, sized(9, TileStyle.Size.XL));
        checkFit(lowerRow);
    }

    private void checkFit(List<Camera> cameras) {
        for (int side = 160; side <= 227; side++) {
            for (int count = 1; count <= cameras.size(); count++) {
                Honeycomb grid = new Honeycomb(side, cameras.subList(0, count));
                assertEquals(count, grid.cells.size());
                for (int i = 0; i < count; i++) {
                    var cell = grid.cells.get(i);
                    assertTrue(cell.touch() >= 48);
                    assertTrue(cell.left() >= 0 && cell.left() + cell.touch() <= side);
                    assertTrue(cell.top() >= 0 && cell.top() + cell.touch() <= grid.height);
                    double radius = cell.touch() / 2.0;
                    if (i < 7) {
                        double x = cell.left() + radius - side / 2.0;
                        double y = cell.top() + radius - grid.firstScreenHeight / 2.0;
                        assertTrue("side " + side + ", count " + count + ", camera " + i,
                                Math.hypot(x, y) + radius <= side / 2.0);
                    }
                    for (int j = 0; j < i; j++) {
                        var other = grid.cells.get(j);
                        assertTrue(Math.hypot(cell.x() - other.x(), cell.y() - other.y()) >= radius + other.touch() / 2.0);
                    }
                }
            }
        }
    }

    @Test public void staggeredRowsFillTheCenterAndShrinkAtTheEdge() {
        var five = new Honeycomb(200, rooms().subList(0, 5)).cells;
        assertTrue(five.get(2).left() < five.get(0).left());
        assertTrue(five.get(2).top() > five.get(0).top());
        assertEquals(five.get(2).top(), five.get(4).top());
        for (int count : new int[]{6, 7}) {
            var cameras = rooms().subList(0, count);
            cameras.set(3, sized(3, TileStyle.Size.LARGE));
            int large = new Honeycomb(200, cameras).cells.get(3).diameter();
            cameras.set(3, sized(3, TileStyle.Size.XL));
            Honeycomb grid = new Honeycomb(200, cameras);
            var center = grid.cells.get(3);
            assertEquals(100, center.x(), .5);
            assertEquals(100, center.y(), .5);
            assertTrue(center.diameter() > large);
            assertEquals(1, grid.scale(center, 100), .001);
            assertTrue(grid.scale(center, 200) < .8);
        }
    }

    private Camera sized(int i, TileStyle.Size size) {
        return new Camera("id" + i, "Room " + i, "room" + i + ".local", "demo",
                new TileStyle(TileStyle.COLORS[0], "mic", TileStyle.Display.BOTH, size));
    }

    private List<Camera> rooms() {
        List<Camera> cameras = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            cameras.add(sized(i, TileStyle.Size.STANDARD));
        }
        return cameras;
    }

    @Test public void automaticAndCustomTileSelectionsAreIndependent() {
        var app = RuntimeEnvironment.getApplication();
        var cameras = rooms().subList(0, 9);
        assertEquals(cameras.subList(0, 7), RoomTile.rooms(app, 0, cameras));
        assertEquals(cameras.subList(7, 9), RoomTile.rooms(app, 1, cameras));
        RoomTile.assign(app, 0, List.of(cameras.get(2), cameras.get(8)));
        assertEquals(List.of(cameras.get(2), cameras.get(8)), RoomTile.rooms(app, 0, cameras));
        assertEquals(List.of(cameras.get(8)), RoomTile.rooms(app, 0, cameras.subList(4, 9)));
        assertEquals(cameras.subList(7, 9), RoomTile.rooms(app, 1, cameras));
        RoomTile.assign(app, 0, List.of());
        assertEquals(cameras.subList(0, 7), RoomTile.rooms(app, 0, cameras));
    }

    @Test public void groupTileCarriesOnlyItsStableIdAndShowsMarkerEvenWithoutGlyph() {
        var service = Robolectric.setupService(RoomTile.One.class);
        try {
            var cameras = rooms();
            var group = CameraGroup.from("Home", cameras).edited("Home", cameras,
                    new TileStyle(TileStyle.COLORS[0], "house", TileStyle.Display.TITLE, TileStyle.Size.LARGE));
            var items = List.<TalkTarget>of(group, cameras.get(0), cameras.get(1));
            var grid = new Honeycomb(192, items);
            assertTrue(grid.cells.get(0).diameter() > grid.cells.get(1).diameter());
            var tile = service.layout(items, 0, 192);
            var root = (Box) tile.getTileTimeline().getTimelineEntries().get(0).getLayout().getRoot();
            var cluster = (Box) root.getContents().get(0);
            var cell = (Box) cluster.getContents().get(0);
            var groupBubble = (Box) cell.getContents().get(0);
            var action = (LaunchAction) groupBubble.getModifiers().getClickable().getOnClick();
            var extras = action.getAndroidActivity().getKeyToExtraMapping();
            assertEquals(1, extras.size());
            assertEquals(group.id(), ((AndroidStringExtra) extras.get(RoomTile.ROOM)).getValue());
            var icons = service.resources(tile.getResourcesVersion()).getIdToImageMapping();
            var face = (Box) groupBubble.getContents().get(0);
            var ring = (androidx.wear.protolayout.LayoutElementBuilders.Image) face.getContents().get(1);
            assertEquals("ring", ring.getResourceId().getValue());
            assertEquals(R.drawable.group_ring, icons.get("ring").getAndroidResourceByResId().getResourceId());
            assertFalse(icons.containsKey("dark-house"));
        } finally {
            service.onDestroy();
        }
    }

    @Test public void eachTileBubbleLaunchesItsOwnCameraById() {
        var service = Robolectric.setupService(RoomTile.One.class);
        try {
            var cameras = rooms().subList(0, 7);
            var tile = service.layout(cameras, 0, 200);
            var root = (Box) tile.getTileTimeline().getTimelineEntries().get(0).getLayout().getRoot();
            var cluster = (Box) root.getContents().get(0);
            assertEquals(7, cluster.getContents().size());
            for (int i = 0; i < 7; i++) {
                Box position = (Box) cluster.getContents().get(i);
                Box bubble = (Box) position.getContents().get(0);
                var action = (LaunchAction) bubble.getModifiers().getClickable().getOnClick();
                var extras = action.getAndroidActivity().getKeyToExtraMapping();
                assertEquals(cameras.get(i).id, ((AndroidStringExtra) extras.get(RoomTile.ROOM)).getValue());
                assertEquals(1, extras.size());
            }
            var icons = service.resources(tile.getResourcesVersion()).getIdToImageMapping();
            assertTrue(icons.containsKey("disk"));
            assertFalse(icons.containsKey("ring"));
            var mic = icons.get("dark-mic").getInlineResource();
            assertTrue(mic.getWidthPx() > 0 && mic.getHeightPx() > 0);
        } finally {
            service.onDestroy();
        }
    }
}
