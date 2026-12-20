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
        for (int side = 160; side <= 227; side++) {
            for (int count = 1; count <= 12; count++) {
                Honeycomb grid = new Honeycomb(side, count);
                assertEquals(count, grid.cells.size());
                assertTrue(grid.diameter >= 48);
                double radius = grid.diameter / 2.0;
                for (int i = 0; i < count; i++) {
                    var cell = grid.cells.get(i);
                    if (i < 7) {
                        double x = cell.left() + radius - side / 2.0;
                        double y = cell.top() + radius - grid.firstScreenHeight / 2.0;
                        assertTrue("side " + side + ", count " + count + ", camera " + i,
                                Math.hypot(x, y) + radius <= side / 2.0);
                    }
                    for (int j = 0; j < i; j++) {
                        var other = grid.cells.get(j);
                        assertTrue(Math.hypot(cell.left() - other.left(), cell.top() - other.top()) >= grid.diameter);
                    }
                }
            }
        }
        var five = new Honeycomb(200, 5).cells;
        assertTrue(five.get(2).left() < five.get(0).left());
        assertTrue(five.get(2).top() > five.get(0).top());
        assertEquals(five.get(2).top(), five.get(4).top());
    }

    private List<Camera> rooms() {
        List<Camera> cameras = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            cameras.add(new Camera("id" + i, "Room " + i, "room" + i + ".local", "demo"));
        }
        return cameras;
    }

    @Test public void automaticAndCustomTileSelectionsAreIndependent() {
        var app = RuntimeEnvironment.getApplication();
        var cameras = rooms();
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
            assertTrue(grid.bubbleSize(group.style()) > grid.bubbleSize(cameras.get(0).style));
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
            assertTrue(icons.containsKey("light-layers"));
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
            var mic = icons.get("dark-mic").getInlineResource();
            assertTrue(mic.getWidthPx() > 0 && mic.getHeightPx() > 0);
        } finally {
            service.onDestroy();
        }
    }
}
