package com.nfsu2.androidevolved;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Launcher options. GameActivity reads them when the game process starts and hands them to the native
 * runtime before the guest boots; changing one takes effect on the next JUGAR.
 */
final class GameOptions {
    static final class Option {
        final String key, defaultValue;
        final int titleId;
        final String[] values;
        final int[] labelIds;
        Option(String key, int titleId, String defaultValue, String[] values, int[] labelIds) {
            this.key = key; this.titleId = titleId; this.defaultValue = defaultValue; this.values = values; this.labelIds = labelIds;
        }
        String title(Context context) { return context.getString(titleId); }
        String label(Context context, String value) {
            for (int i = 0; i < values.length; i++) if (values[i].equals(value)) return context.getString(labelIds[i]);
            return value;
        }
        String[] labels(Context context) {
            String[] labels = new String[labelIds.length];
            for (int i = 0; i < labels.length; i++) labels[i] = context.getString(labelIds[i]);
            return labels;
        }
    }

    static final String RESOLUTION = "resolution", FPS = "fps", WIDESCREEN = "widescreen", LATENCY = "latency",
            TEXTURES = "textures", MINIMAP = "minimap", LANGUAGE = "language", MODS = "mods", METER = "meter", METER_SIZE = "meter_size";

    static final Option[] ALL = {
            new Option(RESOLUTION, R.string.opt_resolution, "75",
                    new String[] {"100", "117", "125", "133", "720", "75", "50"},
                    new int[] {R.string.opt_resolution_100, R.string.opt_resolution_117,
                            R.string.opt_resolution_125, R.string.opt_resolution_133,
                            R.string.opt_resolution_720, R.string.opt_resolution_75, R.string.opt_resolution_50}),
            // No frame limit unless the player picks one: a cap hides what the phone can do.
            new Option(FPS, R.string.opt_fps, "0",
                    new String[] {"30", "60", "90", "120", "0"},
                    new int[] {R.string.opt_fps_30, R.string.opt_fps_60, R.string.opt_fps_90, R.string.opt_fps_120, R.string.opt_fps_0}),
            new Option(WIDESCREEN, R.string.opt_widescreen, "on",
                    new String[] {"on", "off"},
                    new int[] {R.string.opt_widescreen_on, R.string.opt_widescreen_off}),
            new Option(MINIMAP, R.string.opt_minimap, "top",
                    new String[] {"top", "bottom"},
                    new int[] {R.string.opt_minimap_top, R.string.opt_minimap_bottom}),
            new Option(LATENCY, R.string.opt_latency, "2",
                    new String[] {"2", "1"},
                    new int[] {R.string.opt_latency_2, R.string.opt_latency_1}),
            new Option(TEXTURES, R.string.opt_textures, "auto",
                    new String[] {"auto", "cpu"},
                    new int[] {R.string.opt_textures_auto, R.string.opt_textures_cpu}),
            new Option(METER, R.string.opt_meter, "off",
                    new String[] {"off", "small", "line", "box"},
                    new int[] {R.string.opt_meter_off, R.string.opt_meter_small, R.string.opt_meter_line, R.string.opt_meter_box}),
            new Option(METER_SIZE, R.string.meter_size, MeterView.SIZES[0], MeterView.SIZES,
                    new int[] {R.string.meter_size_normal, R.string.meter_size_large, R.string.meter_size_largest}),
            new Option(MODS, R.string.opt_mods, "on",
                    new String[] {"on", "off"},
                    new int[] {R.string.opt_mods_on, R.string.opt_mods_off}),
    };

    private static final String PREFS = "nfsu2_game";

    private GameOptions() {}

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static Option find(String key) {
        for (Option o : ALL) if (o.key.equals(key)) return o;
        throw new IllegalArgumentException(key);
    }

    static String get(Context context, String key) {
        Option o = find(key);
        String value = prefs(context).getString(key, o.defaultValue);
        for (String allowed : o.values) if (allowed.equals(value)) return value;
        return o.defaultValue;
    }

    static void set(Context context, String key, String value) {
        prefs(context).edit().putString(key, value).apply();
    }

    // Options > Meter position (MeterPlacement): one of its nine places or CUSTOM, and for CUSTOM where the player put it.
    static final String METER_PLACE = "meter_place", METER_SPOT = "meter_spot";

    static String meterPlace(Context context) { return prefs(context).getString(METER_PLACE, null); }

    static String meterSpot(Context context) { return prefs(context).getString(METER_SPOT, null); }

    /** Where the chosen meter goes: the saved place, or where its design always was. */
    static MeterPlacement meterPlacement(Context context) {
        return MeterPlacement.of(get(context, METER), meterPlace(context), meterSpot(context));
    }

    /** Saves the meter's place ({@code spot}: where it is, for CUSTOM; otherwise null) at once. False if Android could not. */
    static boolean saveMeterPlace(Context context, String place, String spot) {
        SharedPreferences.Editor edit = prefs(context).edit().putString(METER_PLACE, place);
        if (spot != null) edit.putString(METER_SPOT, spot);
        return edit.commit();
    }

    static final String ONLINE_SERVER = "online_server", DEFAULT_ONLINE_SERVER = "eahub.eu";

    /** EA Nation replacement server: the game's *.ea.com hosts resolve to this name or IPv4 address. */
    static String onlineServer(Context context) {
        String value = prefs(context).getString(ONLINE_SERVER, DEFAULT_ONLINE_SERVER);
        return validServer(value) ? value : DEFAULT_ONLINE_SERVER;
    }

    static boolean validServer(String value) {
        return value != null && value.length() <= 253 && value.matches("[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?(\\.[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?)*");
    }

    /** The game's language folder name (LANGUAGES/<file>.bin) chosen in the launcher. */
    static String language(Context context) {
        String chosen = prefs(context).getString(LANGUAGE, null);
        if (chosen != null) return chosen;
        // never chosen (a game prepared by an older build): Spanish if it is there, else a language that is
        java.util.List<GameFiles.Language> installed = GameFiles.installed(context);
        for (GameFiles.Language language : installed) if (language.guest.equals("Spanish")) return language.guest;
        return installed.isEmpty() ? "Spanish" : installed.get(0).guest;
    }

    // The player's copy the game was prepared from (a folder, or a ZIP or disc image), kept with Android's lasting
    // permission so a language file can be taken from it later without asking again.
    static final String SOURCE = "game_source", SOURCE_FILE = "game_source_file";

    static android.net.Uri source(Context context) {
        String uri = prefs(context).getString(SOURCE, null);
        return uri == null ? null : android.net.Uri.parse(uri);
    }

    static boolean sourceIsFile(Context context) { return prefs(context).getBoolean(SOURCE_FILE, false); }

    static void rememberSource(Context context, android.net.Uri source, boolean file) {
        prefs(context).edit().putString(SOURCE, source.toString()).putBoolean(SOURCE_FILE, file).apply();
    }

    /** Render size for the selected resolution on a display of width × height (landscape). */
    static int[] renderSize(Context context, int width, int height) {
        String value = get(context, RESOLUTION);
        if (value.equals("720")) return new int[] {1280, 720};
        float scale = Integer.parseInt(value) / 100f;
        return new int[] {Math.round(width * scale / 2f) * 2, Math.round(height * scale / 2f) * 2};
    }

    /** Render size for the game window: the display minus the camera cutout, which the window does not cover. */
    static int[] renderSize(android.app.Activity activity) {
        android.util.DisplayMetrics metrics = new android.util.DisplayMetrics();
        android.view.Display display = activity.getWindowManager().getDefaultDisplay();
        display.getRealMetrics(metrics);
        int width = metrics.widthPixels, height = metrics.heightPixels;
        android.view.DisplayCutout cutout = display.getCutout();
        if (cutout != null) {
            width -= cutout.getSafeInsetLeft() + cutout.getSafeInsetRight();
            height -= cutout.getSafeInsetTop() + cutout.getSafeInsetBottom();
        }
        return renderSize(activity, Math.max(width, height), Math.min(width, height));
    }
}
