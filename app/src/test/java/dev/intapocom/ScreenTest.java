package dev.intapocom;

import android.app.AlertDialog;
import android.content.ComponentName;
import android.view.MotionEvent;
import org.junit.Before;
import org.junit.After;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.util.ReflectionHelpers;
import static org.robolectric.Shadows.shadowOf;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.EditText;
import android.os.Looper;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ScreenTest {
    private IntercomService service;

    @Before public void connect() {
        service = Robolectric.setupService(IntercomService.class);
        var app = RuntimeEnvironment.getApplication();
        shadowOf(app).setComponentNameAndServiceForBindService(
                new ComponentName(app, IntercomService.class), service.onBind(null));
    }

    @After public void cleanup() { service.onDestroy(); }

    private void configure(MainActivity activity) {
        ReflectionHelpers.setField(activity, "audio", new TalkSessionTest.FakeAudio());
        ReflectionHelpers.setField(activity, "cameras", java.util.Arrays.asList(
                new Camera("a", "Hall", "127.0.0.1", "test"),
                new Camera("b", "Desk", "127.0.0.2", "test")));
        ReflectionHelpers.callInstanceMethod(activity, "rebuild");
    }

    @Test public void openLineTogglesSwitchesAndStops() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            configure(activity);
            View root = activity.getWindow().getDecorView();
            find(root, "Open line").performClick();
            View hall = find(root, "Open line to Hall");
            View desk = find(root, "Open line to Desk");
            hall.performClick();
            assertSame(hall, find(root, "Close line to Hall"));
            assertNotNull(service.receiver("a"));
            desk.performClick();
            assertNull(service.receiver("a"));
            assertNotNull(service.receiver("b"));
            assertSame(desk, find(root, "Close line to Desk"));
            desk.performClick();
            assertEquals(0, service.count());
            hall.performClick();
            find(root, "Stop all").performClick();
            assertEquals(0, service.count());
            assertSame(hall, find(root, "Open line to Hall"));
            hall.performClick();
            activity.onWindowFocusChanged(false);
            assertEquals(0, service.count());
            assertSame(hall, find(root, "Open line to Hall"));
            hall.performClick();
            find(root, "Push to talk").performClick();
            assertEquals(0, service.count());
            assertNotNull(find(root, "Hold to talk to Hall"));
        }
    }

    @Test public void closingOneLinePreservesOtherListeners() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            configure(activity);
            View root = activity.getWindow().getDecorView();
            View hall = find(root, "Hold to talk to Hall");
            touch(hall, MotionEvent.ACTION_DOWN);
            touch(hall, MotionEvent.ACTION_UP);
            find(root, "Open line").performClick();
            find(root, "Open line to Desk").performClick();
            assertEquals(2, service.count());
            find(root, "Close line to Desk").performClick();
            assertEquals(1, service.count());
            assertNotNull(service.receiver("a"));
        }
    }

    @Test public void pushToTalkRetainsIdleConnectionOnlyWhileVisible() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            configure(activity);
            View root = activity.getWindow().getDecorView();
            View hall = find(root, "Hold to talk to Hall");
            touch(hall, MotionEvent.ACTION_DOWN);
            TalkSession session = ReflectionHelpers.getField(activity, "talk");
            assertNotNull(session);
            touch(hall, MotionEvent.ACTION_UP);
            shadowOf(Looper.getMainLooper()).idleFor(8, TimeUnit.SECONDS);
            assertSame(session, ReflectionHelpers.getField(activity, "talk"));
            assertNull(ReflectionHelpers.getField(activity, "held"));
            touch(hall, MotionEvent.ACTION_DOWN);
            assertSame(session, ReflectionHelpers.getField(activity, "talk"));
            touch(hall, MotionEvent.ACTION_UP);
            activity.onWindowFocusChanged(false);
            assertNull(ReflectionHelpers.getField(activity, "talk"));
            assertEquals(1, service.count());
        }
    }

    @Test public void independentButtonsAndGlobalStop() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            configure(activity);
            View root = activity.getWindow().getDecorView();
            View hall = find(root, "Hold to talk to Hall");
            View desk = find(root, "Hold to talk to Desk");
            View stop = find(root, "Stop all");
            touch(hall, MotionEvent.ACTION_DOWN);
            assertNotNull(service.receiver("a"));
            touch(hall, MotionEvent.ACTION_UP);
            assertEquals(1, service.count());
            touch(desk, MotionEvent.ACTION_DOWN);
            touch(desk, MotionEvent.ACTION_CANCEL);
            assertEquals(2, service.count());
            assertTrue(stop.isEnabled());
            stop.performClick();
            assertEquals(0, service.count());
            touch(desk, MotionEvent.ACTION_DOWN);
            assertNotNull(service.receiver("b"));
            assertNull(service.receiver("a"));
            activity.onWindowFocusChanged(false);
            assertEquals("Hold to talk to Desk", desk.getContentDescription());
            assertEquals(1, service.count());
            service.onTaskRemoved(null);
            assertEquals(0, service.count());
        }
    }

    @Test public void gridAndEditToolsDoNotStartAudio() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            configure(activity);
            View root = activity.getWindow().getDecorView();
            shadowOf(Looper.getMainLooper()).idle();
            View left = find(root, "Hold to talk to Hall");
            View right = find(root, "Hold to talk to Desk");
            assertTrue(left.getHeight() >= 140 * activity.getResources().getDisplayMetrics().density);
            assertTrue(left.getRight() < right.getLeft());
            assertEquals(left.getParent(), right.getParent());
            assertNull(find(root, "Add camera"));
            find(root, "Edit tiles").performClick();
            assertNotNull(find(root, "Move Desk"));
            assertNotNull(find(root, "Add camera"));
            assertNull(find(root, "Hold to talk to Hall"));
            ReflectionHelpers.setField(activity, "store", new CameraStore(activity) {
                @Override void save(List<Camera> items, List<CameraGroup> groups) {}
            });
            ReflectionHelpers.callInstanceMethod(activity, "move",
                    ReflectionHelpers.ClassParameter.from(int.class, 1),
                    ReflectionHelpers.ClassParameter.from(int.class, 0));
            find(root, "Meter").performClick();
            ((View) find(ShadowAlertDialog.getLatestDialog().getWindow().getDecorView(), "Hidden").getParent()).performClick();
            find(root, "Done").performClick();
            shadowOf(Looper.getMainLooper()).idle();
            TileView desk = (TileView) find(root, "Hold to talk to Desk");
            assertEquals(View.GONE, desk.meter.getVisibility());
            assertTrue(desk.getRight() < find(root, "Hold to talk to Hall").getLeft());
            assertEquals(0, service.count());
        }
    }

    @Test public void groupTilePushesToMembersAndLongPressEditsSelection() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            configure(a);
            a.cameras = List.of(a.cameras.get(0), a.cameras.get(1),
                    new Camera("c", "Kitchen", "127.0.0.3", "test"));
            a.store = new CameraStore(a) {
                @Override void save(List<Camera> items, List<CameraGroup> groups) {}
            };
            View root = a.getWindow().getDecorView();
            find(root, "Select cameras").performClick();
            assertFalse(find(root, "Save group").isEnabled());
            find(root, "Select Hall").performClick();
            find(root, "Select Desk").performClick();
            find(root, "Save group").performClick();
            AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();
            field(dialog, "Group name").setText("Upstairs");
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            assertEquals(1, a.groups.size());
            assertFalse(a.saveGroup(null, "UPSTAIRS", a.cameras, TileStyle.group()));
            View group = find(root, "Hold to talk to group Upstairs");
            assertTrue(group instanceof TileView);
            assertNotNull(find(group, a.glyphs.symbol("layers")));
            assertEquals(0, service.count());
            shadowOf(Looper.getMainLooper()).idle();
            touchAt(group, MotionEvent.ACTION_DOWN, group.getHeight() * .8f);
            assertEquals(2, service.count());
            touchAt(group, MotionEvent.ACTION_UP, group.getHeight() * .8f);
            assertNull(service.receiver("c"));
            find(root, "Stop all").performClick();
            group.performLongClick();
            assertNotNull(find(root, "Deselect Hall"));
            assertNotNull(find(root, "Deselect Desk"));
            find(root, "Select Kitchen").performClick();
            find(root, "Deselect Hall").performClick();
            find(root, "Edit group · Upstairs").performClick();
            dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();
            field(dialog, "Group name").setText("Both");
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            find(root, "Hold to talk to group Both").performLongClick();
            assertNotNull(find(root, "Select Hall"));
            assertNotNull(find(root, "Deselect Desk"));
            assertNotNull(find(root, "Deselect Kitchen"));
            assertEquals(1, a.groups.size());
        }
    }

    @Test public void editMoveAndOpenGroupLikeACamera() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            configure(a);
            a.store = new CameraStore(a) {
                @Override void save(List<Camera> items, List<CameraGroup> groups) {}
            };
            assertTrue(a.saveGroup(null, "Upstairs", a.cameras, TileStyle.group()));
            String id = a.groups.get(0).id();
            View root = a.getWindow().getDecorView();
            find(root, "Edit tiles").performClick();
            find(root, "Move Upstairs").performClick();
            AlertDialog positions = (AlertDialog) ShadowAlertDialog.getLatestDialog();
            positions.getListView().performItemClick(null, 0, 0);
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(id, a.grid().get(0).id());
            find(root, "Edit Group · Upstairs").performClick();
            AlertDialog edit = (AlertDialog) ShadowAlertDialog.getLatestDialog();
            field(edit, "Group name").setText("Home");
            find(edit.getWindow().getDecorView(), "Tile style").performClick();
            AlertDialog style = (AlertDialog) ShadowAlertDialog.getLatestDialog();
            View options = style.getWindow().getDecorView();
            find(options, "Large").performClick();
            find(options, "Title").performClick();
            find(options, "Lime").performClick();
            style.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            edit.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            assertEquals(id, a.grid().get(0).id());
            assertEquals(new TileStyle(TileStyle.COLORS[5], "users", TileStyle.Display.TITLE, TileStyle.Size.LARGE),
                    a.grid().get(0).style());
            find(root, "Done").performClick();
            find(root, "Open line").performClick();
            View group = find(root, "Open line to group Home");
            assertNull(find(group, a.glyphs.symbol("users")));
            assertNotNull(find(group, a.glyphs.symbol("layers")));
            assertTrue(group.getMinimumHeight() > find(root, "Open line to Desk").getMinimumHeight());
            assertEquals(0, service.count());
            group.performClick();
            assertEquals(2, service.count());
            find(root, "Close line to group Home").performClick();
            assertEquals(0, service.count());
            assertTrue(a.changeCamera(a.cameras.get(0), null));
            assertTrue(a.groups.isEmpty());
        }
    }

    @Test public void groupPushAndOpenLineCloseAllDestinationsSafely() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            configure(activity);
            View root = activity.getWindow().getDecorView();
            find(root, "Select cameras").performClick();
            assertFalse(find(root, "Hold to talk to group").isEnabled());
            find(root, "Select all").performClick();
            View group = find(root, "Hold to talk to group");
            touch(group, MotionEvent.ACTION_DOWN);
            assertEquals(2, service.count());
            assertFalse(find(root, "Deselect Desk").isEnabled());
            touch(group, MotionEvent.ACTION_UP);
            assertEquals(2, service.count());
            find(root, "Stop all").performClick();
            assertEquals(0, service.count());
            find(root, "Open line").performClick();
            find(root, "Open group line").performClick();
            assertEquals(2, service.count());
            find(root, "Close group line").performClick();
            assertEquals(0, service.count());
            find(root, "Open group line").performClick();
            find(root, "Done").performClick();
            assertEquals(0, service.count());
            assertNull(ReflectionHelpers.getField(activity, "talk"));
        }
    }

    @Test public void tileLongPressPreselectsWithoutOpeningTheMicrophone() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            configure(activity);
            View root = activity.getWindow().getDecorView();
            var main = shadowOf(Looper.getMainLooper());
            for (boolean open : new boolean[]{false, true}) {
                if (open) find(root, "Open line").performClick();
                main.idle();
                View tile = find(root, open ? "Open line to Desk" : "Hold to talk to Desk");
                float y = tile.getHeight() * (open ? .8f : .32f);
                touchAt(tile, MotionEvent.ACTION_DOWN, y);
                assertNull(activity.held);
                main.idleFor(android.view.ViewConfiguration.getLongPressTimeout() + 200, TimeUnit.MILLISECONDS);
                touchAt(tile, MotionEvent.ACTION_UP, y);
                main.idle();
                assertNotNull(find(root, "Deselect Desk"));
                assertNotNull(find(root, "Select Hall"));
                assertNotNull(find(root, "1 selected"));
                assertNull(activity.talk);
                assertEquals(0, service.count());
                find(root, "Done").performClick();
            }
        }
    }

    @Test public void topCancelCannotTransmitAndLongTalkDoesNotSelect() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            configure(activity);
            View root = activity.getWindow().getDecorView();
            var main = shadowOf(Looper.getMainLooper());
            main.idle();
            View tile = find(root, "Hold to talk to Hall");
            touchAt(tile, MotionEvent.ACTION_DOWN, 3);
            touchAt(tile, MotionEvent.ACTION_CANCEL, 3);
            main.idleFor(900, TimeUnit.MILLISECONDS);
            assertNull(activity.talk);
            assertEquals(0, service.count());
            touch(tile, MotionEvent.ACTION_DOWN);
            assertSame(tile, activity.held);
            main.idleFor(900, TimeUnit.MILLISECONDS);
            assertSame(tile, activity.held);
            assertNull(find(root, "Deselect Hall"));
            touch(tile, MotionEvent.ACTION_UP);
            assertNull(activity.held);
            assertEquals(1, service.count());
        }
    }

    @Test public void groupCirclesShowTheBroadcastGlyphOnlyWhenSelected() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            configure(activity);
            View root = activity.getWindow().getDecorView();
            find(root, "Select cameras").performClick();
            String broadcast = activity.glyphs.symbol("radio");
            View hall = find(root, "Select Hall");
            assertNull(find(hall, broadcast));
            hall.performClick();
            shadowOf(Looper.getMainLooper()).idle();
            View mark = find(hall, broadcast);
            assertEquals(activity.dp(36), mark.getWidth());
            assertEquals(mark.getWidth(), mark.getHeight());
            assertNull(find(find(root, "Select Desk"), broadcast));
            hall.performClick();
            assertNull(find(hall, broadcast));
            assertEquals(0, service.count());
        }
    }

    @Test public void existingMeterSettingsSurviveTheRename() {
        var context = RuntimeEnvironment.getApplication();
        var prefs = context.getSharedPreferences("intercom", 0);
        CameraStore store = new CameraStore(context);
        assertEquals(TileStyle.Meter.DOTS, store.meter());
        for (String saved : new String[]{"BARS", "RISING"}) {
            prefs.edit().putString("meter", saved).apply();
            assertEquals(TileStyle.Meter.BARS, store.meter());
        }
        store.display(TileStyle.Meter.WAVE, false);
        assertEquals(TileStyle.Meter.WAVE, store.meter());
    }

    @Test public void meterButtonAndPickerShareCurrentStyle() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            configure(activity);
            View root = activity.getWindow().getDecorView();
            find(root, "Edit tiles").performClick();
            assertSame(find(root, "Import").getParent(), find(root, "Watch").getParent());
            assertSame(find(root, "Export").getParent(), find(root, "Watch").getParent());
            assertNotNull(find(root, "Dots"));
            find(root, "Meter").performClick();
            var choices = ShadowAlertDialog.getLatestDialog().getWindow().getDecorView();
            ViewGroup rows = (ViewGroup) find(choices, "Dots").getParent().getParent();
            String[] names = {"Dots", "Bars", "Line", "Wave", "Segments", "Split", "Hidden"};
            assertEquals(names.length, rows.getChildCount());
            for (int i = 0; i < names.length; i++) {
                assertNotNull(find(rows.getChildAt(i), names[i]));
            }
            ((View) find(choices, "Bars").getParent()).performClick();
            assertNotNull(find(root, "Bars"));
            assertEquals(TileStyle.Meter.BARS, activity.store.meter());
            assertEquals(0, service.count());
        }
    }

    private static void touch(View view, int action) {
        touchAt(view, action, view.getHeight() * .75f);
    }

    private static void touchAt(View view, int action, float y) {
        long now = android.os.SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, view.getWidth() * .5f, y, 0);
        view.dispatchTouchEvent(event);
        event.recycle();
    }

    private static AlertDialog scan(AlertDialog form) {
        find(form.getWindow().getDecorView(), "Scan for cameras").performClick();
        return (AlertDialog) ShadowAlertDialog.getLatestDialog();
    }

    private static View awaitScan(AlertDialog picker) throws Exception {
        View retry = picker.getButton(AlertDialog.BUTTON_POSITIVE);
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (!retry.isEnabled() && System.nanoTime() < end) {
            Thread.sleep(5);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertTrue(retry.isEnabled());
        return picker.getWindow().getDecorView();
    }

    @Test public void discoveryPrefillsAnUnsavedCameraWithoutLoggingIn() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            configure(a);
            a.discovery = found -> {
                found.accept(new TapoDiscovery.Found("127.0.0.1", "C200"));
                found.accept(new TapoDiscovery.Found("192.0.2.35", "C200"));
            };
            View root = a.getWindow().getDecorView();
            find(root, "Edit tiles").performClick();
            find(root, "Add camera").performClick();
            AlertDialog add = (AlertDialog) ShadowAlertDialog.getLatestDialog();
            AlertDialog picker = scan(add);
            View list = awaitScan(picker);
            assertNotNull(find(list, "2 cameras found"));
            assertNotNull(find(list, "Already added · Hall"));
            assertFalse(((View) find(list, "127.0.0.1").getParent().getParent()).isEnabled());
            ((View) find(list, "192.0.2.35").getParent().getParent()).performClick();
            assertFalse(picker.isShowing());
            assertEquals("192.0.2.35", field(add, "Local IP or hostname").getText().toString());
            assertEquals("C200 · 35", field(add, "Camera name").getText().toString());
            assertTrue(field(add, "Tapo account password").getText().toString().isEmpty());
            assertEquals(2, a.cameras.size());
            assertEquals(0, service.count());
            add.dismiss();
        }
    }

    @Test public void rescanUpdatesOnlyDraftAddressAndRequiresNewPassword() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            configure(a);
            View root = a.getWindow().getDecorView();
            find(root, "Edit tiles").performClick();
            find(root, "Edit Desk").performClick();
            AlertDialog form = (AlertDialog) ShadowAlertDialog.getLatestDialog();
            field(form, "Tapo account password").setText("old");
            a.discovery = found -> {};
            AlertDialog picker = scan(form);
            assertNotNull(find(awaitScan(picker), a.getString(R.string.scan_empty)));
            a.discovery = found -> found.accept(new TapoDiscovery.Found("192.0.2.80", "C200"));
            picker.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            ((View) find(awaitScan(picker), "192.0.2.80").getParent().getParent()).performClick();
            assertEquals("Desk", field(form, "Camera name").getText().toString());
            assertEquals("192.0.2.80", field(form, "Local IP or hostname").getText().toString());
            form.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            assertNotNull(field(form, "Tapo account password").getError());
            assertEquals("127.0.0.2", a.cameras.get(1).host);
            form.dismiss();
        }
    }

    @Test public void offlineScanOffersRetryAndManualEntry() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            shadowOf(a.getSystemService(android.net.ConnectivityManager.class)).setActiveNetworkInfo(null);
            find(a.getWindow().getDecorView(), "Add camera").performClick();
            AlertDialog form = (AlertDialog) ShadowAlertDialog.getLatestDialog();
            AlertDialog picker = scan(form);
            assertNotNull(find(awaitScan(picker), a.getString(R.string.scan_no_network)));
            picker.cancel();
            assertTrue(field(form, "Local IP or hostname").isEnabled());
            form.dismiss();
        }
    }

    @Test public void cancellingScanInterruptsWorkerAndPreservesManualInput() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            var started = new java.util.concurrent.CountDownLatch(1);
            var stopped = new java.util.concurrent.CountDownLatch(1);
            a.discovery = found -> {
                started.countDown();
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException done) {
                    found.accept(new TapoDiscovery.Found("192.0.2.51", "C200"));
                    stopped.countDown();
                }
            };
            find(a.getWindow().getDecorView(), "Add camera").performClick();
            AlertDialog form = (AlertDialog) ShadowAlertDialog.getLatestDialog();
            field(form, "Local IP or hostname").setText("office.local");
            AlertDialog picker = scan(form);
            assertTrue(started.await(2, TimeUnit.SECONDS));
            picker.cancel();
            shadowOf(Looper.getMainLooper()).idle();
            assertTrue(stopped.await(2, TimeUnit.SECONDS));
            shadowOf(Looper.getMainLooper()).idle();
            assertNull(find(picker.getWindow().getDecorView(), "192.0.2.51"));
            assertEquals("office.local", field(form, "Local IP or hostname").getText().toString());
            form.dismiss();
        }
    }

    @Test public void verifyBeforeAddingOrEditing() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            View root = activity.getWindow().getDecorView();
            AtomicReference<List<Camera>> saved = new AtomicReference<>();
            ReflectionHelpers.setField(activity, "store", new CameraStore(activity) {
                @Override void save(List<Camera> items, List<CameraGroup> groups) { saved.set(items); }
            });
            ReflectionHelpers.setField(activity, "login", (MainActivity.LoginCheck) (connection, camera) -> {
                if (!camera.password.equals("good")) throw new Tapo.Rejected("Check Tapo password");
            });
            find(root, "Add camera").performClick();
            AlertDialog add = (AlertDialog) ShadowAlertDialog.getLatestDialog();
            field(add, "Camera name").setText("Desk");
            field(add, "Local IP or hostname").setText("desk.local");
            field(add, "Tapo account password").setText("wrong");
            saveAndWait(add);
            assertTrue(add.isShowing());
            assertNotNull(find(add.getWindow().getDecorView(), "Login rejected. Check your Tapo account password."));
            assertNull(saved.get());
            field(add, "Tapo account password").setText("good");
            saveAndWait(add);
            assertFalse(add.isShowing());
            assertEquals("Desk", saved.get().get(0).name);

            find(root, "Edit tiles").performClick();
            find(root, "Edit Desk").performClick();
            AlertDialog edit = (AlertDialog) ShadowAlertDialog.getLatestDialog();
            field(edit, "Camera name").setText("Office");
            field(edit, "Tapo account password").setText("wrong");
            saveAndWait(edit);
            assertEquals("Desk", saved.get().get(0).name);
            assertEquals("good", saved.get().get(0).password);
            field(edit, "Tapo account password").setText("");
            saveAndWait(edit);
            assertFalse(edit.isShowing());
            assertEquals("Office", saved.get().get(0).name);
            assertEquals("good", saved.get().get(0).password);
        }
    }

    @Test public void unreachableCameraDoesNotReplaceSavedSettings() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            configure(activity);
            View root = activity.getWindow().getDecorView();
            ReflectionHelpers.setField(activity, "login", (MainActivity.LoginCheck) (connection, camera) -> {
                throw new java.net.SocketTimeoutException();
            });
            find(root, "Edit tiles").performClick();
            find(root, "Edit Desk").performClick();
            AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();
            field(dialog, "Camera name").setText("New desk");
            saveAndWait(dialog);
            assertTrue(dialog.isShowing());
            assertNotNull(find(dialog.getWindow().getDecorView(), activity.getString(R.string.login_unreachable)));
            assertNotNull(find(root, "Edit Desk"));
            dialog.dismiss();
        }
    }

    private static EditText field(AlertDialog dialog, String label) {
        View root = dialog.getWindow().getDecorView();
        return root.findViewById(find(root, label).getLabelFor());
    }

    private static void saveAndWait(AlertDialog dialog) throws Exception {
        View save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        save.performClick();
        assertFalse(save.isEnabled());
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (!save.isEnabled() && System.nanoTime() < end) {
            Thread.sleep(5);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertTrue(save.isEnabled());
    }

    @Test public void setupAndValidation() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            View root = activity.getWindow().getDecorView();
            assertFalse(find(root, "Stop all").isEnabled());
            find(root, "Add camera").performClick();
            AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();
            assertTrue(dialog.isShowing());
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            assertTrue(dialog.isShowing());
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        }
    }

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
