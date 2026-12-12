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

    @Test public void independentButtonsAndGlobalStop() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            ReflectionHelpers.setField(activity, "cameras", java.util.Arrays.asList(
                    new Camera("a", "Hall", "127.0.0.1", "test"),
                    new Camera("b", "Desk", "127.0.0.2", "test")));
            ReflectionHelpers.callInstanceMethod(activity, "rebuild");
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
            assertEquals("Hold to talk", ((TextView) desk).getText().toString());
            assertEquals(1, service.count());
            service.onTaskRemoved(null);
            assertEquals(0, service.count());
        }
    }

    private static void touch(View view, int action) {
        MotionEvent event = MotionEvent.obtain(0, 0, action, 1, 1, 0);
        view.dispatchTouchEvent(event);
        event.recycle();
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
