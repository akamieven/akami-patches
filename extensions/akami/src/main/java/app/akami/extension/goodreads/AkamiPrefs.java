package app.akami.extension.goodreads;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;

/** Small wrapper around the SharedPreferences file that stores Akami's settings. */
public final class AkamiPrefs {
    private static final String PREFS = "akami_settings";

    public static final String KEY_FONT_ENABLED = "font_enabled";
    public static final String KEY_FONT_NAME = "font_name";

    public static final String KEY_COVER_HD = "cover_hd";
    public static final String KEY_COVER_SAVE = "cover_save";
    public static final String KEY_COVER_MENU = "cover_menu";
    public static final String KEY_COVER_DIR_URI = "cover_dir_uri";
    public static final String KEY_COVER_DIR_NAME = "cover_dir_name";

    private AkamiPrefs() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean getBoolean(Context context, String key, boolean def) {
        return prefs(context).getBoolean(key, def);
    }

    public static void setBoolean(Context context, String key, boolean value) {
        prefs(context).edit().putBoolean(key, value).apply();
    }

    public static String getString(Context context, String key, String def) {
        return prefs(context).getString(key, def);
    }

    public static void setString(Context context, String key, String value) {
        prefs(context).edit().putString(key, value).apply();
    }

    /** Where the chosen font file is stored (inside the app's private storage). */
    public static File fontFile(Context context) {
        return new File(context.getFilesDir(), "akami_font.bin");
    }
}
