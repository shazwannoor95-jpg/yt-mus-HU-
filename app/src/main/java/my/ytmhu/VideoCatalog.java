// SPDX-License-Identifier: GPL-3.0-only
package my.ytmhu;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

import static my.ytmhu.MusicApi.child;
import static my.ytmhu.MusicApi.item;

final class VideoCatalog {
    static final String OFFICIAL = "MUSIC_VIDEO_TYPE_OMV";

    private VideoCatalog() {}

    static boolean hasVideo(String type) {
        return OFFICIAL.equals(type) || "MUSIC_VIDEO_TYPE_UGC".equals(type)
                || "MUSIC_VIDEO_TYPE_OFFICIAL_SOURCE_MUSIC".equals(type);
    }

    static String typeFor(String videoId, JSONObject... navigation) {
        for (JSONObject endpoint : navigation) {
            JSONObject watch = child(endpoint, "watchEndpoint");
            if (!videoId.equals(watch.optString("videoId"))) continue;
            JSONObject config = child(child(watch, "watchEndpointMusicSupportedConfigs"), "watchEndpointMusicConfig");
            String type = config.optString("musicVideoType");
            if (hasVideo(type)) return type;
        }
        return "";
    }

    static JSONObject overlayNavigation(JSONObject row) {
        JSONObject overlay = child(child(row, "overlay"), "musicItemThumbnailOverlayRenderer");
        JSONObject play = child(child(overlay, "content"), "musicPlayButtonRenderer");
        return child(play, "playNavigationEndpoint");
    }

    static int durationSeconds(JSONArray runs) {
        for (int i = 0; i < runs.length(); i++) {
            String value = item(runs, i).optString("text").trim();
            if (!value.matches("(?:[0-9]{1,2}:)?[0-9]{1,2}:[0-5][0-9]")) continue;
            int seconds = 0;
            for (String part : value.split(":")) seconds = seconds * 60 + Integer.parseInt(part);
            return seconds;
        }
        return 0;
    }

    static String matchingId(MusicApi.Track song, int songSeconds, List<MusicApi.Track> hits, boolean hideExplicit) {
        if (songSeconds <= 0 || song.artists.isEmpty()) return "";
        String title = titleKey(song.title);
        if (title.isEmpty()) return "";
        String found = "";
        for (int i = 0; i < Math.min(5, hits.size()); i++) {
            MusicApi.Track hit = hits.get(i);
            if (!OFFICIAL.equals(hit.videoType) || !hit.id.matches("[A-Za-z0-9_-]{11}") || song.id.equals(hit.id)
                    || hideExplicit && hit.explicit || hit.videoSeconds <= 0
                    || Math.abs((long) hit.videoSeconds - songSeconds) > Math.max(30, songSeconds / 5)
                    || !title.equals(titleKey(hit.title)) || hit.artists.isEmpty()
                    || !hit.artists.stream().allMatch(credit -> song.artists.stream().anyMatch(
                            artist -> !artist.browseId.isEmpty() && artist.browseId.equals(credit.browseId)))) continue;
            if (!found.isEmpty() && !found.equals(hit.id)) return "";
            found = hit.id;
        }
        return found;
    }

    private static String titleKey(String title) {
        return Normalizer.normalize(title, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).trim()
                .replaceFirst("\\s*[\\[(]official (?:music )?video[\\])]\\s*$", "")
                .replaceAll("\\s+", " ").trim();
    }
}
