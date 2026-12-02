package it.successoplayer.app;

import android.content.Context;
import android.text.Html;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class RaiClient {
    public static final String BASE = "https://www.raiplaysound.it";
    public static final String PROGRAM = RadioProgram.SUCCESSO;
    public static final String PROGRAM_JSON = BASE + "/programmi/" + PROGRAM + ".json";
    public static final String PROGRAM_WEB = BASE + "/programmi/" + PROGRAM;

    private static final Pattern CDN_PATTERN = Pattern.compile("ostr(\\d+)/(.+?mp\\d)(?=$|[/?#])", Pattern.CASE_INSENSITIVE);
    private static final int TIMEOUT = 30000;

    private RaiClient() {}

    public static final class Catalog {
        public final String title;
        public final List<Episode> episodes;
        public final String warning;
        Catalog(String title, List<Episode> episodes) {
            this(title, episodes, "");
        }
        Catalog(String title, List<Episode> episodes, String warning) {
            this.title = title;
            this.episodes = episodes;
            this.warning = warning;
        }
    }

    public static Catalog loadCatalog() throws Exception {
        return loadCatalog(PROGRAM);
    }

    public static Catalog loadCatalog(String requestedProgram) throws Exception {
        String program = RadioProgram.normalize(requestedProgram);
        JSONObject root = getJson(BASE + "/programmi/" + program + ".json");
        String programTitle = root.optJSONObject("podcast_info") != null
                ? root.optJSONObject("podcast_info").optString("title", RadioProgram.title(program))
                : RadioProgram.title(program);

        List<JSONObject> raw = readCatalogCards(root);
        List<Episode> result = parseCatalogCards(raw, program);
        String warning = "";
        int[] years = RadioProgram.years(program);
        List<String> missingYears = new ArrayList<>();
        for (int year : years) {
            // Read every older archive separately, even if the root contains
            // some episodes of that year. The root normally covers the latest year.
            if (year == years[0] && CentoArchive.hasYear(result, year)) continue;
            try {
                String discoveredPath = findSeasonPath(root, program, year);
                List<Episode> season = loadSeason(program, year, discoveredPath);
                result = CentoArchive.merge(result, season);
            } catch (Exception e) {
                if (e instanceof InterruptedException) throw e;
                missingYears.add(String.valueOf(year));
            }
        }
        if (!missingYears.isEmpty()) {
            warning = "Annate non recuperate: " + String.join(", ", missingYears)
                    + " · Tocca " + RadioProgram.tabTitle(program) + " per riprovare";
        }
        if (result.isEmpty()) throw new IllegalStateException("Nessuna puntata ricevuta dalla Rai.");
        // Preserve the original descending date/episode ordering for both archives.
        result = CentoArchive.merge(result, Collections.emptyList());
        return new Catalog(programTitle, result, warning);
    }

    private static List<Episode> loadSeason(String program, int year, String discoveredPath)
            throws Exception {
        // Prefer the actual filter target. The public route is a fallback,
        // never the only source used when the catalog advertises a path_id.
        java.util.Set<String> candidates = new java.util.LinkedHashSet<>();
        if (!discoveredPath.isEmpty()) candidates.add(absoluteUrl(discoveredPath));
        candidates.add(CentoArchive.seasonJsonUrl(BASE, program, year));
        Exception last = null;
        for (String seasonPath : candidates) {
            try {
                List<Episode> season = parseCatalogCards(
                        readCatalogCards(getJson(seasonPath)), program);
                if (CentoArchive.hasYear(season, year)) return season;
                last = new IllegalStateException("Annata non restituita dal server: " + year);
            } catch (Exception e) {
                if (e instanceof InterruptedException) throw e;
                last = e;
            }
        }
        throw new IllegalStateException("Archivio annuale non raggiungibile: " + year, last);
    }

    private static String findSeasonPath(JSONObject root, String program, int year) {
        // Catalogs may nest filters under block or within filter groups.
        // Traverse containers rather than depending on one fixed JSON shape.
        return findSeasonPathIn(root, program, year, 0);
    }

    private static String findSeasonPathIn(Object node, String program, int year, int depth) {
        if (node == null || depth > 12) return "";
        if (node instanceof JSONObject) {
            JSONObject filter = (JSONObject) node;
            String path = CentoArchive.matchSeasonPath(
                    filter.optString("weblink", ""), filter.optString("path_id", ""), program, year);
            if (!path.isEmpty()) return path;
            java.util.Iterator<String> keys = filter.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                // Do not scan hundreds of episode cards for a season filter.
                if ("cards".equals(key) || "episodes".equals(key)) continue;
                String found = findSeasonPathIn(filter.opt(key), program, year, depth + 1);
                if (!found.isEmpty()) return found;
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                String found = findSeasonPathIn(array.opt(i), program, year, depth + 1);
                if (!found.isEmpty()) return found;
            }
        }
        return "";
    }

    private static JSONArray catalogCards(JSONObject root) {
        // Secondary season JSON frequently has cards at the document root.
        JSONArray cards = root.optJSONArray("cards");
        if (cards != null) return cards;
        JSONObject block = root.optJSONObject("block");
        return block == null ? null : block.optJSONArray("cards");
    }

    private static List<JSONObject> readCatalogCards(JSONObject root) throws Exception {
        JSONObject block = root.optJSONObject("block");
        List<JSONObject> raw = new ArrayList<>();
        String type = block == null ? root.optString("content_type", "")
                : block.optString("content_type", "");
        JSONArray cards = catalogCards(root);
        if (cards == null) throw new IllegalStateException("Catalogo delle puntate non riconosciuto.");

        if ("playlist".equalsIgnoreCase(type) && cards != null) {
            for (int i = 0; i < cards.length(); i++) {
                JSONObject p = cards.optJSONObject(i);
                if (p == null) continue;
                String path = p.optString("path_id", "");
                if (path.isEmpty()) continue;
                JSONObject playlist = getJson(absoluteUrl(path));
                JSONArray eps = catalogCards(playlist);
                if (eps != null) {
                    for (int j = 0; j < eps.length(); j++) {
                        JSONObject ep = eps.optJSONObject(j);
                        if (ep != null) raw.add(ep);
                    }
                }
                Thread.sleep(90);
            }
        } else if (cards != null) {
            for (int i = 0; i < cards.length(); i++) {
                JSONObject ep = cards.optJSONObject(i);
                if (ep != null) raw.add(ep);
            }
        }
        return raw;
    }

    private static List<Episode> parseCatalogCards(List<JSONObject> cards, String program) {
        List<Episode> result = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (JSONObject ep : cards) {
            Episode parsed = parseEpisode(ep, program);
            if (parsed != null && seen.add(parsed.id)) result.add(parsed);
        }
        return result;
    }

    private static Episode parseEpisode(JSONObject ep, String program) {
        String id = ep.optString("uniquename", "");
        if (id.isEmpty()) return null;
        String title = ep.optString("episode_title", "");
        if (title.isEmpty()) title = ep.optString("title", "Puntata");
        String description = htmlToText(ep.optString("description", ""));
        String web = absoluteUrl(ep.optString("weblink", ""));
        if (web.isEmpty()) {
            String path = ep.optString("path_id", "");
            if (path.contains("/audio/") && path.endsWith(".json")) {
                web = absoluteUrl(path.substring(0, path.length() - 5) + ".html");
            }
        }

        JSONObject audio = ep.optJSONObject("audio");
        JSONObject downloadable = ep.optJSONObject("downloadable_audio");
        String audioUrl = audio != null ? absoluteUrl(audio.optString("url", "")) : "";
        String downloadUrl = downloadable != null ? absoluteUrl(downloadable.optString("url", "")) : "";
        long durationMs = audio != null ? parseDurationMs(audio.optString("duration", "")) : 0L;
        if (durationMs <= 0) durationMs = parseDurationMs(ep.optString("duration_small_format", ""));

        JSONObject track = ep.optJSONObject("track_info");
        String date = track != null ? track.optString("date", "") : "";
        if (date.isEmpty() && !RadioProgram.SUCCESSO.equals(program)) {
            Matcher broadcast = Pattern.compile("(?i)-del-(\\d{2})(\\d{2})(\\d{4})-").matcher(web);
            if (broadcast.find()) {
                date = broadcast.group(3) + "-" + broadcast.group(2) + "-" + broadcast.group(1);
            }
        }
        int number = 0;
        if (track != null) {
            try { number = Integer.parseInt(track.optString("episode_number", "0")); } catch (Exception ignored) {}
        }
        String display = formatDate(date);
        return new Episode(id, title, description, date, display, web, audioUrl, downloadUrl, durationMs, number, program);
    }

    public static String resolveAudioUrl(Episode ep) throws Exception {
        String candidate = !empty(ep.downloadUrl) ? ep.downloadUrl : ep.audioUrl;
        if (empty(candidate) && !RadioProgram.SUCCESSO.equals(ep.program)
                && ep.webUrl != null && ep.webUrl.startsWith(BASE + "/audio/")) {
            String detailPath = ep.webUrl.replaceFirst("\\.html(?:[?#].*)?$", ".json");
            if (!detailPath.equals(ep.webUrl)) {
                JSONObject detail = getJson(detailPath);
                JSONObject download = detail.optJSONObject("downloadable_audio");
                JSONObject audio = detail.optJSONObject("audio");
                candidate = download == null ? "" : absoluteUrl(download.optString("url", ""));
                if (empty(candidate) && audio != null) candidate = absoluteUrl(audio.optString("url", ""));
            }
        }
        if (empty(candidate)) throw new IllegalStateException("Nessun URL audio disponibile per questa puntata.");

        String redirected = followRedirects(candidate);
        String resolved = redirected;
        Matcher m = CDN_PATTERN.matcher(redirected);
        if (!redirected.matches("^https://creativemedia\\d*-rai-it\\.akamaized\\.net/.*") && m.find()) {
            String number = m.group(1);
            String file = m.group(2);
            resolved = "https://creativemedia" + number + "-rai-it.akamaized.net/" + file;
        }

        String mp3 = resolved.replaceFirst("(?i)mp4(?=($|[?#]))", "mp3");
        if (!mp3.equals(resolved) && testUrl(mp3)) resolved = mp3;
        if (testUrl(resolved)) return resolved;
        if (testUrl(redirected)) return redirected;
        throw new IllegalStateException("Il server Rai ha restituito un flusso audio non raggiungibile.");
    }

    public static File downloadToInternalCache(Context context, Episode ep, String resolvedUrl) throws Exception {
        File dir = new File(context.getCacheDir(), "audio");
        if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("Impossibile creare la cache audio.");
        String ext = extensionFor(resolvedUrl, "");
        File out = new File(dir, safeName(ep.id) + ext);
        if (out.isFile() && out.length() > 65536) return out;
        File tmp = new File(out.getAbsolutePath() + ".part");
        if (tmp.exists()) tmp.delete();

        HttpURLConnection c = open(resolvedUrl, "GET", true);
        int code = c.getResponseCode();
        if (code < 200 || code >= 300) {
            c.disconnect();
            throw new IllegalStateException("Download cache fallito: HTTP " + code);
        }
        String type = c.getContentType() != null ? c.getContentType() : "";
        String finalUrl = c.getURL().toString();
        ext = extensionFor(finalUrl, type);
        out = new File(dir, safeName(ep.id) + ext);
        tmp = new File(out.getAbsolutePath() + ".part");

        try (InputStream in = new BufferedInputStream(c.getInputStream());
             BufferedOutputStream fos = new BufferedOutputStream(new FileOutputStream(tmp))) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) >= 0) fos.write(buf, 0, n);
        } finally {
            c.disconnect();
        }
        if (tmp.length() < 65536) {
            tmp.delete();
            throw new IllegalStateException("Il file audio ricevuto è incompleto.");
        }
        if (out.exists()) out.delete();
        if (!tmp.renameTo(out)) throw new IllegalStateException("Impossibile finalizzare la cache audio.");
        return out;
    }

    public static String extensionFor(String url, String mime) {
        String u = url == null ? "" : url.toLowerCase(Locale.ROOT);
        String m = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
        if (m.contains("mpeg") || m.contains("mp3") || u.matches(".*\\.mp3(?:$|[?#]).*") || u.matches(".*mp3(?:$|[?#]).*")) return ".mp3";
        if (m.contains("mp4") || m.contains("m4a") || u.matches(".*\\.(mp4|m4a)(?:$|[?#]).*")) return ".m4a";
        if (m.contains("aac") || u.matches(".*\\.aac(?:$|[?#]).*")) return ".aac";
        return ".mp3";
    }

    private static JSONObject getJson(String url) throws Exception {
        HttpURLConnection c = open(url, "GET", true);
        int code = c.getResponseCode();
        if (code != 200) {
            c.disconnect();
            throw new IllegalStateException("Errore catalogo: HTTP " + code);
        }
        StringBuilder sb = new StringBuilder();
        try (java.io.Reader in = new java.io.InputStreamReader(
                new BufferedInputStream(c.getInputStream()), java.nio.charset.StandardCharsets.UTF_8)) {
            char[] buf = new char[16384];
            int n;
            while ((n = in.read(buf)) >= 0) sb.append(buf, 0, n);
        } finally {
            c.disconnect();
        }
        return new JSONObject(sb.toString());
    }

    private static String followRedirects(String url) throws Exception {
        HttpURLConnection c = open(url, "GET", true);
        c.setRequestProperty("Range", "bytes=0-0");
        int code = c.getResponseCode();
        if (code < 200 || code >= 400) {
            c.disconnect();
            throw new IllegalStateException("Audio Rai non raggiungibile: HTTP " + code);
        }
        String finalUrl = c.getURL().toString();
        c.disconnect();
        return finalUrl;
    }

    private static boolean testUrl(String url) {
        try {
            HttpURLConnection c = open(url, "HEAD", true);
            int code = c.getResponseCode();
            c.disconnect();
            if (code >= 200 && code < 400) return true;
        } catch (Exception ignored) {}
        try {
            HttpURLConnection c = open(url, "GET", true);
            c.setRequestProperty("Range", "bytes=0-0");
            int code = c.getResponseCode();
            c.disconnect();
            return code >= 200 && code < 400;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static HttpURLConnection open(String url, String method, boolean redirects) throws Exception {
        URL u = URI.create(absoluteUrl(url)).toURL();
        HttpURLConnection c = (HttpURLConnection) u.openConnection();
        c.setConnectTimeout(TIMEOUT);
        c.setReadTimeout(TIMEOUT);
        c.setInstanceFollowRedirects(redirects);
        c.setRequestMethod(method);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) SuccessoPlayer/1.0");
        c.setRequestProperty("Accept", "*/*");
        return c;
    }

    public static String absoluteUrl(String u) {
        if (u == null) return "";
        u = u.trim().replace("&amp;", "&");
        if (u.isEmpty()) return "";
        if (u.startsWith("http://") || u.startsWith("https://")) return u;
        if (u.startsWith("//")) return "https:" + u;
        if (u.startsWith("/")) return BASE + u;
        return BASE + "/" + u;
    }

    private static boolean empty(String s) { return s == null || s.trim().isEmpty(); }

    public static String safeName(String s) {
        String v = s == null ? "audio" : s.replaceAll("[\\\\/:*?\"<>|]", "_").replaceAll("\\s+", " ").trim();
        if (v.length() > 120) v = v.substring(0, 120).trim();
        return v.isEmpty() ? "audio" : v;
    }

    private static String htmlToText(String s) {
        if (s == null || s.isEmpty()) return "";
        return Html.fromHtml(s, Html.FROM_HTML_MODE_LEGACY).toString().trim();
    }

    private static long parseDurationMs(String s) {
        if (s == null || s.trim().isEmpty()) return 0;
        try {
            String[] p = s.trim().split(":");
            long sec;
            if (p.length == 3) sec = Long.parseLong(p[0]) * 3600 + Long.parseLong(p[1]) * 60 + Long.parseLong(p[2]);
            else if (p.length == 2) sec = Long.parseLong(p[0]) * 60 + Long.parseLong(p[1]);
            else return 0;
            return sec * 1000;
        } catch (Exception e) { return 0; }
    }

    private static String formatDate(String iso) {
        if (iso == null || iso.length() < 10) return iso == null ? "" : iso;
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.ITALY).parse(iso.substring(0, 10));
            return new SimpleDateFormat("dd/MM/yyyy", Locale.ITALY).format(d);
        } catch (Exception e) { return iso; }
    }
}
