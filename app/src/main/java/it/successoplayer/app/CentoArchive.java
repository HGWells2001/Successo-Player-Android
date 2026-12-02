package it.successoplayer.app;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Pure Java season routing and stable deduplication (no Android dependencies). */
final class CentoArchive {
    private CentoArchive() {}

    static String seasonJsonUrl(String base, String program, int year) {
        String slug = RadioProgram.CENTO.equals(program) ? "puntate-" + year : String.valueOf(year);
        return base + "/programmi/" + program + "/puntate/" + slug + ".json";
    }

    static String matchSeasonPath(String weblink, String pathId, String program, int year) {
        if (weblink == null || pathId == null || pathId.trim().isEmpty()) return "";
        String link = weblink.toLowerCase(java.util.Locale.ROOT).replaceFirst("[?#].*$", "");
        String suffix = "/puntate/" + (RadioProgram.CENTO.equals(program)
                ? "puntate-" + year : String.valueOf(year));
        if (link.endsWith("/")) link = link.substring(0, link.length() - 1);
        // The filter's web URL selects the year; path_id is opaque and must
        // not be derived from the human-readable URL.
        if (link.endsWith(".html") || link.endsWith(".json"))
            link = link.substring(0, link.length() - 5);
        if (link.endsWith(suffix)
                && (link.contains("/programmi/" + program + "/") || link.equals(suffix))) {
            return pathId.trim();
        }
        return "";
    }

    static boolean hasYear(List<Episode> episodes, int year) {
        String prefix = year + "-";
        for (Episode e : episodes) {
            if (e.dateIso != null && e.dateIso.startsWith(prefix)) return true;
            if (e.webUrl != null && e.webUrl.contains("/audio/" + year + "/")) return true;
        }
        return false;
    }

    static List<Episode> merge(List<Episode> first, List<Episode> second) {
        Map<String, Episode> byId = new LinkedHashMap<>();
        for (Episode e : first) byId.putIfAbsent(e.id, e);
        for (Episode e : second) byId.putIfAbsent(e.id, e);
        List<Episode> result = new ArrayList<>(byId.values());
        result.sort((a, b) -> {
            String da = a.dateIso == null ? "" : a.dateIso;
            String db = b.dateIso == null ? "" : b.dateIso;
            int byDate = db.compareTo(da);
            return byDate != 0 ? byDate : Integer.compare(b.episodeNumber, a.episodeNumber);
        });
        return result;
    }
}
