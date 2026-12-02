package it.successoplayer.app;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Pure Java season routing and stable deduplication (no Android dependencies). */
final class CentoArchive {
    private CentoArchive() {}

    static String seasonJsonUrl(String base, String program, int year) {
        return base + "/programmi/" + program + "/puntate/puntate-" + year + ".json";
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
