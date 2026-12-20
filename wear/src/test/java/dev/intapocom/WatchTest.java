package dev.intapocom;

import android.app.Application;
import android.content.ComponentName;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 35, qualifiers = "w200dp-h200dp-round-watch-xhdpi")
public class WatchTest {
    private IntercomService service;

    @Before public void connect() {
        var app = RuntimeEnvironment.getApplication();
        shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        service = Robolectric.setupService(IntercomService.class);
        shadowOf(app).setComponentNameAndServiceForBindService(new ComponentName(app, IntercomService.class), service.onBind(null));
    }

    @After public void cleanup() { service.onDestroy(); }

    private View setup(MainActivity activity) {
        activity.cameras = List.of(
                new Camera("one", "Kitchen", "127.0.0.1", "demo", new TileStyle(TileStyle.COLORS[0], "cooking-pot", TileStyle.Display.BOTH)),
                new Camera("two", "Bedroom", "127.0.0.2", "demo", new TileStyle(TileStyle.COLORS[1], "bed", TileStyle.Display.BOTH)));
        ReflectionHelpers.callInstanceMethod(activity, "home");
        idle();
        return activity.getWindow().getDecorView();
    }

    @Test public void roomShortcutResolvesByIdAndNeverOpensAudio() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            setup(a);
            a.onNewIntent(new android.content.Intent().putExtra(RoomTile.ROOM, "two"));
            idle();
            View root = a.getWindow().getDecorView();
            assertNotNull(find(root, "‹  Bedroom"));
            assertNotNull(find(root, "Hold to talk"));
            assertEquals(0, service.count());
            a.onNewIntent(new android.content.Intent().putExtra(RoomTile.ROOM, "removed"));
            idle();
            assertNotNull(find(root, "Talk to Kitchen"));
            assertEquals(0, service.count());
        }
    }

    @Test public void tileBindingsSurviveReorderingAndNeverFallBackToAnotherRoom() {
        var app = RuntimeEnvironment.getApplication();
        Camera first = new Camera("one", "Kitchen", "127.0.0.1", "demo");
        Camera second = new Camera("two", "Bedroom", "127.0.0.2", "demo");
        app.getSharedPreferences("roomTiles", 0).edit().putString("slot0", first.id)
                .putString("slot1", second.id).apply();
        List<Camera> reordered = List.of(second, first);
        assertSame(first, RoomTile.selected(app, 0, reordered));
        assertSame(second, RoomTile.selected(app, 1, reordered));
        assertNull(RoomTile.selected(app, 0, List.of(second)));
        assertNull(RoomTile.selected(app, 2, reordered));
        assertEquals(List.of(first, second), RoomTile.rooms(app, 0, reordered));
        assertTrue(RoomTile.rooms(app, 0, List.of(second)).isEmpty());
    }

    @Test public void buttonFitsAndReleaseKeepsListening() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            View root = setup(a);
            find(root, "Talk to Kitchen").performClick();
            idle();
            assertEquals(0, service.count());
            View hold = find(root, "Hold to talk");
            assertTrue(hold.isEnabled());
            assertEquals(hold.getWidth(), hold.getHeight());
            assertEquals(a.glyphs.symbol("mic"), ((TextView) hold).getText().toString());
            assertTrue(hold.getHeight() >= 48 * a.getResources().getDisplayMetrics().density);
            int[] p = new int[2];
            TextView stop = (TextView) find(root, "Stop all");
            assertEquals(a.glyphs.symbol("circle-stop"), stop.getText().toString());
            stop.getLocationInWindow(p);
            assertTrue(p[1] + stop.getHeight() <= root.getHeight());
            touch(hold, MotionEvent.ACTION_DOWN);
            assertNull(a.held);
            shadowOf(Looper.getMainLooper()).idleFor(210, TimeUnit.MILLISECONDS);
            assertEquals(1, service.count());
            assertSame(hold, a.held);
            touch(hold, MotionEvent.ACTION_UP);
            assertNull(a.held);
            assertEquals(1, service.count());
            stop.performClick();
            assertEquals(0, service.count());
        }
    }

    @Test public void swipeOverMicChangesRoomsWithoutStartingAudio() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            View root = setup(a);
            View kitchen = find(root, "Talk to Kitchen");
            View bedroom = find(root, "Talk to Bedroom");
            assertEquals(kitchen.getHeight(), kitchen.getWidth());
            assertTrue(bedroom.getLeft() >= kitchen.getRight());
            assertNotNull(find(kitchen, a.glyphs.symbol("cooking-pot")));
            a.cameras = List.of(a.cameras.get(0), a.cameras.get(1),
                    new Camera("three", "Office", "127.0.0.3", "demo"));
            kitchen.performClick();
            idle();
            swipe(root, -1);
            assertNotNull(find(root, "‹  Bedroom"));
            swipe(root, 1);
            assertNotNull(find(root, "‹  Kitchen"));
            swipe(root, 1);
            assertNotNull(find(root, "‹  Office"));
            shadowOf(Looper.getMainLooper()).idleFor(250, TimeUnit.MILLISECONDS);
            assertNull(a.held);
            assertEquals(0, service.count());
        }
    }

    @Test public void swipeClosesHandsFreeLineAndNeverOpensTheNextOne() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            View root = setup(a);
            find(root, "Mode · Hold").performClick();
            find(root, "Open line").performClick();
            find(root, "Talk to Kitchen").performClick();
            idle();
            View open = find(root, "Open line");
            assertNotNull(find(open, a.glyphs.symbol("phone")));
            open.performClick();
            assertEquals(1, service.count());
            assertNotNull(find(find(root, "Close line"), a.glyphs.symbol("phone-off")));
            swipe(root, -1);
            assertNotNull(find(root, "‹  Bedroom"));
            assertNotNull(find(root, "Open line"));
            assertNull(a.held);
            assertEquals(0, service.count());
            swipe(root, 1);
            assertEquals(0, service.count());
        }
    }

    @Test public void losingFocusCancelsPendingMicPress() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            View root = setup(a);
            find(root, "Talk to Kitchen").performClick();
            idle();
            touch(find(root, "Hold to talk"), MotionEvent.ACTION_DOWN);
            a.onWindowFocusChanged(false);
            shadowOf(Looper.getMainLooper()).idleFor(250, TimeUnit.MILLISECONDS);
            assertNull(a.held);
            assertEquals(0, service.count());
        }
    }

    @Test public void horizontalSwipesChangeModeEvenWithOnlyOneCamera() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            View root = setup(a);
            a.cameras = List.of(a.cameras.get(0));
            find(root, "Talk to Kitchen").performClick();
            idle();
            swipe(root, -1, 0);
            shadowOf(Looper.getMainLooper()).idleFor(250, TimeUnit.MILLISECONDS);
            assertNotNull(find(root, "‹  Kitchen"));
            assertTrue(a.store.openLine(false));
            assertEquals(0, service.count());
            find(root, "Open line").performClick();
            assertEquals(1, service.count());
            swipe(root, 1, 0);
            assertNotNull(find(root, "Hold to talk"));
            assertFalse(a.store.openLine(true));
            assertNull(a.held);
            assertEquals(0, service.count());
        }
    }

    @Test public void diagonalDragDoesNotChangeModeOrCamera() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            View root = setup(a);
            find(root, "Talk to Kitchen").performClick();
            idle();
            swipe(root, 1, -1);
            assertNotNull(find(root, "‹  Kitchen"));
            assertNotNull(find(root, "Hold to talk"));
            assertEquals(0, service.count());
        }
    }

    private static void swipe(View root, int direction) {
        swipe(root, 0, direction);
    }

    private static void swipe(View root, int horizontal, int vertical) {
        int x = root.getWidth() / 2, y = root.getHeight() / 2;
        int[] actions = {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP};
        for (int i = 0; i < actions.length; i++) {
            MotionEvent event = MotionEvent.obtain(0, i * 50, actions[i],
                    x + horizontal * i * x / 3, y + vertical * i * y / 3, 0);
            root.dispatchTouchEvent(event);
            event.recycle();
        }
        idle();
    }

    @Test public void groupMarksSelectedRoomsWithoutStartingAudio() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            View root = setup(a);
            assertEquals(TileStyle.Meter.DOTS, a.meter);
            find(root, "Group talk").performClick();
            View kitchen = (View) find(root, "Kitchen").getParent();
            String broadcast = a.glyphs.symbol("radio");
            assertNull(find(root, broadcast));
            kitchen.performClick();
            assertNotNull(find(kitchen, broadcast));
            assertNotNull(find(root, "Use selected (1)"));
            kitchen.performClick();
            assertNull(find(kitchen, broadcast));
            assertNotNull(find(root, "All cameras"));
            assertEquals(0, service.count());
        }
    }

    @Test public void watchGroupCanBeSavedRecalledAndDeletedWithoutStartingAudio() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            View root = setup(a);
            a.store = new CameraStore(a) {
                @Override void save(List<Camera> items, List<CameraGroup> groups) {}
            };
            find(root, "Group talk").performClick();
            ((View) find(root, "Kitchen").getParent()).performClick();
            assertFalse(find(root, "Save group").isEnabled());
            ((View) find(root, "Bedroom").getParent()).performClick();
            find(root, "Save group").performClick();
            find(root, "Cancel").performClick();
            assertTrue(find(root, "Save group").isEnabled());
            find(root, "Save group").performClick();
            TextView name = root.findViewById(find(root, "Group name").getLabelFor());
            name.setText("House");
            find(root, "Save").performClick();
            find(root, "Talk to group House").performClick();
            assertNotNull(find(root, "‹  House"));
            assertEquals(a.cameras, ReflectionHelpers.getField(a, "targets"));
            assertEquals(0, service.count());
            a.back();
            find(root, "Talk to group House").performLongClick();
            find(root, "Edit group").performClick();
            find(root, "Delete group").performClick();
            find(root, "Delete").performClick();
            assertTrue(a.groups.isEmpty());
            assertEquals(2, a.cameras.size());
            assertEquals(0, service.count());
        }
    }

    @Test public void styledGroupMovesInGridAndLaunchesByIdFromWatchTile() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            View root = setup(a);
            a.store = new CameraStore(a) {
                @Override void save(List<Camera> items, List<CameraGroup> groups) {}
            };
            assertTrue(a.saveGroup(null, "Home", a.cameras, TileStyle.group()));
            String id = a.groups.get(0).id();
            a.restored();
            find(root, "Edit tiles").performClick();
            find(root, "Group · Home").performClick();
            find(root, "Move").performClick();
            find(root, "1 · Kitchen").performClick();
            assertEquals(id, a.grid().get(0).id());
            find(root, "Edit tiles").performClick();
            find(root, "Group · Home").performClick();
            find(root, "Tile style").performClick();
            find(root, "Color").performClick();
            find(root, "#FFAEB2").performClick();
            find(root, "Choose glyph").performClick();
            find(root, "house").performClick();
            find(root, "Size · Medium").performClick();
            find(root, "XL").performClick();
            find(root, "Show · Both").performClick();
            find(root, "Glyph").performClick();
            find(root, "Apply").performClick();
            assertEquals(new TileStyle(TileStyle.COLORS[4], "house", TileStyle.Display.GLYPH, TileStyle.Size.XL),
                    a.grid().get(0).style());
            View bubble = find(root, "Talk to group Home");
            assertNotNull(find(bubble, a.glyphs.symbol("house")));
            assertNotNull(((ViewGroup) bubble).getChildAt(0).getForeground());
            assertNull(find(bubble, "Home"));
            find(root, "Watch tiles").performClick();
            find(root, "Intapocom 1").performClick();
            find(root, "Clear selection").performClick();
            find(root, "Bedroom").performClick();
            find(root, "Group · Home").performClick();
            find(root, "Save").performClick();
            assertEquals(List.of(a.cameras.get(1), a.groups.get(0)), RoomTile.rooms(a, 0, a.grid()));
            a.onNewIntent(new android.content.Intent().putExtra(RoomTile.ROOM, id));
            idle();
            assertEquals(a.cameras, ReflectionHelpers.getField(a, "targets"));
            assertNotNull(find(root, "‹  Home"));
            assertEquals(0, service.count());
            swipe(root, -1, 0);
            find(root, "Open line").performClick();
            assertEquals(2, service.count());
            swipe(root, -1);
            assertNotNull(find(root, "‹  Kitchen"));
            assertEquals(0, service.count());
            a.deleteGroup(a.groups.get(0));
            assertEquals(List.of(a.cameras.get(1)), RoomTile.rooms(a, 0, a.grid()));
            a.onNewIntent(new android.content.Intent().putExtra(RoomTile.ROOM, id));
            assertNotNull(find(root, "Talk to Kitchen"));
            assertEquals(0, service.count());
        }
    }

    @Test public void groupOpenLineAndLossOfFocus() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            View root = setup(a);
            find(root, "Mode · Hold").performClick();
            find(root, "Open line").performClick();
            find(root, "Group talk").performClick();
            find(root, "All cameras").performClick();
            TextView handset = (TextView) find(root, "Open line");
            assertEquals(a.glyphs.symbol("phone"), handset.getText().toString());
            handset.performClick();
            assertEquals(2, service.count());
            assertSame(handset, find(root, "Close line"));
            assertEquals(a.glyphs.symbol("phone-off"), handset.getText().toString());
            a.onWindowFocusChanged(false);
            assertEquals(0, service.count());
            assertNull(a.held);
        }
    }

    @Test public void manualSetupIsAvailableWithoutPhone() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            View root = a.getWindow().getDecorView();
            assertNotNull(find(root, "Receive from phone"));
            find(root, "Add camera").performClick();
            assertNotNull(find(root, "IP or hostname"));
            find(root, "Test & save").performClick();
            assertTrue(a.cameras.isEmpty());
            find(root, "Cancel").performClick();
            assertFalse(a.editing);
        }
    }

    @Test public void acceptsOnlyEncryptedSettingsForCurrentWatchCode() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            setup(a);
            var result = new java.util.concurrent.atomic.AtomicReference<Backup.Settings>();
            TextView note = new TextView(a);
            try (WatchReceive receiver = new WatchReceive(a, new TextView(a), note, result::set)) {
                char[] code = ReflectionHelpers.getField(receiver, "password");
                var settings = new Backup.Settings(a.cameras, TileStyle.Meter.DOTS, true,
                        List.of(CameraGroup.from("House", a.cameras)));
                receiver.onMessageReceived(packet(Backup.encrypt(settings, "wrong code".toCharArray())));
                waitFor(() -> note.getText().toString().contains("mismatch"));
                assertNull(result.get());
                receiver.onMessageReceived(packet(Backup.encrypt(settings, code)));
                waitFor(() -> result.get() != null);
                assertEquals(2, result.get().cameras().size());
                assertEquals(settings.groups(), result.get().groups());
                assertEquals(a.cameras.get(0).password, result.get().cameras().get(0).password);
                assertEquals(a.cameras.get(1).style, result.get().cameras().get(1).style);
                assertEquals(TileStyle.Meter.DOTS, result.get().meter());
                assertTrue(result.get().openLine());
                assertArrayEquals(new char[8], code);
            }
        }
    }

    private static com.google.android.gms.wearable.MessageEvent packet(byte[] payload) {
        return new com.google.android.gms.wearable.MessageEvent() {
            public String getPath() { return Backup.WATCH_PATH; }
            public int getRequestId() { return 1; }
            public byte[] getData() { return payload; }
            public String getSourceNodeId() { return "test-phone"; }
        };
    }

    private static void waitFor(java.util.function.BooleanSupplier ready) throws Exception {
        long end = System.nanoTime() + 8_000_000_000L;
        while (!ready.getAsBoolean() && System.nanoTime() < end) {
            Thread.sleep(10);
            idle();
        }
        assertTrue(ready.getAsBoolean());
    }

    private static void touch(View v, int event) {
        MotionEvent e = MotionEvent.obtain(0, 0, event, 2, 2, 0);
        v.dispatchTouchEvent(e);
        e.recycle();
    }

    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }

    private static View find(View view, String text) {
        if (text.equals(view.getContentDescription())) return view;
        if (view instanceof TextView label && text.contentEquals(label.getText())) return view;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = find(group.getChildAt(i), text);
                if (result != null) return result;
            }
        }
        return null;
    }
}
