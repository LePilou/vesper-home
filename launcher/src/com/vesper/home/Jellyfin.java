package com.vesper.home;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Fork Pilou: a small Jellyfin client, so a TMDB title's page can play it in Wholphin.
 *
 * <ul>
 * <li>Sign-in: the server's address, then Quick Connect (a code to approve in Jellyfin) or a username and password.
 * Kept: the token, the user's id and name, the server's id. Never kept: the password. Never logged: the token.</li>
 * <li>Index: every film and series of the user's library, by TMDB id ({@code m123} / {@code t123} → Jellyfin item id),
 * in memory and in a small file, refreshed at start when older than an hour, and on demand.</li>
 * <li>Launch: a film plays in Wholphin (its PLAYBACK action, by item id); a series plays its next episode (NextUp), else
 * its page opens in Wholphin (VIEW). Not in the library, or not signed in: Wholphin's search, as before.</li>
 * </ul>
 * Anything that fails (an older server, a route that's gone, no network) quietly falls back: no crash, no badge.
 * The parsing and the choices are plain Java, for the host checks.
 */
final class Jellyfin {
    private Jellyfin() {}

    static final String P_URL = "jf_url";
    static final String P_TOKEN = "jf_token";
    static final String P_USER_ID = "jf_user_id";
    static final String P_USER = "jf_user";
    static final String P_SERVER_ID = "jf_server_id";
    /** This TV's own id for Jellyfin (its sessions list shows it): never in a backup. */
    static final String P_DEVICE = "jf_device";

    static final String CLIENT = "Vesper";
    static final String INDEX_FILE = "jellyfin_index.tsv";
    static final long STALE_MS = 60L * 60_000L;
    static final int PAGE = 500;
    private static final int MAX_PAGES = 200;
    private static final String WHOLPHIN_MAIN = U.WHOLPHIN + ".MainActivity";
    static final String ACTION_PLAYBACK = U.WHOLPHIN + ".PLAYBACK";

    /** What a title's Open does in Wholphin. */
    static final int SEARCH = 0, PLAY = 1, VIEW = 2;

    // ------------------------------------------------------------------ plain Java (host checks)

    /**
     * A server address as typed: blank stays blank; http:// is added when there's no scheme (a home server usually has
     * no certificate); trailing slashes and Jellyfin's web page path (/web, /web/index.html, #…) go. Null when it isn't
     * an address (spaces, another scheme, nothing after the scheme).
     */
    static String normalizeUrl(String raw) {
        if (raw == null) return "";
        String v = raw.trim();
        if (v.isEmpty()) return "";
        int hash = v.indexOf('#');
        if (hash >= 0) v = v.substring(0, hash);
        int q = v.indexOf('?');
        if (q >= 0) v = v.substring(0, q);
        if (v.matches(".*\\s.*")) return null;
        String low = v.toLowerCase(Locale.ROOT);
        if (!low.startsWith("http://") && !low.startsWith("https://")) {
            if (v.contains("://")) return null;
            v = "http://" + v;
            low = "http://" + low;
        }
        int scheme = v.indexOf("://") + 3;
        String host = v.substring(scheme);
        if (host.isEmpty() || host.charAt(0) == '/' || host.charAt(0) == ':') return null;
        v = v.replaceAll("/+$", "");
        low = v.toLowerCase(Locale.ROOT);
        if (low.endsWith("/web/index.html")) v = v.substring(0, v.length() - "/web/index.html".length());
        else if (low.endsWith("/web")) v = v.substring(0, v.length() - "/web".length());
        return v.replaceAll("/+$", "");
    }

    /** One value of the Authorization header: no quote or comma can end it early. */
    static String headerValue(String s) {
        if (s == null) return "";
        return s.replace("\"", "").replace(",", " ").replace("\n", " ").replace("\r", " ").trim();
    }

    /** Jellyfin's Authorization header; no Token part before sign-in. */
    static String authHeader(String device, String deviceId, String version, String token) {
        StringBuilder b = new StringBuilder("MediaBrowser Client=\"").append(CLIENT).append("\", Device=\"")
                .append(headerValue(device)).append("\", DeviceId=\"").append(headerValue(deviceId))
                .append("\", Version=\"").append(headerValue(version)).append('"');
        if (!empty(token)) b.append(", Token=\"").append(headerValue(token)).append('"');
        return b.toString();
    }

    /** An id as a dashed UUID (Wholphin reads UUIDs); Jellyfin writes them as 32 hex digits. Null when it's neither. */
    static String dashed(String id) {
        if (id == null) return null;
        String h = id.trim().replace("-", "").toLowerCase(Locale.ROOT);
        if (!h.matches("[0-9a-f]{32}")) return null;
        return h.substring(0, 8) + "-" + h.substring(8, 12) + "-" + h.substring(12, 16) + "-" + h.substring(16, 20) + "-" + h.substring(20);
    }

    static boolean isSeries(String type) {
        return "series".equals(type) || "tv".equals(type) || "Series".equals(type);
    }

    /** The index's key for a TMDB title ("m603" a film, "t1399" a series); null without an id. */
    static String key(String type, long tmdbId) {
        if (tmdbId <= 0) return null;
        return (isSeries(type) ? "t" : "m") + tmdbId;
    }

    /** The index's key for an IMDb id (only for titles Jellyfin knows without a TMDB id). */
    static String imdbKey(String imdb) {
        if (imdb == null) return null;
        String v = imdb.trim();
        return v.matches("tt\\d{1,10}") ? "i" + v : null;
    }

    /** The item id for a title, from an index; null when it isn't there. */
    static String find(Map<String, String> index, String type, long tmdbId, String imdb) {
        if (index == null || index.isEmpty()) return null;
        String k = key(type, tmdbId);
        String id = k == null ? null : index.get(k);
        if (id == null) {
            String ik = imdbKey(imdb);
            if (ik != null) id = index.get(ik);
        }
        return id;
    }

    /** What Open does: a film plays; a series plays its next episode, else its page opens; not found: the search. */
    static final class Launch {
        final int kind;
        final String itemId;
        final long positionMs;

        Launch(int kind, String itemId, long positionMs) {
            this.kind = kind;
            this.itemId = itemId;
            this.positionMs = positionMs;
        }
    }

    static Launch decide(String itemId, boolean series, String nextUpId, long positionMs) {
        if (empty(itemId)) return new Launch(SEARCH, null, 0);
        if (!series) return new Launch(PLAY, itemId, Math.max(0, positionMs));
        if (!empty(nextUpId)) return new Launch(PLAY, nextUpId, Math.max(0, positionMs));
        return new Launch(VIEW, itemId, 0);
    }

    /** The same as a wholphin:// link (Wholphin's other way in): play or view, with the ids it reads. */
    static String link(Launch l, String serverId, String userId) {
        if (l == null || l.kind == SEARCH) return null;
        String id = dashed(l.itemId);
        if (id == null) return null;
        StringBuilder b = new StringBuilder("wholphin://").append(l.kind == PLAY ? "play" : "view").append("?itemId=").append(id);
        String s = dashed(serverId), u = dashed(userId);
        if (s != null && u != null) b.append("&serverId=").append(s).append("&userId=").append(u);
        if (l.kind == PLAY && l.positionMs > 0) b.append("&position=").append(l.positionMs);
        return b.toString();
    }

    /** Jellyfin's ticks (100 ns) in milliseconds. */
    static long ticksToMs(Object ticks) {
        return ticks instanceof Number ? Math.max(0, ((Number) ticks).longValue() / 10_000L) : 0;
    }

    /**
     * Reads one page of /Items into {@code into}: TMDB id → item id for each film and series ("Movie", "Series"), the
     * IMDb id when there's no TMDB id. Returns {items on the page, TotalRecordCount}; null when it isn't such a page.
     */
    static int[] readItemsPage(String json, Map<String, String> into) {
        Object root;
        try {
            root = Json.parse(json);
        } catch (Exception e) {
            return null;
        }
        if (!(root instanceof Map)) return null;
        Map<?, ?> page = (Map<?, ?>) root;
        Object items = page.get("Items");
        if (!(items instanceof List)) return null;
        List<?> list = (List<?>) items;
        for (Object o : list) {
            if (!(o instanceof Map)) continue;
            Map<?, ?> it = (Map<?, ?>) o;
            String id = str(it.get("Id")), type = str(it.get("Type"));
            if (id == null || id.isEmpty() || id.length() > 64) continue;
            boolean series = "Series".equals(type);
            if (!series && !"Movie".equals(type)) continue;
            Map<?, ?> ids = it.get("ProviderIds") instanceof Map ? (Map<?, ?>) it.get("ProviderIds") : null;
            if (ids == null) continue;
            long tmdb = tmdbId(provider(ids, "Tmdb"));
            String k = key(series ? "series" : "movie", tmdb);
            if (k != null) {
                if (!into.containsKey(k)) into.put(k, id);
            } else {
                String ik = imdbKey(provider(ids, "Imdb"));
                if (ik != null && !into.containsKey(ik)) into.put(ik, id);
            }
        }
        Object total = page.get("TotalRecordCount");
        return new int[] {list.size(), total instanceof Number ? ((Number) total).intValue() : -1};
    }

    /** A provider id, whatever its letters' case ("Tmdb", "TMDB"). */
    private static String provider(Map<?, ?> ids, String name) {
        for (Map.Entry<?, ?> e : ids.entrySet()) {
            if (e.getKey() instanceof String && name.equalsIgnoreCase((String) e.getKey())) return str(e.getValue());
        }
        return null;
    }

    static long tmdbId(String v) {
        if (v == null) return 0;
        v = v.trim();
        if (!v.matches("\\d{1,10}")) return 0;
        try {
            return Long.parseLong(v);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** A signed-in session, from Jellyfin's AuthenticationResult. */
    static final class Session {
        final String token, userId, userName, serverId;

        Session(String token, String userId, String userName, String serverId) {
            this.token = token;
            this.userId = userId;
            this.userName = userName;
            this.serverId = serverId;
        }
    }

    static Session readAuth(String json) {
        try {
            Object root = Json.parse(json);
            if (!(root instanceof Map)) return null;
            Map<?, ?> r = (Map<?, ?>) root;
            String token = str(r.get("AccessToken"));
            Map<?, ?> user = r.get("User") instanceof Map ? (Map<?, ?>) r.get("User") : null;
            if (empty(token) || user == null) return null;
            String uid = str(user.get("Id"));
            if (empty(uid)) return null;
            String sid = str(r.get("ServerId"));
            if (empty(sid)) sid = str(user.get("ServerId"));
            String name = str(user.get("Name"));
            return new Session(token, uid, name == null ? "" : name, sid == null ? "" : sid);
        } catch (Exception e) {
            return null;
        }
    }

    /** Quick Connect's answer: {secret, code, "1" when approved}; null when it isn't one. */
    static String[] readQuickConnect(String json) {
        try {
            Object root = Json.parse(json);
            if (!(root instanceof Map)) return null;
            Map<?, ?> r = (Map<?, ?>) root;
            String secret = str(r.get("Secret"));
            if (empty(secret)) return null;
            String code = str(r.get("Code"));
            return new String[] {secret, code == null ? "" : code, Boolean.TRUE.equals(r.get("Authenticated")) ? "1" : ""};
        } catch (Exception e) {
            return null;
        }
    }

    /** The first item of a list answer (NextUp): {id, position in ms}; null when the list is empty. */
    static String[] readFirstItem(String json) {
        try {
            Object root = Json.parse(json);
            if (!(root instanceof Map)) return null;
            Object items = ((Map<?, ?>) root).get("Items");
            if (!(items instanceof List) || ((List<?>) items).isEmpty()) return null;
            Object first = ((List<?>) items).get(0);
            if (!(first instanceof Map)) return null;
            String id = str(((Map<?, ?>) first).get("Id"));
            if (empty(id)) return null;
            return new String[] {id, String.valueOf(position((Map<?, ?>) first))};
        } catch (Exception e) {
            return null;
        }
    }

    /** Where an item was left, in ms (UserData.PlaybackPositionTicks), from an item's own answer. */
    static long readPosition(String json) {
        try {
            Object root = Json.parse(json);
            return root instanceof Map ? position((Map<?, ?>) root) : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    private static long position(Map<?, ?> item) {
        Object ud = item.get("UserData");
        return ud instanceof Map ? ticksToMs(((Map<?, ?>) ud).get("PlaybackPositionTicks")) : 0;
    }

    /** The server's name, from /System/Info/Public; null when it isn't Jellyfin's answer. */
    static String readServerName(String json) {
        try {
            Object root = Json.parse(json);
            if (!(root instanceof Map)) return null;
            Map<?, ?> r = (Map<?, ?>) root;
            if (r.get("Id") == null && r.get("Version") == null) return null;
            String n = str(r.get("ServerName"));
            return n == null ? "" : n;
        } catch (Exception e) {
            return null;
        }
    }

    static String jsonString(String s) {
        StringBuilder b = new StringBuilder("\"");
        if (s != null) for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '"' || ch == '\\') b.append('\\').append(ch);
            else if (ch < 0x20) b.append(String.format(Locale.ROOT, "\\u%04x", (int) ch));
            else b.append(ch);
        }
        return b.append('"').toString();
    }

    /** The index file: a header line (format, when, whose), then one "key TAB id" per title. */
    static String writeIndex(Map<String, String> index, long at, String userId) {
        StringBuilder b = new StringBuilder("jfidx1\t").append(at).append('\t').append(userId == null ? "" : userId).append('\n');
        for (Map.Entry<String, String> e : index.entrySet()) b.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        return b.toString();
    }

    /** Reads an index file for this user: {when} into {@code at[0]}; null when it's another user's or not one. */
    static Map<String, String> readIndex(BufferedReader r, String userId, long[] at) throws java.io.IOException {
        String head = r.readLine();
        if (head == null) return null;
        String[] h = head.split("\t", -1);
        if (h.length < 3 || !"jfidx1".equals(h[0]) || !h[2].equals(userId == null ? "" : userId)) return null;
        try {
            at[0] = Long.parseLong(h[1]);
        } catch (NumberFormatException e) {
            return null;
        }
        Map<String, String> m = new HashMap<>();
        String line;
        while ((line = r.readLine()) != null) {
            int tab = line.indexOf('\t');
            if (tab > 1 && tab < line.length() - 1) m.put(line.substring(0, tab), line.substring(tab + 1));
        }
        return m;
    }

    // ------------------------------------------------------------------ fork Pilou (step 3): Home's Jellyfin rows

    /** Home's rows: "Next up" (/Shows/NextUp) and "Recently added" (/Items/Latest), at most this many cards each. */
    static final int ROW_MAX = 20;
    /** Read again when Home comes back and they're older than this. */
    static final long ROWS_STALE_MS = 5L * 60_000L;
    /** Each row on or off (per profile), under Settings → Spotlight & For you → Watchlist shelf. */
    static final String P_ROW_NEXT = "jf_row_next", P_ROW_LATEST = "jf_row_latest";
    /** The {@code pkg} of a Home card read from Jellyfin (not an app: it opens through {@link #start}). */
    static final String CARD_PKG = "jellyfin";

    /** One picture on the server: an item's id, the picture's kind (Primary, Thumb, Backdrop, Logo) and its tag. */
    static final class Pic {
        final String itemId, type, tag;

        Pic(String itemId, String type, String tag) {
            this.itemId = itemId;
            this.type = type;
            this.tag = tag;
        }
    }

    /** One card of a Jellyfin row: a film, a series (its page) or an episode (to play). */
    static final class Card {
        static final int MOVIE = 0, SERIES = 1, EPISODE = 2;
        int kind;
        String id, title, episodeName, seriesId, year;
        int season, episode;
        long tmdbId, positionMs, durationMs;
        Pic art, backdrop, logo;
    }

    /** Whether the rows are due to be read again (never read, older than {@link #ROWS_STALE_MS}, or the clock went back). */
    static boolean rowsDue(long at, long now) {
        return at <= 0 || now < at || now - at > ROWS_STALE_MS;
    }

    /** What OK on a card does: an episode or a film plays (from where it was left), a series opens its page. */
    static Launch action(Card k) {
        if (k == null || empty(k.id)) return new Launch(SEARCH, null, 0);
        if (k.kind == Card.SERIES) return new Launch(VIEW, k.id, 0);
        return new Launch(PLAY, k.id, Math.max(0, k.positionMs));
    }

    /** A picture's address, sized for where it's shown. No token: Jellyfin serves pictures without one. */
    static String imageUrl(String base, Pic p, int maxWidth) {
        if (p == null || empty(base) || empty(p.itemId) || empty(p.type)) return null;
        StringBuilder b = new StringBuilder(base).append("/Items/").append(enc(p.itemId)).append("/Images/").append(p.type)
                .append("?maxWidth=").append(Math.max(64, maxWidth)).append("&quality=90");
        if (!empty(p.tag)) b.append("&tag=").append(enc(p.tag));
        return b.toString();
    }

    /** The TMDB id the library index gives an item (a series "t…", a film "m…"), else 0. */
    static long tmdbOf(Map<String, String> index, String itemId, boolean series) {
        if (index == null || empty(itemId)) return 0;
        char want = series ? 't' : 'm';
        for (Map.Entry<String, String> e : index.entrySet()) {
            String k = e.getKey();
            if (k.length() > 1 && k.charAt(0) == want && itemId.equalsIgnoreCase(e.getValue())) return tmdbId(k.substring(1));
        }
        return 0;
    }

    /**
     * Reads /Shows/NextUp ({@code latest} false: each episode a card) or /Items/Latest ({@code latest} true: films, and
     * one card per series for its new episodes, grouped or not). At most {@link #ROW_MAX}, no repeats. A title without
     * a TMDB id of its own (a series known from an episode) gets the index's. Null when it isn't such an answer.
     */
    static List<Card> readCards(String json, boolean latest, Map<String, String> index) {
        Object root;
        try {
            root = Json.parse(json);
        } catch (Exception e) {
            return null;
        }
        Object items = root instanceof Map ? ((Map<?, ?>) root).get("Items") : root;
        if (!(items instanceof List)) return null;
        List<Card> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Object o : (List<?>) items) {
            if (out.size() >= ROW_MAX) break;
            if (!(o instanceof Map)) continue;
            Card k = card((Map<?, ?>) o, latest);
            if (k == null || !seen.add(k.id)) continue;
            if (k.tmdbId <= 0 && k.kind != Card.EPISODE) k.tmdbId = tmdbOf(index, k.id, k.kind == Card.SERIES);
            if (k.kind == Card.EPISODE && !empty(k.seriesId)) k.tmdbId = tmdbOf(index, k.seriesId, true);
            out.add(k);
        }
        return out;
    }

    private static Card card(Map<?, ?> it, boolean latest) {
        String id = str(it.get("Id")), type = str(it.get("Type"));
        if (empty(id) || id.length() > 64) return null;
        Map<?, ?> tags = it.get("ImageTags") instanceof Map ? (Map<?, ?>) it.get("ImageTags") : Collections.emptyMap();
        Pic ownBackdrop = firstPic(id, "Backdrop", it.get("BackdropImageTags"));
        Pic parentThumb = pic(str(it.get("ParentThumbItemId")), "Thumb", str(it.get("ParentThumbImageTag")));
        Pic parentBackdrop = firstPic(str(it.get("ParentBackdropItemId")), "Backdrop", it.get("ParentBackdropImageTags"));
        Pic parentLogo = pic(str(it.get("ParentLogoItemId")), "Logo", str(it.get("ParentLogoImageTag")));
        Card k = new Card();
        if ("Episode".equals(type)) {
            String seriesId = str(it.get("SeriesId"));
            Pic seriesPoster = pic(seriesId, "Primary", str(it.get("SeriesPrimaryImageTag")));
            String seriesName = str(it.get("SeriesName"));
            if (latest && !empty(seriesId)) { // a new episode: its series' card
                k.kind = Card.SERIES;
                k.id = seriesId;
                k.title = empty(seriesName) ? str(it.get("Name")) : seriesName;
                k.art = or(parentThumb, parentBackdrop, seriesPoster);
                k.backdrop = or(parentBackdrop, k.art);
                k.logo = parentLogo;
                return empty(k.title) ? null : k;
            }
            k.kind = Card.EPISODE;
            k.id = id;
            k.seriesId = seriesId;
            k.title = empty(seriesName) ? str(it.get("Name")) : seriesName;
            k.episodeName = str(it.get("Name"));
            k.season = intOf(it.get("ParentIndexNumber"));
            k.episode = intOf(it.get("IndexNumber"));
            k.art = or(parentThumb, pic(id, "Primary", str(tags.get("Primary"))), parentBackdrop, seriesPoster);
            k.backdrop = or(parentBackdrop, ownBackdrop, k.art);
            k.logo = parentLogo;
        } else if ("Movie".equals(type) || "Series".equals(type)) {
            k.kind = "Movie".equals(type) ? Card.MOVIE : Card.SERIES;
            k.id = id;
            k.title = str(it.get("Name"));
            Map<?, ?> ids = it.get("ProviderIds") instanceof Map ? (Map<?, ?>) it.get("ProviderIds") : null;
            if (ids != null) k.tmdbId = tmdbId(provider(ids, "Tmdb"));
            k.art = or(pic(id, "Thumb", str(tags.get("Thumb"))), ownBackdrop, pic(id, "Primary", str(tags.get("Primary"))));
            k.backdrop = or(ownBackdrop, k.art);
            k.logo = pic(id, "Logo", str(tags.get("Logo")));
        } else {
            return null; // a season, a folder, music…
        }
        if (empty(k.title)) return null;
        int y = intOf(it.get("ProductionYear"));
        k.year = y > 0 ? String.valueOf(y) : null;
        k.durationMs = ticksToMs(it.get("RunTimeTicks"));
        if (k.kind != Card.SERIES) k.positionMs = position(it);
        return k;
    }

    private static Pic pic(String itemId, String type, String tag) {
        return empty(itemId) || empty(tag) ? null : new Pic(itemId, type, tag);
    }

    private static Pic firstPic(String itemId, String type, Object tags) {
        if (!(tags instanceof List) || ((List<?>) tags).isEmpty()) return null;
        return pic(itemId, type, str(((List<?>) tags).get(0)));
    }

    private static Pic or(Pic... pics) {
        for (Pic p : pics) if (p != null) return p;
        return null;
    }

    private static int intOf(Object o) {
        return o instanceof Number ? ((Number) o).intValue() : 0;
    }

    private static boolean empty(String s) {
        return s == null || s.isEmpty();
    }

    private static String str(Object o) {
        return o instanceof String ? (String) o : o == null ? null : String.valueOf(o);
    }

    /** A small JSON reader (objects, arrays, texts, numbers as Double, true/false, null): plain Java for the host checks. */
    static final class Json {
        private final String s;
        private int i;

        private Json(String s) { this.s = s; }

        static Object parse(String text) {
            if (text == null) throw new IllegalArgumentException("no JSON");
            Json j = new Json(text);
            j.ws();
            Object v = j.value(0);
            j.ws();
            if (j.i != j.s.length()) throw new IllegalArgumentException("trailing data");
            return v;
        }

        private void ws() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '﻿') i++;
                else break;
            }
        }

        private Object value(int depth) {
            if (depth > 64) throw new IllegalArgumentException("too deep");
            if (i >= s.length()) throw new IllegalArgumentException("cut off");
            char c = s.charAt(i);
            if (c == '{') return object(depth);
            if (c == '[') return array(depth);
            if (c == '"') return string();
            if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
            if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
            if (s.startsWith("null", i)) { i += 4; return null; }
            return number();
        }

        private Map<String, Object> object(int depth) {
            Map<String, Object> m = new LinkedHashMap<>();
            i++;
            ws();
            if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
            while (true) {
                ws();
                if (i >= s.length() || s.charAt(i) != '"') throw new IllegalArgumentException("key expected");
                String k = string();
                ws();
                if (i >= s.length() || s.charAt(i) != ':') throw new IllegalArgumentException(": expected");
                i++;
                ws();
                m.put(k, value(depth + 1));
                ws();
                if (i >= s.length()) throw new IllegalArgumentException("cut off");
                char c = s.charAt(i++);
                if (c == '}') return m;
                if (c != ',') throw new IllegalArgumentException(", expected");
            }
        }

        private List<Object> array(int depth) {
            List<Object> l = new ArrayList<>();
            i++;
            ws();
            if (i < s.length() && s.charAt(i) == ']') { i++; return l; }
            while (true) {
                ws();
                l.add(value(depth + 1));
                ws();
                if (i >= s.length()) throw new IllegalArgumentException("cut off");
                char c = s.charAt(i++);
                if (c == ']') return l;
                if (c != ',') throw new IllegalArgumentException(", expected");
            }
        }

        private String string() {
            i++;
            StringBuilder b = null;
            int start = i;
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == '"') {
                    String out = b == null ? s.substring(start, i) : b.append(s, start, i).toString();
                    i++;
                    return out;
                }
                if (c == '\\') {
                    if (b == null) b = new StringBuilder();
                    b.append(s, start, i);
                    if (i + 1 >= s.length()) break;
                    char e = s.charAt(i + 1);
                    switch (e) {
                        case 'n': b.append('\n'); break;
                        case 't': b.append('\t'); break;
                        case 'r': b.append('\r'); break;
                        case 'b': b.append('\b'); break;
                        case 'f': b.append('\f'); break;
                        case 'u':
                            if (i + 6 > s.length()) throw new IllegalArgumentException("bad escape");
                            b.append((char) Integer.parseInt(s.substring(i + 2, i + 6), 16));
                            i += 4;
                            break;
                        default: b.append(e);
                    }
                    i += 2;
                    start = i;
                    continue;
                }
                i++;
            }
            throw new IllegalArgumentException("cut off");
        }

        private Double number() {
            int start = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
            if (start == i) throw new IllegalArgumentException("unexpected " + s.charAt(i));
            return Double.valueOf(s.substring(start, i));
        }
    }

    // ------------------------------------------------------------------ on the TV

    /** Why signing in didn't work: a text id for the message. */
    static final class Failure extends Exception {
        final int textId;

        Failure(int textId) {
            super(text(textId)); // what to say, in the TV's language (never a token or an address)
            this.textId = textId;
        }

        private static String text(int id) {
            if (id == R.string.jf_qc_off) return Tr.s(R.string.jf_qc_off);
            if (id == R.string.jf_qc_expired) return Tr.s(R.string.jf_qc_expired);
            if (id == R.string.jf_server_first) return Tr.s(R.string.jf_server_first);
            if (id == R.string.jf_not_jellyfin) return Tr.s(R.string.jf_not_jellyfin);
            if (id == R.string.jf_bad_login) return Tr.s(R.string.jf_bad_login);
            return Tr.s(R.string.jf_unreachable);
        }
    }

    private static volatile Map<String, String> index = Collections.emptyMap();
    private static volatile long indexAt;
    private static volatile String indexUser = "";
    private static volatile boolean loaded;
    private static final Object REFRESH_LOCK = new Object();

    static String url(Context c) {
        return U.prefs(c).getString(P_URL, "");
    }

    static boolean signedIn(Context c) {
        SharedPreferences p = U.prefs(c);
        return !p.getString(P_URL, "").isEmpty() && !p.getString(P_TOKEN, "").isEmpty() && !p.getString(P_USER_ID, "").isEmpty();
    }

    static String userName(Context c) {
        return U.prefs(c).getString(P_USER, "");
    }

    /** How many titles the index holds. */
    static int count() {
        return index.size();
    }

    static long indexedAt() {
        return indexAt;
    }

    private static String deviceId(Context c) {
        SharedPreferences p = U.prefs(c);
        String id = p.getString(P_DEVICE, "");
        if (id.isEmpty()) {
            id = UUID.randomUUID().toString().replace("-", "");
            p.edit().putString(P_DEVICE, id).apply();
        }
        return id;
    }

    private static String version(Context c) {
        try {
            String v = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
            return v == null ? "" : v;
        } catch (Throwable t) {
            return "";
        }
    }

    private static Map<String, String> headers(Context c, String token) {
        Map<String, String> h = new HashMap<>();
        h.put("Authorization", authHeader(Build.MODEL == null ? "Android TV" : Build.MODEL, deviceId(c), version(c), token));
        return h;
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    private static Http.Response call(Context c, String method, String url, String token, String body, int readMs) throws Failure {
        try {
            return Http.send(method, url, headers(c, token), body, 6000, readMs);
        } catch (Throwable t) {
            throw new Failure(R.string.jf_unreachable);
        }
    }

    /** Checks an address: the server's name (maybe empty) when Jellyfin answers there. Network: not on the main thread. */
    static String checkServer(Context c, String url) throws Failure {
        Http.Response r = call(c, "GET", url + "/System/Info/Public", null, null, 8000);
        String name = r.ok() ? readServerName(r.body) : null;
        if (name == null) throw new Failure(R.string.jf_not_jellyfin);
        return name;
    }

    /** Saves the address; a different one signs out (the token is the other server's). */
    static void saveUrl(Context c, String url) {
        SharedPreferences p = U.prefs(c);
        if (url.equals(p.getString(P_URL, ""))) return;
        signOut(c);
        p.edit().putString(P_URL, url).apply();
    }

    /** Starts Quick Connect: {secret, code}. Network. */
    static String[] quickConnectStart(Context c) throws Failure {
        String url = url(c);
        if (url.isEmpty()) throw new Failure(R.string.jf_server_first);
        Http.Response r = call(c, "POST", url + "/QuickConnect/Initiate", null, "", 10000);
        if (r.code == 404 || r.code == 405) r = call(c, "GET", url + "/QuickConnect/Initiate", null, null, 10000); // before 10.9
        if (r.code == 401 || r.code == 403) throw new Failure(R.string.jf_qc_off);
        String[] qc = r.ok() ? readQuickConnect(r.body) : null;
        if (qc == null) throw new Failure(r.code >= 400 && r.code < 500 ? R.string.jf_qc_off : R.string.jf_unreachable);
        return qc;
    }

    /** Whether the code was approved yet. Network. */
    static boolean quickConnectApproved(Context c, String secret) throws Failure {
        Http.Response r = call(c, "GET", url(c) + "/QuickConnect/Connect?secret=" + enc(secret), null, null, 8000);
        if (r.code == 404 || r.code == 401) throw new Failure(R.string.jf_qc_expired);
        String[] qc = r.ok() ? readQuickConnect(r.body) : null;
        return qc != null && !qc[2].isEmpty();
    }

    /** Signs in with an approved code. Network. */
    static Session quickConnectFinish(Context c, String secret) throws Failure {
        Http.Response r = call(c, "POST", url(c) + "/Users/AuthenticateWithQuickConnect", null,
                "{\"Secret\":" + jsonString(secret) + "}", 10000);
        Session s = r.ok() ? readAuth(r.body) : null;
        if (s == null) throw new Failure(r.code == 401 || r.code == 400 ? R.string.jf_qc_expired : R.string.jf_unreachable);
        save(c, s);
        return s;
    }

    /** Signs in with a username and password; the password is only sent, never kept. Network. */
    static Session signIn(Context c, String user, String password) throws Failure {
        String url = url(c);
        if (url.isEmpty()) throw new Failure(R.string.jf_server_first);
        Http.Response r = call(c, "POST", url + "/Users/AuthenticateByName", null,
                "{\"Username\":" + jsonString(user) + ",\"Pw\":" + jsonString(password == null ? "" : password) + "}", 10000);
        if (r.code == 401 || r.code == 403 || r.code == 400) throw new Failure(R.string.jf_bad_login);
        Session s = r.ok() ? readAuth(r.body) : null;
        if (s == null) throw new Failure(R.string.jf_unreachable);
        save(c, s);
        return s;
    }

    private static void save(Context c, Session s) {
        U.prefs(c).edit().putString(P_TOKEN, s.token).putString(P_USER_ID, s.userId).putString(P_USER, s.userName)
                .putString(P_SERVER_ID, s.serverId).apply();
        index = Collections.emptyMap();
        indexAt = 0;
        indexUser = s.userId;
        loaded = true;
    }

    /** Forgets the session and the index (the address stays); tells the server the token is done with, if it can. */
    static void signOut(Context c) {
        final Context app = c.getApplicationContext();
        SharedPreferences p = U.prefs(app);
        final String url = p.getString(P_URL, ""), token = p.getString(P_TOKEN, "");
        p.edit().remove(P_TOKEN).remove(P_USER_ID).remove(P_USER).remove(P_SERVER_ID).apply();
        index = Collections.emptyMap();
        indexAt = 0;
        indexUser = "";
        loaded = false;
        new File(app.getFilesDir(), INDEX_FILE).delete();
        if (!url.isEmpty() && !token.isEmpty()) {
            U.IO.execute(() -> {
                try {
                    Http.send("POST", url + "/Sessions/Logout", headers(app, token), "", 4000, 4000);
                } catch (Throwable ignored) {
                    // the token stays listed under the server's devices: removable there
                }
            });
        }
    }

    /** Reads the index file into memory once (off the main thread). */
    static void ensureLoaded(Context c) {
        if (loaded) return;
        synchronized (Jellyfin.class) {
            if (loaded) return;
            String uid = U.prefs(c).getString(P_USER_ID, "");
            File f = new File(c.getApplicationContext().getFilesDir(), INDEX_FILE);
            if (!uid.isEmpty() && f.isFile()) {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"))) {
                    long[] at = new long[1];
                    Map<String, String> m = readIndex(r, uid, at);
                    if (m != null) {
                        index = m;
                        indexAt = at[0];
                        indexUser = uid;
                    }
                } catch (Throwable ignored) {
                    // read again from the server
                }
            }
            loaded = true;
        }
    }

    /** The Jellyfin item for a title, from the index in memory (load it first, off the main thread); null if not there. */
    static String find(Context c, Nuvio.Item it) {
        if (it == null || !signedIn(c)) return null;
        if (!indexUser.equals(U.prefs(c).getString(P_USER_ID, ""))) return null;
        return find(index, it.type, it.tmdbId, it.imdbId);
    }

    /**
     * The small mark on a poster whose title is in the library (a dot in the accent colour), or null when it isn't:
     * looked up in memory only, so a card built before the index is read simply has none.
     */
    static android.view.View posterMark(Context c, Nuvio.Item it) {
        if (it != null && CARD_PKG.equals(it.pkg)) return null; // a card of a Jellyfin row: in the library anyway
        if (find(c, it) == null) return null;
        android.view.View v = new android.view.View(c);
        android.graphics.drawable.GradientDrawable dot = V.shape(V.accent(), 8, 0);
        dot.setStroke(Math.max(1, V.dp(1.5f)), 0xCC0B0F18);
        v.setBackground(dot);
        v.setFocusable(false);
        v.setContentDescription(Tr.s(R.string.jf_in_library));
        return v;
    }

    /** At start: reads the index, and refreshes it in the background when it's over an hour old. */
    static void refreshIfStale(final Context c) {
        if (!signedIn(c)) return;
        final Context app = c.getApplicationContext();
        U.IO.execute(() -> {
            ensureLoaded(app);
            if (System.currentTimeMillis() - indexAt > STALE_MS) refresh(app);
        });
    }

    /** Reads the whole library again: how many titles, or -1 when it couldn't. Network: not on the main thread. */
    static int refresh(Context c) {
        if (!signedIn(c)) return -1;
        synchronized (REFRESH_LOCK) { // one at a time: a second asks again once the first is done
            return refreshLocked(c);
        }
    }

    private static int refreshLocked(Context c) {
        try {
            SharedPreferences p = U.prefs(c);
            String url = p.getString(P_URL, ""), token = p.getString(P_TOKEN, ""), uid = p.getString(P_USER_ID, "");
            Map<String, String> m = new HashMap<>();
            boolean usersRoute = false;
            for (int pageNo = 0; pageNo < MAX_PAGES; pageNo++) {
                String q = "?userId=" + enc(uid) + "&recursive=true&includeItemTypes=Movie,Series&fields=ProviderIds"
                        + "&enableImages=false&enableUserData=false&startIndex=" + (pageNo * PAGE) + "&limit=" + PAGE;
                Http.Response r = Http.send("GET", url + (usersRoute ? "/Users/" + enc(uid) + "/Items" : "/Items") + q,
                        headers(c, token), null, 8000, 30000);
                if (!r.ok() && pageNo == 0 && !usersRoute && r.code != 401) { // an older server: the route under /Users
                    usersRoute = true;
                    r = Http.send("GET", url + "/Users/" + enc(uid) + "/Items" + q, headers(c, token), null, 8000, 30000);
                }
                if (!r.ok()) return -1;
                int[] got = readItemsPage(r.body, m);
                if (got == null) return -1;
                if (got[0] < PAGE || (got[1] >= 0 && (pageNo + 1) * PAGE >= got[1])) break;
            }
            if (!uid.equals(U.prefs(c).getString(P_USER_ID, ""))) return -1; // signed out meanwhile
            long now = System.currentTimeMillis();
            index = m;
            indexAt = now;
            indexUser = uid;
            loaded = true;
            File f = new File(c.getApplicationContext().getFilesDir(), INDEX_FILE);
            File tmp = new File(f.getPath() + ".tmp");
            try (Writer w = new OutputStreamWriter(new FileOutputStream(tmp), "UTF-8")) {
                w.write(writeIndex(m, now, uid));
            }
            if (!tmp.renameTo(f)) tmp.delete();
            return m.size();
        } catch (Throwable t) {
            return -1;
        }
    }

    /** For a title found in the library: what Open does, asking the server for a series' next episode. Network. */
    static Launch plan(Context c, String itemId, boolean series) {
        SharedPreferences p = U.prefs(c);
        String url = p.getString(P_URL, ""), token = p.getString(P_TOKEN, ""), uid = p.getString(P_USER_ID, "");
        String next = null;
        long pos = 0;
        try {
            if (series) {
                Http.Response r = Http.send("GET", url + "/Shows/NextUp?userId=" + enc(uid) + "&seriesId=" + enc(itemId)
                        + "&limit=1&enableImages=false", headers(c, token), null, 4000, 6000);
                String[] first = r.ok() ? readFirstItem(r.body) : null;
                if (first != null) {
                    next = first[0];
                    pos = Long.parseLong(first[1]);
                }
            } else {
                Http.Response r = Http.send("GET", url + "/Items/" + enc(itemId) + "?userId=" + enc(uid), headers(c, token), null, 4000, 6000);
                if (!r.ok()) r = Http.send("GET", url + "/Users/" + enc(uid) + "/Items/" + enc(itemId), headers(c, token), null, 4000, 6000);
                if (r.ok()) pos = readPosition(r.body);
            }
        } catch (Throwable ignored) {
            // a film plays from where Wholphin knows; a series opens its page
        }
        return decide(itemId, series, next, pos);
    }

    /** Starts Wholphin on an item: its own activity by name, else its wholphin:// link. False when neither opens. */
    static boolean start(Context c, Launch l) {
        if (l == null || l.kind == SEARCH) return false;
        String id = dashed(l.itemId);
        if (id == null) return false;
        SharedPreferences p = U.prefs(c);
        String sid = dashed(p.getString(P_SERVER_ID, "")), uid = dashed(p.getString(P_USER_ID, ""));
        Intent byName = new Intent(l.kind == PLAY ? ACTION_PLAYBACK : Intent.ACTION_VIEW)
                .setComponent(new ComponentName(U.WHOLPHIN, WHOLPHIN_MAIN)).putExtra("itemId", id);
        if (sid != null && uid != null) byName.putExtra("serverId", sid).putExtra("userId", uid);
        if (l.kind == PLAY && l.positionMs > 0) byName.putExtra("position", l.positionMs);
        if (Apps.start(c, byName)) return true;
        String link = link(l, p.getString(P_SERVER_ID, ""), p.getString(P_USER_ID, ""));
        return link != null && Apps.start(c, new Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(U.WHOLPHIN));
    }

    // ------------------------------------------------------------------ fork Pilou (step 3): Home's rows, on the TV

    /** Home's Jellyfin rows: each null when it's off or couldn't be read (then it simply isn't shown). */
    static final class Rows {
        List<Card> next, latest;
    }

    private static final String ROW_QUERY = "&fields=ProviderIds&enableImages=true&imageTypeLimit=1"
            + "&enableImageTypes=Primary,Thumb,Backdrop,Logo&enableUserData=true";

    /** Reads "Next up" and "Recently added" from the server (the ones asked for). Network: not on the main thread. */
    static Rows rows(Context c, boolean next, boolean latest) {
        Rows out = new Rows();
        if (!signedIn(c) || (!next && !latest)) return out;
        ensureLoaded(c); // the index gives a series its TMDB id (Details)
        SharedPreferences p = U.prefs(c);
        String url = p.getString(P_URL, ""), token = p.getString(P_TOKEN, ""), uid = p.getString(P_USER_ID, "");
        Map<String, String> idx = indexUser.equals(uid) ? index : Collections.<String, String>emptyMap();
        if (next) {
            try {
                Http.Response r = Http.send("GET", url + "/Shows/NextUp?userId=" + enc(uid) + "&limit=" + ROW_MAX + ROW_QUERY,
                        headers(c, token), null, 6000, 10000);
                if (r.ok()) out.next = readCards(r.body, false, idx);
            } catch (Throwable ignored) {
                // no row
            }
        }
        if (latest) {
            try {
                String q = "?userId=" + enc(uid) + "&includeItemTypes=Movie,Episode&groupItems=true&limit=" + (ROW_MAX + 10) + ROW_QUERY;
                Http.Response r = Http.send("GET", url + "/Items/Latest" + q, headers(c, token), null, 6000, 10000);
                if (!r.ok() && r.code != 401) { // an older server: the route under /Users
                    r = Http.send("GET", url + "/Users/" + enc(uid) + "/Items/Latest" + q, headers(c, token), null, 6000, 10000);
                }
                if (r.ok()) out.latest = readCards(r.body, true, idx);
            } catch (Throwable ignored) {
                // no row
            }
        }
        if (!uid.equals(U.prefs(c).getString(P_USER_ID, ""))) return new Rows(); // signed out meanwhile
        return out;
    }

    /** A card as Home shows it: its picture for a card {@code cardW} px wide, the backdrop and logo for the hero. */
    static Nuvio.Item toItem(Context c, Card k, int cardW) {
        String base = url(c);
        Nuvio.Item it = new Nuvio.Item();
        it.pkg = CARD_PKG;
        it.title = k.title;
        it.type = k.kind == Card.MOVIE ? "movie" : "series";
        it.tmdbId = k.tmdbId;
        it.year = k.year;
        it.durationMs = k.durationMs;
        it.positionMs = k.positionMs;
        it.thumb = imageUrl(base, k.art, cardW);
        it.poster = imageUrl(base, k.backdrop, HomeActivity.WALL_W); // the hero's backdrop (Item.art)
        it.logo = imageUrl(base, k.logo, 600);
        if (k.kind == Card.EPISODE) {
            String code = k.season > 0 && k.episode > 0 ? Tr.s(R.string.episode_code, k.season, k.episode) : "";
            String name = k.episodeName == null ? "" : k.episodeName;
            it.episode = code.isEmpty() ? name : name.isEmpty() || name.equals(k.title) ? code : code + "  " + name;
            it.numbered = !code.isEmpty();
        }
        return it;
    }
}
