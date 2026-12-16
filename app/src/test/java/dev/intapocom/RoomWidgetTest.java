package dev.intapocom;

import android.app.Application;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 35)
public class RoomWidgetTest {
    @Test public void removingOneWidgetPreservesTheOtherRoom() {
        Application app = RuntimeEnvironment.getApplication();
        var prefs = RoomWidget.bindings(app);
        prefs.edit().putString("17", "kitchen").putString("32", "office").apply();
        new RoomWidget().onDeleted(app, new int[]{17});
        assertFalse(prefs.contains("17"));
        assertEquals("office", prefs.getString("32", null));
    }
}
