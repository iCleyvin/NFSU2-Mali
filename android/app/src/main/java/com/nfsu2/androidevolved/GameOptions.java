package com.nfsu2.androidevolved;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Launcher options. GameActivity reads them when the game process starts and hands them to the native
 * runtime before the guest boots; changing one takes effect on the next JUGAR.
 */
final class GameOptions {
    static final class Option {
        final String key, title, defaultValue;
        final String[] values, labels;
        Option(String key, String title, String defaultValue, String[] values, String[] labels) {
            this.key = key; this.title = title; this.defaultValue = defaultValue; this.values = values; this.labels = labels;
        }
        String label(String value) {
            for (int i = 0; i < values.length; i++) if (values[i].equals(value)) return labels[i];
            return value;
        }
    }

    static final String RESOLUTION = "resolution", FPS = "fps", WIDESCREEN = "widescreen", LATENCY = "latency",
            TEXTURES = "textures", MINIMAP = "minimap", LANGUAGE = "language", MODS = "mods";

    static final Option[] ALL = {
            new Option(RESOLUTION, "Resolución interna", "75",
                    new String[] {"100", "117", "125", "133", "720", "75", "50"},
                    new String[] {"Nativa · píxel exacto", "117% · texto algo más fino",
                            "125% · supermuestreo ligero", "133% · supermuestreo medio",
                            "1280×720 · supermuestreo alto (150%)", "75% · equilibrada", "50% · máximo rendimiento"}),
            new Option(FPS, "Límite de FPS", "120",
                    new String[] {"30", "60", "90", "120", "0"},
                    new String[] {"30 FPS · ahorra batería", "60 FPS", "90 FPS", "120 FPS", "Sin límite"}),
            new Option(WIDESCREEN, "Pantalla panorámica", "on",
                    new String[] {"on", "off"},
                    new String[] {"HUD y cámara corregidos", "Original 4:3 estirado"}),
            new Option(MINIMAP, "Minimapa", "top",
                    new String[] {"top", "bottom"},
                    new String[] {"Arriba a la izquierda", "Abajo a la izquierda (original)"}),
            new Option(LATENCY, "Sincronía CPU/GPU", "2",
                    new String[] {"2", "1"},
                    new String[] {"Rendimiento · CPU y GPU en paralelo", "Baja latencia · menos FPS"}),
            new Option(TEXTURES, "Texturas comprimidas", "auto",
                    new String[] {"auto", "cpu"},
                    new String[] {"Automático · GPU si las soporta", "Convertir en CPU · compatibilidad"}),
            new Option(MODS, "Mods (carpeta mods)", "on",
                    new String[] {"on", "off"},
                    new String[] {"Activados · se cargan los de la carpeta mods", "Desactivados · juego original"}),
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
        return prefs(context).getString(LANGUAGE, "Spanish");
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
