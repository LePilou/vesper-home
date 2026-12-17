package com.vesper.home;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Fork Pilou (step 4): a small Seerr client (Jellyseerr, Overseerr: API /api/v1), so a TMDB title's page can say where
 * it stands and ask for it.
 *
 * <ul>
 * <li>Settings: the server's address and its API key (Seerr → Settings → General). The key goes in the X-Api-Key header
 * only: never in an address, never logged, never put back on the phone page; in a backup only with the secrets.</li>
 * <li>A title: GET /movie/{tmdbId} or /tv/{tmdbId} → mediaInfo (status, seasons, requests).</li>
 * <li>A request: POST /request with mediaType, mediaId, seasons (series), serverId and is4k. No profileId nor rootFolder:
 * Seerr then takes the chosen server's own defaults, its anime ones (activeAnimeProfileId, activeAnimeDirectory) for a
 * title TMDB marks as anime (server/subscriber/MediaRequestSubscriber.ts). Sending the server's activeProfileId would
 * even override that anime choice, since Seerr only skips a requested profile that equals the one it picked.</li>
 * <li>The servers: GET /service/radarr or /service/sonarr (id, name, is4k, isDefault).</li>
 * </ul>
 * The parsing and the choices are plain Java, for the host checks.
 */
final class Seerr {
    private Seerr() {}

    static final String P_URL = "seerr_url";
    static final String P_KEY = "seerr_key";
    static final String API = "/api/v1";
    static final String HEADER = "X-Api-Key";

    /** Seerr's MediaStatus (server/constants/media.ts). 0: Seerr knows nothing of the title. */
    static final int NONE = 0, UNKNOWN = 1, PENDING = 2, PROCESSING = 3, PARTIAL = 4, AVAILABLE = 5, BLOCKLISTED = 6, DELETED = 7;
    /** Seerr's MediaRequestStatus: a declined or completed request no longer holds its seasons. */
    static final int REQ_DECLINED = 3, REQ_COMPLETED = 5;

    // ------------------------------------------------------------------ plain Java (host checks)

    /** An address as typed (as Jellyfin's), without a trailing /api/v1. Null when it isn't an address. */
    static String normalizeUrl(String raw) {
        String v = Jellyfin.normalizeUrl(raw);
        if (v == null || v.isEmpty()) return v;
        if (v.toLowerCase(Locale.ROOT).endsWith(API)) v = v.substring(0, v.length() - API.length());
        return v.replaceAll("/+$", "");
    }

    /** A key as typed: trimmed; null when it can't be one (spaces, odd characters, too short or long). */
    static String normalizeKey(String raw) {
        if (raw == null) return null;
        String v = raw.trim();
        if (v.isEmpty()) return "";
        return v.matches("[A-Za-z0-9+/=_.-]{16,200}") ? v : null;
    }

    static boolean isSeries(String type) {
        return Jellyfin.isSeries(type);
    }

    /** Where a title stands in Seerr, and the seasons that can still be asked for (series). */
    static final class Info {
        final int status;
        /** Seasons (numbers, in order) neither there nor asked for yet. Empty for a film. */
        final List<Integer> requestable;
        final boolean series;

        Info(int status, List<Integer> requestable, boolean series) {
            this.status = status;
            this.requestable = requestable;
            this.series = series;
        }

        /** Whether "Request" is offered: not there, not blocked, and (series) a season left to ask for. */
        boolean canRequest() {
            if (status == AVAILABLE || status == BLOCKLISTED) return false;
            if (series) return !requestable.isEmpty();
            return status == NONE || status == UNKNOWN || status == DELETED;
        }
    }

    /**
     * Reads /movie/{id} or /tv/{id}: mediaInfo's status (the non-4K one), and for a series the seasons TMDB lists
     * (no specials, none without episodes) minus those Seerr has (status other than unknown or deleted) or that an
     * open request holds (not 4K, neither declined nor completed). Null when it isn't such an answer.
     */
    static Info readMedia(String json, boolean series) {
        Object root;
        try {
            root = Jellyfin.Json.parse(json);
        } catch (Exception e) {
            return null;
        }
        if (!(root instanceof Map)) return null;
        Map<?, ?> r = (Map<?, ?>) root;
        if (r.get("id") == null) return null;
        Map<?, ?> mi = r.get("mediaInfo") instanceof Map ? (Map<?, ?>) r.get("mediaInfo") : null;
        int status = mi == null ? NONE : intOf(mi.get("status"));
        if (!series) return new Info(status, Collections.<Integer>emptyList(), false);
        Set<Integer> taken = new LinkedHashSet<>();
        if (mi != null) {
            for (Map<?, ?> s : maps(mi.get("seasons"))) {
                int st = intOf(s.get("status"));
                if (st != UNKNOWN && st != DELETED && st != NONE) taken.add(intOf(s.get("seasonNumber")));
            }
            for (Map<?, ?> q : maps(mi.get("requests"))) {
                if (Boolean.TRUE.equals(q.get("is4k"))) continue;
                int st = intOf(q.get("status"));
                if (st == REQ_DECLINED || st == REQ_COMPLETED) continue;
                for (Map<?, ?> s : maps(q.get("seasons"))) taken.add(intOf(s.get("seasonNumber")));
            }
        }
        List<Integer> left = new ArrayList<>();
        for (Map<?, ?> s : maps(r.get("seasons"))) {
            Object n = s.get("seasonNumber");
            if (!(n instanceof Number)) continue;
            int num = intOf(n);
            if (num <= 0 || intOf(s.get("episodeCount")) <= 0 || taken.contains(num) || left.contains(num)) continue;
            left.add(num);
        }
        Collections.sort(left);
        return new Info(status, left, true);
    }

    /** The badge's text for a status (a text id), or 0 for none (nothing known, or available: Jellyfin says so). */
    static int badge(int status) {
        switch (status) {
            case PENDING: return R.string.sr_requested;
            case PROCESSING: return R.string.sr_processing;
            case PARTIAL: return R.string.sr_partial;
            case BLOCKLISTED: return R.string.sr_blocked;
            default: return 0;
        }
    }

    /** One Radarr or Sonarr server, as Seerr names it. */
    static final class Server {
        final int id;
        final String name;
        final boolean is4k, isDefault;

        Server(int id, String name, boolean is4k, boolean isDefault) {
            this.id = id;
            this.name = name;
            this.is4k = is4k;
            this.isDefault = isDefault;
        }
    }

    /**
     * Reads /service/radarr or /service/sonarr, in the order to offer them: the servers that aren't 4K first, the
     * default one at their head; then the 4K ones, their default first. Null when it isn't such a list.
     */
    static List<Server> readServers(String json) {
        Object root;
        try {
            root = Jellyfin.Json.parse(json);
        } catch (Exception e) {
            return null;
        }
        if (!(root instanceof List)) return null;
        List<Server> hd = new ArrayList<>(), uhd = new ArrayList<>();
        for (Map<?, ?> m : maps(root)) {
            Object id = m.get("id");
            if (!(id instanceof Number)) continue;
            String name = m.get("name") instanceof String ? ((String) m.get("name")).trim() : "";
            Server s = new Server(intOf(id), name.isEmpty() ? "#" + intOf(id) : name,
                    Boolean.TRUE.equals(m.get("is4k")), Boolean.TRUE.equals(m.get("isDefault")));
            List<Server> to = s.is4k ? uhd : hd;
            if (s.isDefault) {
                int at = 0;
                while (at < to.size() && to.get(at).isDefault) at++;
                to.add(at, s);
            } else {
                to.add(s);
            }
        }
        hd.addAll(uhd);
        return hd;
    }

    /** A server's line in the menu: its name, "4K" for a 4K one, and the mark of the default one. */
    static String label(Server s, String defaultMark) {
        String l = s.name;
        if (s.is4k) l += " · 4K";
        if (s.isDefault && defaultMark != null && !defaultMark.isEmpty()) l += " " + defaultMark;
        return l;
    }

    /** The seasons for a pick in the seasons menu: 0 "all the seasons left", k the k-th season left. */
    static List<Integer> seasonsFor(List<Integer> requestable, int pick) {
        if (requestable == null || requestable.isEmpty()) return Collections.emptyList();
        if (pick <= 0 || pick > requestable.size()) return new ArrayList<>(requestable);
        return Collections.singletonList(requestable.get(pick - 1));
    }

    /** Whether the seasons are worth a question: more than one left. */
    static boolean askSeasons(Info info) {
        return info != null && info.series && info.requestable.size() > 1;
    }

    /** POST /request's body. {@code seasons} only for a series; {@code server} null: Seerr's default server. */
    static String requestBody(boolean series, long tmdbId, List<Integer> seasons, Server server) {
        StringBuilder b = new StringBuilder("{\"mediaType\":\"").append(series ? "tv" : "movie").append("\",\"mediaId\":").append(tmdbId);
        if (series) {
            b.append(",\"seasons\":[");
            for (int i = 0; seasons != null && i < seasons.size(); i++) b.append(i == 0 ? "" : ",").append(seasons.get(i));
            b.append(']');
        }
        b.append(",\"is4k\":").append(server != null && server.is4k);
        if (server != null) b.append(",\"serverId\":").append(server.id);
        return b.append('}').toString();
    }

    /** What a request's answer means: 0 sent; else the text id to show. */
    static int requestOutcome(int code, String body) {
        if (code == 201 || code == 200) return 0;
        if (code == 202 || code == 409) return R.string.sr_err_already; // 202: no season left to ask for
        String b = body == null ? "" : body.toLowerCase(Locale.ROOT);
        if (code == 401) return R.string.sr_err_key;
        if (code == 403) {
            if (b.contains("quota")) return R.string.sr_err_quota;
            if (b.contains("blocklist") || b.contains("blacklist")) return R.string.sr_blocked;
            return R.string.sr_err_permission;
        }
        return R.string.sr_err_failed;
    }

    /** Seerr's version from /status; null when it isn't Seerr's answer. */
    static String readVersion(String json) {
        try {
            Object root = Jellyfin.Json.parse(json);
            if (!(root instanceof Map)) return null;
            Object v = ((Map<?, ?>) root).get("version");
            return v instanceof String ? (String) v : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** The name the server goes by (/settings/main's applicationTitle), or "". */
    static String readTitle(String json) {
        try {
            Object root = Jellyfin.Json.parse(json);
            if (!(root instanceof Map)) return "";
            Object v = ((Map<?, ?>) root).get("applicationTitle");
            return v instanceof String ? ((String) v).trim() : "";
        } catch (Exception e) {
            return "";
        }
    }

    private static List<Map<?, ?>> maps(Object o) {
        List<Map<?, ?>> out = new ArrayList<>();
        if (o instanceof List) for (Object x : (List<?>) o) if (x instanceof Map) out.add((Map<?, ?>) x);
        return out;
    }

    private static int intOf(Object o) {
        return o instanceof Number ? ((Number) o).intValue() : 0;
    }

    // ------------------------------------------------------------------ on the TV

    /** Why a call didn't work: a text id for the message (never the key nor the address). */
    static final class Failure extends Exception {
        final int textId;

        Failure(int textId) {
            super(text(textId));
            this.textId = textId;
        }
    }

    /** A Seerr text by its id (a badge, a failure), in the TV's language; "" for 0. */
    static String text(int id) {
        if (id == 0) return "";
        if (id == R.string.sr_requested) return Tr.s(R.string.sr_requested);
        if (id == R.string.sr_processing) return Tr.s(R.string.sr_processing);
        if (id == R.string.sr_partial) return Tr.s(R.string.sr_partial);
        if (id == R.string.sr_blocked) return Tr.s(R.string.sr_blocked);
        if (id == R.string.sr_err_already) return Tr.s(R.string.sr_err_already);
        if (id == R.string.sr_err_key) return Tr.s(R.string.sr_err_key);
        if (id == R.string.sr_err_quota) return Tr.s(R.string.sr_err_quota);
        if (id == R.string.sr_err_permission) return Tr.s(R.string.sr_err_permission);
        if (id == R.string.sr_not_set) return Tr.s(R.string.sr_not_set);
        if (id == R.string.sr_not_seerr) return Tr.s(R.string.sr_not_seerr);
        if (id == R.string.sr_unreachable) return Tr.s(R.string.sr_unreachable);
        return Tr.s(R.string.sr_err_failed);
    }

    static String url(Context c) {
        return U.prefs(c).getString(P_URL, "");
    }

    static boolean hasKey(Context c) {
        return !U.prefs(c).getString(P_KEY, "").isEmpty();
    }

    static boolean configured(Context c) {
        return !url(c).isEmpty() && hasKey(c);
    }

    static void saveUrl(Context c, String url) {
        SharedPreferences p = U.prefs(c);
        if (url.equals(p.getString(P_URL, ""))) return;
        p.edit().putString(P_URL, url).apply();
        clearCache();
    }

    static void saveKey(Context c, String key) {
        U.prefs(c).edit().putString(P_KEY, key == null ? "" : key).apply();
        clearCache();
    }

    private static Http.Response call(String method, String url, String key, String body) throws Failure {
        Map<String, String> h = new HashMap<>();
        if (key != null && !key.isEmpty()) h.put(HEADER, key);
        try {
            return Http.send(method, url, h, body, 6000, 10000);
        } catch (Throwable t) {
            throw new Failure(R.string.sr_unreachable);
        }
    }

    private static Http.Response call(Context c, String method, String path, String body) throws Failure {
        String url = url(c), key = U.prefs(c).getString(P_KEY, "");
        if (url.isEmpty() || key.isEmpty()) throw new Failure(R.string.sr_not_set);
        Http.Response r = call(method, url + API + path, key, body);
        if (r.code == 401) throw new Failure(R.string.sr_err_key);
        return r;
    }

    /** Is Seerr at this address? Its version. Network: not on the main thread. */
    static String checkServer(String url) throws Failure {
        Http.Response r = call("GET", url + API + "/status", null, null);
        String v = r.ok() ? readVersion(r.body) : null;
        if (v == null) throw new Failure(R.string.sr_not_seerr);
        return v;
    }

    /** Tests the address and the key: "name version" when both work. Network. */
    static String test(String url, String key) throws Failure {
        if (url == null || url.isEmpty() || key == null || key.isEmpty()) throw new Failure(R.string.sr_not_set);
        String v = checkServer(url);
        Http.Response r = call("GET", url + API + "/settings/main", key, null);
        if (r.code == 401 || r.code == 403) throw new Failure(R.string.sr_err_key);
        if (!r.ok()) throw new Failure(R.string.sr_err_failed);
        String t = readTitle(r.body);
        return (t.isEmpty() ? "Seerr" : t) + " " + v;
    }

    /** Where a title stands; null when Seerr couldn't say (not set up, no network, unknown title). Network. */
    static Info media(Context c, boolean series, long tmdbId) {
        if (tmdbId <= 0 || !configured(c)) return null;
        try {
            Http.Response r = call(c, "GET", (series ? "/tv/" : "/movie/") + tmdbId, null);
            return r.ok() ? readMedia(r.body, series) : null;
        } catch (Failure f) {
            return null;
        }
    }

    private static final Map<String, List<Server>> SERVERS = new HashMap<>();
    private static final Map<String, Long> SERVERS_AT = new HashMap<>();
    static final long SERVERS_STALE_MS = 10L * 60_000L;

    static synchronized void clearCache() {
        SERVERS.clear();
        SERVERS_AT.clear();
    }

    /** The servers for films (Radarr) or series (Sonarr), in the order to offer them; kept 10 minutes. Network. */
    static List<Server> servers(Context c, boolean series) throws Failure {
        String k = series ? "sonarr" : "radarr";
        synchronized (Seerr.class) {
            Long at = SERVERS_AT.get(k);
            if (at != null && System.currentTimeMillis() - at < SERVERS_STALE_MS) return SERVERS.get(k);
        }
        Http.Response r = call(c, "GET", "/service/" + k, null);
        if (r.code == 403) throw new Failure(R.string.sr_err_permission);
        List<Server> list = r.ok() ? readServers(r.body) : null;
        if (list == null) throw new Failure(R.string.sr_err_failed);
        synchronized (Seerr.class) {
            SERVERS.put(k, list);
            SERVERS_AT.put(k, System.currentTimeMillis());
        }
        return list;
    }

    /** Sends a request: 0 when Seerr took it, else the text id of what went wrong. Network. */
    static int request(Context c, boolean series, long tmdbId, List<Integer> seasons, Server server) {
        try {
            Http.Response r = call(c, "POST", "/request", requestBody(series, tmdbId, seasons, server));
            return requestOutcome(r.code, r.body);
        } catch (Failure f) {
            return f.textId;
        }
    }
}
