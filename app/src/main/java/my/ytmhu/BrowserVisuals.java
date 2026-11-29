// SPDX-License-Identifier: GPL-3.0-only
package my.ytmhu;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.media.audiofx.Visualizer;
import android.os.SystemClock;
import android.view.View;

import org.json.JSONObject;
import java.util.Arrays;

/** Artwork-derived browser background and optional session-local spectrum. */
final class BrowserVisuals extends View {
    private static final int[] BOUNDARIES = {40, 90, 150, 240, 400, 650, 1000, 1600, 2500, 4000, 6500, 10000, 16000};
    private final AppSettings prefs;
    private final int accent;
    private final float themeSpeed;
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final float[] bands = new float[BOUNDARIES.length - 1], peaks = new float[bands.length];
    private Palette palette, previous;
    private long artChanged, lastFrame;
    private double phase;
    private boolean browsing, playing;
    private int frameMs, session;
    private Visualizer capture;

    BrowserVisuals(Context context, AppSettings prefs, Appearance appearance) {
        super(context);
        this.prefs = prefs;
        accent = appearance.accent;
        float speed = 0f;
        if (!appearance.solid && !prefs.flag("flat", false)) {
            for (JSONObject theme : appearance.themes) {
                if (!appearance.themeId.equals(theme.optString("id"))) continue;
                JSONObject background = theme.optJSONObject("background");
                if (background != null) {
                    String mode = background.optString("mode");
                    if ("kawarp".equals(mode) || "cover_fullbleed".equals(mode)) {
                        speed = (float) Math.max(0, Math.min(7, background.optDouble("speed", 1)));
                    }
                }
                break;
            }
        }
        themeSpeed = speed;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setArtwork(Bitmap art) {
        Palette next = null;
        if (art != null && themeSpeed > 0) {
            try {
                int width = art.getWidth(), height = art.getHeight();
                int light = average(art.getPixel(width / 4, height / 4), art.getPixel(width / 2, height / 4));
                int shade = average(art.getPixel(width * 3 / 4, height * 3 / 4), art.getPixel(width / 4, height / 2));
                next = new Palette(light, shade);
            } catch (RuntimeException unavailable) {
                // A bitmap that cannot expose its pixels falls back to the normal background.
            }
        }
        if (palette == null && next == null) return;
        if (palette != null) previous = palette;
        palette = next;
        artChanged = SystemClock.uptimeMillis();
        invalidate();
    }

    private static int average(int first, int second) {
        return Color.rgb((Color.red(first) + Color.red(second)) / 2, (Color.green(first) + Color.green(second)) / 2,
                (Color.blue(first) + Color.blue(second)) / 2);
    }

    void update(boolean visible, boolean isPlaying, PerformancePolicy.Profile profile, int audioSession) {
        int interval = frameInterval(profile);
        if (playing != isPlaying || browsing != visible) lastFrame = 0;
        boolean redraw = browsing != visible || playing != isPlaying || frameMs != interval;
        browsing = visible;
        playing = isPlaying;
        frameMs = interval;
        boolean spectrum = prefs.flag("browserSpectrum", false);
        boolean reactive = themeSpeed > 0 && prefs.flag("musicPulse", false);
        int wanted = browsing && playing && frameMs > 0 && (spectrum || reactive) && audioSession > 0
                && getContext().checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED ? audioSession : 0;
        if (wanted != session) {
            releaseCapture();
            session = wanted;
            if (session != 0) openCapture(session);
            redraw = true;
        }
        if (redraw) invalidate();
    }

    static int frameInterval(PerformancePolicy.Profile profile) {
        if (profile == PerformancePolicy.Profile.HIGH_QUALITY) return 50;
        return profile == PerformancePolicy.Profile.BALANCED ? 80 : 0;
    }

    private void openCapture(int audioSession) {
        try {
            capture = new Visualizer(audioSession);
            int[] supported = Visualizer.getCaptureSizeRange();
            if (supported[0] > 1024 || capture.setCaptureSize(Math.min(supported[1], 1024)) != Visualizer.SUCCESS
                    || capture.setScalingMode(Visualizer.SCALING_MODE_AS_PLAYED) != Visualizer.SUCCESS) {
                releaseCapture();
                return;
            }
            Visualizer.OnDataCaptureListener callback = new Visualizer.OnDataCaptureListener() {
                @Override public void onWaveFormDataCapture(Visualizer effect, byte[] wave, int rate) {}
                @Override public void onFftDataCapture(Visualizer effect, byte[] fft, int rate) {
                    if (capture != effect) return;
                    spectrum(fft, rate, peaks);
                    for (int i = 0; i < bands.length; i++) bands[i] += (peaks[i] - bands[i]) * (peaks[i] > bands[i] ? 0.65f : 0.24f);
                    invalidate();
                }
            };
            if (capture.setDataCaptureListener(callback, Math.min(8000, Visualizer.getMaxCaptureRate()), false, true)
                    != Visualizer.SUCCESS || capture.setEnabled(true) != Visualizer.SUCCESS) releaseCapture();
        } catch (RuntimeException unavailable) {
            releaseCapture();
        }
    }

    static void spectrum(byte[] fft, int millihertz, float[] bands) {
        Arrays.fill(bands, 0f);
        if (millihertz <= 0 || fft.length < 4) return;
        int band = 0;
        for (int bin = 1; bin < fft.length / 2 && band < bands.length; bin++) {
            float hz = bin * (millihertz / 1000f) / fft.length;
            if (hz < BOUNDARIES[0]) continue;
            while (band < bands.length && hz >= BOUNDARIES[band + 1]) band++;
            if (band >= bands.length) break;
            int real = fft[2 * bin], imaginary = fft[2 * bin + 1];
            int power = real * real + imaginary * imaginary;
            if (power > 0) {
                float level = (float) (Math.log10(1 + power) / Math.log10(1 + 127 * 127));
                bands[band] = Math.min(1f, Math.max(bands[band], level));
            }
        }
    }

    private void releaseCapture() {
        Visualizer old = capture;
        capture = null;
        if (old != null) {
            try { old.release(); } catch (RuntimeException unavailable) { /* Effect was already disconnected. */ }
        }
        Arrays.fill(bands, 0f);
    }

    void stop() {
        browsing = playing = false;
        session = 0;
        lastFrame = 0;
        releaseCapture();
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (!browsing || frameMs == 0) return;
        long now = SystemClock.uptimeMillis();
        boolean motion = themeSpeed > 0 && prefs.flag("animatedBrowser", false);
        boolean pulse = capture != null && themeSpeed > 0 && prefs.flag("musicPulse", false);
        float intensity = pulse ? (bands[0] + bands[1] + bands[2]) / 3f
                * Math.max(0, Math.min(100, prefs.number("pulseStrength", 50))) / 100f : 0f;
        if ((motion || pulse) && (palette != null || previous != null)) {
            float seconds = lastFrame == 0 ? 0 : Math.min(100, now - lastFrame) / 1000f;
            if (playing) phase += seconds * themeSpeed * 0.17
                    * Math.max(50, Math.min(200, prefs.number("browserBackgroundSpeed", 100))) / 100
                    * (intensity + (motion ? 1 : 0));
            float mix = Math.min(1f, (now - artChanged) / 500f);
            if (previous != null && mix < 1f) drawPalette(canvas, previous, (1f - mix) * (1f + intensity));
            else previous = null;
            if (palette != null) drawPalette(canvas, palette, mix * (1f + intensity));
            if (playing && motion && palette != null || mix < 1f) postInvalidateDelayed(frameMs);
        }
        lastFrame = now;
        if (capture != null && prefs.flag("browserSpectrum", false)) drawBands(canvas);
    }

    private void drawPalette(Canvas canvas, Palette colours, float opacity) {
        float w = getWidth(), h = getHeight();
        brush.setAlpha(Math.round(52 * Math.min(1.4f, opacity)));
        glow(canvas, colours.first, w * (0.28f + (float) Math.sin(phase) * 0.15f), h * 0.25f, w * 0.73f);
        glow(canvas, colours.second, w * (0.76f + (float) Math.cos(phase * 0.83) * 0.15f), h * 0.77f, w * 0.58f);
    }

    private void glow(Canvas canvas, RadialGradient gradient, float x, float y, float radius) {
        matrix.setScale(radius, radius);
        matrix.postTranslate(x, y);
        gradient.setLocalMatrix(matrix);
        brush.setShader(gradient);
        canvas.drawRect(0, 0, getWidth(), getHeight(), brush);
        brush.setShader(null);
    }

    private void drawBands(Canvas canvas) {
        float width = getWidth() / (float) bands.length;
        float max = getHeight() * 0.18f;
        brush.setColor(accent);
        brush.setAlpha(82);
        for (int i = 0; i < bands.length; i++) if (bands[i] > 0.01f) {
            float left = i * width + width * 0.11f;
            canvas.drawRect(left, getHeight() - max * bands[i], left + width * 0.78f, getHeight(), brush);
        }
    }

    private static final class Palette {
        final RadialGradient first, second;
        Palette(int first, int second) {
            this.first = new RadialGradient(0, 0, 1, first, first & 0x00ffffff, Shader.TileMode.CLAMP);
            this.second = new RadialGradient(0, 0, 1, second, second & 0x00ffffff, Shader.TileMode.CLAMP);
        }
    }
}
