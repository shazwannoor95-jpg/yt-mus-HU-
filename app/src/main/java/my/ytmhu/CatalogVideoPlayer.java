// SPDX-License-Identifier: GPL-3.0-only
package my.ytmhu;

import android.content.Context;
import android.graphics.Color;
import android.os.SystemClock;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Foreground-only host for the provider's official embedded player. */
final class CatalogVideoPlayer extends WebView {
    interface Listener {
        void updated();
        void ended();
        void unavailable(String message);
    }

    private final Listener listener;
    private final long deadline = SystemClock.uptimeMillis() + 20_000;
    private boolean disposed;
    private boolean ready;
    private boolean blocked;
    private int state = -1;
    private int position;
    private int duration;
    private final Runnable poll = () -> evaluateJavascript(
            "typeof videoStatus === 'function' ? videoStatus() : null", this::receive);

    CatalogVideoPlayer(Context context, String videoId, int startMillis, boolean play, Listener listener)
            throws IOException {
        super(context);
        this.listener = listener;
        String origin = "https://" + context.getPackageName();
        String html = page(context, videoId, origin, startMillis, play);
        setBackgroundColor(Color.BLACK);
        WebSettings settings = getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setMediaPlaybackRequiresUserGesture(false);
        setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return request.isForMainFrame() || !"https".equals(request.getUrl().getScheme());
            }

            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                if (!disposed) listener.unavailable("The embedded video player stopped.");
                return true;
            }
        });
        loadDataWithBaseURL(origin + "/", html, "text/html", "UTF-8", null);
        postDelayed(poll, 250);
    }

    private static String page(Context context, String videoId, String origin, int startMillis, boolean play)
            throws IOException {
        if (!videoId.matches("[A-Za-z0-9_-]{11}")) throw new IOException("Invalid video ID");
        StringBuilder html = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                context.getAssets().open("catalog-video.html"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) html.append(line).append('\n');
        }
        return html.toString().replace("__VIDEO_ID__", videoId).replace("__ORIGIN__", origin)
                .replace("__START_SECONDS__", Integer.toString(Math.max(0, startMillis) / 1000))
                .replace("__PLAY_NOW__", Boolean.toString(play));
    }

    boolean ready() { return ready; }
    boolean playing() { return state == 1; }
    boolean hasPlaybackState() { return state == 0 || state == 1 || state == 2 || state == 3; }
    boolean buffering() { return !ready || state == 3; }
    boolean blocked() { return blocked && !playing(); }
    int position() { return position; }
    int duration() { return duration; }

    void playVideo() { command("player.playVideo()"); }
    void toggleVideo() { command(playing() ? "player.pauseVideo()" : "player.playVideo()"); }
    void seekVideo(int millis) { command("player.seekTo(" + Math.max(0, millis) / 1000.0 + ",true)"); }

    private void command(String code) {
        if (ready && !disposed) evaluateJavascript(code, null);
    }

    private void receive(String value) {
        if (disposed) return;
        int previous = state;
        try {
            JSONArray status = new JSONArray(value == null ? "[]" : value);
            int error = status.optInt(1);
            if (error != 0) {
                listener.unavailable("YouTube could not play the embedded video (" + error + ").");
                return;
            }
            ready = status.optBoolean(0);
            blocked = status.optBoolean(2);
            state = status.optInt(3, -1);
            position = milliseconds(status.optDouble(4, 0));
            duration = milliseconds(status.optDouble(5, 0));
        } catch (JSONException pending) {
            // The initial document may still be loading.
        }
        if (!ready && SystemClock.uptimeMillis() >= deadline) {
            listener.unavailable("The embedded video player did not load.");
            return;
        }
        if (state == 0 && previous != 0) listener.ended();
        else listener.updated();
        if (!disposed) postDelayed(poll, 500);
    }

    private static int milliseconds(double value) {
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0, value * 1000));
    }

    void dispose() {
        disposed = true;
        removeCallbacks(poll);
        stopLoading();
        destroy();
    }
}
