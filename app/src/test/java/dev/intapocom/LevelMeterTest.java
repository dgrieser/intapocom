package dev.intapocom;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Looper;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LevelMeterTest {
    private static LevelMeter meter(TileStyle.Meter type) {
        LevelMeter meter = new LevelMeter(RuntimeEnvironment.getApplication(), type, Color.WHITE);
        meter.layout(0, 0, 168, 48);
        return meter;
    }

    private static Bitmap draw(LevelMeter meter) {
        Bitmap bitmap = Bitmap.createBitmap(meter.getWidth(), meter.getHeight(), Bitmap.Config.ARGB_8888);
        meter.draw(new Canvas(bitmap));
        return bitmap;
    }

    @Test public void risingBarsHaveOneBaselineAndIncreasingHeights() {
        LevelMeter meter = meter(TileStyle.Meter.RISING);
        meter.level(32768);
        Bitmap image = draw(meter);
        int lastTop = image.getHeight();
        for (int x = 6; x < image.getWidth(); x += 12) {
            int top = 0, bottom = image.getHeight() - 1;
            while (top < bottom && image.getPixel(x, top) == 0) top++;
            while (bottom > top && image.getPixel(x, bottom) == 0) bottom--;
            assertEquals(39, bottom);
            assertTrue(top < lastTop);
            lastTop = top;
        }
    }

    @Test public void previewsChangeOverTimeAndHiddenHasNoFootprint() {
        for (var type : TileStyle.Meter.values()) {
            LevelMeter meter = meter(type);
            meter.preview();
            if (type == TileStyle.Meter.HIDDEN) {
                assertEquals(View.GONE, meter.getVisibility());
                continue;
            }
            Bitmap start = draw(meter);
            boolean changed = false;
            for (int i = 0; i < 10 && !changed; i++) {
                shadowOf(Looper.getMainLooper()).idleFor(160, TimeUnit.MILLISECONDS);
                changed = !start.sameAs(draw(meter));
            }
            assertTrue(type.name(), changed);
        }
    }
}
