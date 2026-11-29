// SPDX-License-Identifier: GPL-3.0-only
package my.ytmhu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Looper;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.time.Duration;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 27)
public final class BrowserVisualsTest {
    @Test public void onlyMeasuredBinsProduceBandsAndSilenceClearsThem() {
        byte[] fft = new byte[1024];
        float[] bands = new float[12];
        fft[0] = 127; // DC does not count as bass.
        fft[2] = 64;  // 46.875 Hz.
        fft[42] = 96; // 984.375 Hz.
        BrowserVisuals.spectrum(fft, 48_000_000, bands);
        assertTrue(bands[0] > 0f);
        assertTrue(bands[5] > bands[0]);
        assertEquals(0f, bands[6], 0f);
        BrowserVisuals.spectrum(new byte[1024], 48_000_000, bands);
        for (float level : bands) assertEquals(0f, level, 0f);
    }

    @Test public void profilesBoundTheAnimationCadence() {
        assertEquals(0, BrowserVisuals.frameInterval(PerformancePolicy.Profile.ULTRA_LITE));
        assertEquals(0, BrowserVisuals.frameInterval(PerformancePolicy.Profile.LITE));
        assertEquals(80, BrowserVisuals.frameInterval(PerformancePolicy.Profile.BALANCED));
        assertEquals(50, BrowserVisuals.frameInterval(PerformancePolicy.Profile.HIGH_QUALITY));
    }

    @Test
    @Config(sdk = 31)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void artworkProducesRealTintAndHiddenBrowserPaintsNothing() {
        android.content.Context context = RuntimeEnvironment.getApplication();
        AppSettings prefs = new AppSettings(context);
        prefs.set("animatedBrowser", true);
        BrowserVisuals view = new BrowserVisuals(context, prefs, new Appearance(context, prefs));
        view.layout(0, 0, 120, 80);
        Bitmap art = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
        art.eraseColor(Color.RED);
        view.setArtwork(art);
        view.update(true, true, PerformancePolicy.Profile.BALANCED, 0);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
        Bitmap result = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(result));
        assertTrue(Color.red(result.getPixel(34, 20)) > 0);
        view.update(false, false, PerformancePolicy.Profile.BALANCED, 0);
        result.eraseColor(Color.TRANSPARENT);
        view.draw(new Canvas(result));
        assertEquals(Color.TRANSPARENT, result.getPixel(34, 20));
    }
}
