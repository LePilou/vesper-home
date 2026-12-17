package com.vesper.home;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Small helpers shared by the whole launcher. Sizes are written in "design units" on a 1280x720 board. */
final class U {
    static float k = 1.5f;
    static int W = 1920, H = 1080;

    static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** Separate pools so slow ADB timeouts or GIF decoding never starve API calls or posters. */
    static final ExecutorService IO = Executors.newFixedThreadPool(4);
    static final ExecutorService IMG = Executors.newFixedThreadPool(3);
    static final ExecutorService ADB = Executors.newSingleThreadExecutor();
    static final ExecutorService BLUR = Executors.newSingleThreadExecutor();
    /** A backdrop that just came in: its colour and brightness, off the main thread and never behind a download. */
    static final ExecutorService ART = Executors.newSingleThreadExecutor();

    static final Typeface THIN = Typeface.create("sans-serif-thin", Typeface.NORMAL);
    static final Typeface LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    static final Typeface REG = Typeface.create("sans-serif", Typeface.NORMAL);
    static final Typeface MED = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    static final Typeface COND = Typeface.create("sans-serif-condensed", Typeface.BOLD);

    // Preference keys
    static final String P_AMBIENT_MIN = "ambient_min";
    static final String P_HERO_SECS = "hero_secs";
    static final String P_HERO_FILL = "hero_fill";
    static final String P_NAME = "name";
    static final String P_GREET = "greet";
    static final String P_APPS_FIRST = "apps_first";
    static final String P_CINEMA_DOCK = "cinema_dock";
    static final String P_BRIGHT_SVC = "bright_svc";
    static final String P_AMBIENT_ART = "ambient_art";
    static final String P_AMBIENT_CLOCK = "ambient_clock";
    static final String P_QUIET_NETFLIX = "quiet_netflix";
    /** Home shows its HDMI button (on a TV with HDMI inputs); TV-wide, 1.7.0. */
    static final String P_HDMI_BUTTON = "hdmi_button";
    /** 1.7.0: apps that may not fill in Continue watching (and Home's picks) under "Fill in from other apps", one
     *  package per line. Empty: every app may, as before. TV-wide, like the switch itself. */
    static final String P_FILL_OFF = "fill_off";
    static final String P_TMDB_LANG = "tmdb_lang";
    static final String P_TMDB_REGION = "tmdb_region";
    static final String P_CW_HIDDEN = "cw_hidden_v1";
    static final String P_FY_ON = "fy_on";
    static final String P_FY_CACHE = "fy_cache_v1";
    static final String P_FY_HIDDEN = "fy_hidden_v1";
    /** The Watchlist shelf shows For you instead of saved titles (flipped by the switch tile). */
    static final String P_WL_FY = "wl_fy";
    static final String P_SPOT_TYPE = "spot_type";
    static final String P_SPOT_MIN_RATING = "spot_min_rating";
    static final String P_SPOT_REFRESH = "spot_refresh_min";
    static final String P_SPOT_MIX_FY = "spot_mix_fy";
    /** Reduced motion (1.6.0, per profile): no gliding ring, card zoom, sliding shelves, smooth row scrolling or drifting backdrop. */
    static final String P_REDUCED_MOTION = "reduced_motion";
    static final String P_CLOCK_24H = "clock_24h";
    /** The welcome when the TV starts (1.6.0, IntroSky). Shared by every profile: it shows before one is picked. */
    static final String P_INTRO = "intro_on";
    static final String P_TEMP_F = "temp_f";
    static final String P_WX_REV = "wx_rev";
    static final String P_DOCK_ORDER = "dock_order";
    static final String P_ATMOSPHERE = "atmosphere";
    static final String P_POSTER_LABELS = "poster_labels";
    static final String P_ICON_REV = "icon_rev";
    static final String P_AUTO_UPD_CHECK = "auto_upd_check";
    static final String P_PROFILES = "profiles_v1";
    static final String P_PROFILE_ACTIVE = "profile_active";
    static final String P_PROFILE_REV = "profile_rev";
    static final String P_PROFILE_WAKE = "profile_wake";
    static final String P_CW_OWNERS = "cw_owners_v1";
    static final String P_CW_SEEN = "cw_seen_v1";

    /**
     * Fork Pilou: historical name. The "app" of a title Vesper found itself (TMDB, For you, the Watchlist): it opens
     * in the player. The value is upstream's (Nuvio Arc's package) and stays: saved keys (hidden Continue watching
     * titles, For you) are made with it. Nuvio itself is no longer opened or detected.
     */
    static final String NUVIO = "com.nuvio.tv.test";
    /** Fork Pilou: Wholphin (Jellyfin client for Android TV) is the only player Home offers. */
    static final String WHOLPHIN = "com.github.damontecres.wholphin";

    private U() {}

    static boolean isXgimi() {
        return Build.MANUFACTURER != null && Build.MANUFACTURER.toLowerCase(Locale.ROOT).contains("xgimi");
    }

    private static Boolean lowRam;
    private static long totalMem;
    static final long LOW_RAM_BYTES = 1600L << 20;
    /** Under this (as Android reports it), a TV that isn't low-RAM has about 2 GB: see {@link #midRam}. */
    static final long MID_RAM_BYTES = 2300L << 20;

    /**
     * A TV with under 2 GB of memory (Fire TV Sticks with 1 or 1.5 GB, Chromecast with Google TV HD) or one Android
     * calls low-RAM. Home keeps less in memory there: a smaller picture cache, and its pictures go while a film plays.
     * Android leaves memory the system keeps for itself out of totalMem, so a 2 GB TV reports a little under 2 GB
     * and a 1.5 GB one a little under 1.5: hence the cut at 1.6 GB, which keeps 2 GB TVs out.
     */
    static boolean lowRam(Context c) {
        if (lowRam == null) {
            boolean low = true;
            try {
                android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
                android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                totalMem = mi.totalMem;
                low = am.isLowRamDevice() || mi.totalMem < LOW_RAM_BYTES;
            } catch (Throwable ignored) {}
            lowRam = low;
        }
        return lowRam;
    }

    /**
     * A TV with about 2 GB of memory that isn't low-RAM (a Fire TV Stick 4K Max, say): a middle-sized picture cache
     * there (see Img.Budget), where a 3 GB Shield keeps the full one.
     */
    static boolean midRam(Context c) {
        return !lowRam(c) && totalMem > 0 && totalMem < MID_RAM_BYTES;
    }

    static boolean isShield() {
        return Build.MANUFACTURER != null && Build.MANUFACTURER.toLowerCase(Locale.ROOT).contains("nvidia");
    }

    static String deviceLabel() {
        if (isXgimi()) return "XGIMI";
        if (isShield()) return "NVIDIA Shield";
        return "Android TV";
    }

    /** Converts Celsius from Open-Meteo to the user's preferred unit. */
    static String formatTemp(Context c, int tempC) {
        return WeatherGlyph.formatTemp(tempC, prefs(c).getBoolean(P_TEMP_F, false));
    }

    /**
     * All installed playback apps supported by "Open with…". Fork Pilou: Wholphin only (upstream: Nuvio forks +
     * Stremio, no longer opened at all). One player: the menus show no "Open with…".
     */
    static List<String> installedPlayerPkgs(Context c) {
        List<String> all = new ArrayList<>();
        if (isInstalled(c.getPackageManager(), WHOLPHIN)) all.add(WHOLPHIN);
        return all;
    }

    static boolean isWholphinPkg(String pkg) {
        return WHOLPHIN.equals(pkg);
    }

    /** Playback app for "Open in …". Fork Pilou: always Wholphin, whatever an older setting or a restored backup says. */
    static String playerPkg(Context c) {
        return WHOLPHIN;
    }

    /** An app's name as Android shows it (Wholphin's: "Wholphin" when it isn't installed); else the package name. */
    static String playerLabel(Context c, String pkg) {
        if (c != null && pkg != null) {
            try {
                PackageManager pm = c.getPackageManager();
                CharSequence lab = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
                if (lab != null && lab.toString().trim().length() > 0) return lab.toString().trim();
            } catch (Throwable ignored) {}
        }
        if (isWholphinPkg(pkg)) return "Wholphin";
        return pkg == null ? "" : pkg;
    }

    static boolean isInstalled(PackageManager pm, String pkg) {
        try {
            pm.getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean isValidNextDnsId(String id) {
        return id != null && id.matches("[a-zA-Z0-9_-]{4,16}");
    }

    /**
     * The Netflix button on the SHIELD remote. NVIDIA's system handles it (see HomeButtonService), and
     * Vesper has no use for it. Every Vesper screen swallows it: a key no screen takes is turned by
     * Android into an OK press, which would open or start whatever has focus.
     */
    static boolean isNetflixButton(KeyEvent e) {
        return e.getKeyCode() == KeyEvent.KEYCODE_BUTTON_12;
    }

    static boolean isValidPackageName(String pkg) {
        return pkg != null && pkg.matches("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+");
    }

    static void init(Activity a) {
        Screens.watch(a.getApplication()); // every screen calls this first: counts what's on the TV (see Screens)
        measure(a.getWindowManager().getDefaultDisplay());
    }

    /** The screen's size for something that isn't one of Vesper's screens (the screensaver): no counting. */
    static void initScreen(Context c) {
        measure(((android.view.WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay());
    }

    private static void measure(android.view.Display display) {
        DisplayMetrics dm = new DisplayMetrics();
        display.getRealMetrics(dm);
        W = Math.max(dm.widthPixels, dm.heightPixels);
        H = Math.min(dm.widthPixels, dm.heightPixels);
        k = W / 1280f;
    }

    static int s(float v) { return Math.round(v * k); }
    static float f(float v) { return v * k; }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("home", Context.MODE_PRIVATE);
    }

    static TextView text(Context c, String s, float size, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, f(size));
        t.setTextColor(color);
        int w = tf == THIN || tf == LIGHT ? 300 : tf == MED ? 600 : tf == BOLD ? 800 : tf == COND ? 700 : 450;
        t.setTypeface(V.font(c, w));
        t.setIncludeFontPadding(false);
        return t;
    }

    static int alpha(int color, float a) {
        return Color.argb(Math.round(Math.max(0, Math.min(1, a)) * 255), Color.red(color), Color.green(color), Color.blue(color));
    }

    static int mix(int a, int b, float t) {
        return Color.argb(
                Math.round(Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t),
                Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    static GradientDrawable round(int color, float radiusUnits) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(f(radiusUnits));
        return g;
    }

    static GradientDrawable ring(int fill, int stroke, float strokeUnits, float radiusUnits) {
        GradientDrawable g = round(fill, radiusUnits);
        g.setStroke(Math.max(1, s(strokeUnits)), stroke);
        return g;
    }

    static FrameLayout.LayoutParams flp(int w, int h, int gravity) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w, h);
        p.gravity = gravity;
        return p;
    }

    static FrameLayout.LayoutParams flp(int w, int h, int gravity, float l, float t, float r, float b) {
        FrameLayout.LayoutParams p = flp(w, h, gravity);
        p.setMargins(s(l), s(t), s(r), s(b));
        return p;
    }

    static LinearLayout.LayoutParams llp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    static LinearLayout.LayoutParams llp(int w, int h, float l, float t, float r, float b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(s(l), s(t), s(r), s(b));
        return p;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static final int WRAP = FrameLayout.LayoutParams.WRAP_CONTENT;
    static final int MATCH = FrameLayout.LayoutParams.MATCH_PARENT;

    static void gone(View v, boolean gone) { if (v != null) v.setVisibility(gone ? View.GONE : View.VISIBLE); }

}
