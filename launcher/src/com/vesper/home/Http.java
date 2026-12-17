package com.vesper.home;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

final class Http {
    private Http() {}

    /**
     * If a TMDB URL carries a v4 Read Access Token (JWT starting with "eyJ") in api_key=,
     * moves it into an Authorization: Bearer header so both TMDB key formats work seamlessly.
     * Returns {effectiveUrl, bearerTokenOrNull}.
     */
    static String[] prepareTmdbRequest(String url) {
        if (url == null || !url.startsWith("https://api.themoviedb.org/")) return new String[] {url, null};
        int idx = url.indexOf("api_key=");
        if (idx < 0) return new String[] {url, null};
        int valStart = idx + 8;
        int amp = url.indexOf('&', valStart);
        String key = amp < 0 ? url.substring(valStart) : url.substring(valStart, amp);
        if (!key.startsWith("eyJ")) return new String[] {url, null};
        String before = url.substring(0, idx);
        String after = amp < 0 ? "" : url.substring(amp + 1);
        String cleaned;
        if (after.isEmpty()) {
            cleaned = before.endsWith("?") || before.endsWith("&") ? before.substring(0, before.length() - 1) : before;
        } else {
            cleaned = before + after;
        }
        return new String[] {cleaned, key};
    }

    static String get(String url) throws Exception {
        return get(url, 8000, 12000);
    }

    static String get(String url, int connectMs, int readMs) throws Exception {
        String[] req = prepareTmdbRequest(url);
        HttpURLConnection con = (HttpURLConnection) new URL(req[0]).openConnection();
        try {
            con.setConnectTimeout(connectMs);
            con.setReadTimeout(readMs);
            con.setRequestProperty("User-Agent", "VesperHome/2.0 (Android TV)");
            if (req[1] != null) con.setRequestProperty("Authorization", "Bearer " + req[1]);
            if (con.getResponseCode() != 200) throw new Exception("HTTP " + con.getResponseCode());
            try (InputStream in = con.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                return bo.toString("UTF-8");
            }
        } finally {
            con.disconnect();
        }
    }

    /** Fork Pilou: an answer's status and text (Jellyfin's API says what went wrong by its status). */
    static final class Response {
        final int code;
        final String body;

        Response(int code, String body) {
            this.code = code;
            this.body = body == null ? "" : body;
        }

        boolean ok() { return code >= 200 && code < 300; }
    }

    /**
     * Fork Pilou: a GET or a POST with headers (Jellyfin). Never throws for an HTTP status: the caller reads it; throws
     * only when the server can't be reached. A header's value (a token) is never logged nor put in an exception.
     */
    static Response send(String method, String url, java.util.Map<String, String> headers, String jsonBody,
            int connectMs, int readMs) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        try {
            con.setConnectTimeout(connectMs);
            con.setReadTimeout(readMs);
            con.setInstanceFollowRedirects(true);
            con.setRequestMethod(method);
            con.setRequestProperty("User-Agent", "VesperHome/2.0 (Android TV)");
            con.setRequestProperty("Accept", "application/json");
            if (headers != null) for (java.util.Map.Entry<String, String> h : headers.entrySet()) con.setRequestProperty(h.getKey(), h.getValue());
            if (jsonBody != null) {
                byte[] b = jsonBody.getBytes("UTF-8");
                con.setDoOutput(true);
                con.setRequestProperty("Content-Type", "application/json");
                con.setFixedLengthStreamingMode(b.length);
                try (java.io.OutputStream out = con.getOutputStream()) { out.write(b); }
            }
            int code = con.getResponseCode();
            InputStream in = code >= 400 ? con.getErrorStream() : con.getInputStream();
            if (in == null) return new Response(code, "");
            try (InputStream s = in) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] b = new byte[8192];
                int n;
                while ((n = s.read(b)) > 0) bo.write(b, 0, n);
                return new Response(code, bo.toString("UTF-8"));
            }
        } finally {
            con.disconnect();
        }
    }
}
