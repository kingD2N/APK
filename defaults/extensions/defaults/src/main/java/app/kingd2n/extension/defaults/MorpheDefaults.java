package app.kingd2n.extension.defaults;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONObject;

import java.lang.reflect.Method;

/**
 * Applies kingD2N's exported Morphe settings as the defaults, once, on the first run after a fresh
 * install.
 * <p>
 * The "Ingres default settings" patch makes {@link #getDefaults()} return a JSON object keyed by
 * package name ({@code {"com.google.android.youtube": {...}, "com.google.android.apps.youtube.music":
 * {...}}}) and adds {@link DefaultsProvider} to the manifest.
 * <p>
 * The apply reuses Morphe's own importer {@code Setting.importFromJSON(Context, String)} by
 * reflection, so every setting gets its correct type. That import is a full replace (it also resets
 * settings the text does not list), which is why it runs only once, on a fresh app: a marker in a
 * separate preferences file is set after a successful import and never cleared, so the user's own
 * later changes are never overwritten. Clearing the app's data brings the defaults back.
 * <p>
 * It is scheduled a few seconds after the process starts so Morphe's settings are loaded first;
 * if the import did not actually change anything (settings not loaded yet), the marker is not set
 * and it is tried again on a later run.
 */
public final class MorpheDefaults {
    static final String TAG = "kingD2N-Defaults";

    private static final String SETTING_CLASS = "app.morphe.extension.shared.settings.Setting";
    private static final String MARKER_PREFS = "kingd2n_morphe_defaults";
    private static final String KEY_DONE = "done";
    private static final String KEY_RESULT = "result";
    private static final String KEY_ATTEMPTS = "attempts";
    private static final String MUSIC_PACKAGE = "com.google.android.apps.youtube.music";
    private static final String SHARED_SETTINGS_CLASS = "app.morphe.extension.shared.settings.SharedYouTubeSettings";
    private static final String MUSIC_SETTINGS_CLASS = "app.morphe.extension.music.settings.Settings";
    private static final String BROKEN_CLIENT = "VISIONOS_1_02";
    private static final String KEY_SPOOF_FIXED = "spoof_visionos_off";
    private static final int MAX_ATTEMPTS = 5;
    private static final String KEY_RETRIED = "retried";
    private static final String GAVE_UP = "gave up";
    private static final long DELAY_MS = 6000L;

    private MorpheDefaults() {
    }

    /** Replaced by the patch with the bundled JSON (keyed by package name). */
    public static String getDefaults() {
        return "";
    }

    private static boolean scheduled;

    /**
     * Dipanggil patch di awal Application.onCreate milik app. Inilah yang menjalankan defaults saat
     * APK di-mount root di atas aplikasi stok: sistem hanya mengenal manifest stok, jadi
     * {@link DefaultsProvider} tidak pernah dibuat. Bila keduanya jalan, panggilan kedua diabaikan.
     */
    public static void onApplicationCreate(Context context) {
        try {
            schedule(context);
        } catch (Throwable t) {
            Log.e(TAG, "Failed to schedule default settings", t);
        }
    }

    static synchronized void schedule(Context context) {
        if (scheduled) {
            return;
        }
        scheduled = true;
        final Context app = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;

        SharedPreferences marker = app.getSharedPreferences(MARKER_PREFS, Context.MODE_PRIVATE);
        // Versi lama selalu gagal mengimpor (lihat applyNow) lalu menyerah: beri satu kesempatan lagi.
        if (marker.getString(KEY_RESULT, "").startsWith(GAVE_UP) && !marker.getBoolean(KEY_RETRIED, false)) {
            marker.edit().putBoolean(KEY_RETRIED, true).remove(KEY_DONE).remove(KEY_RESULT)
                    .putInt(KEY_ATTEMPTS, 1).commit();
        }
        if (marker.getBoolean(KEY_DONE, false)) {
            // Pemasangan lama: setelan bawaannya sudah dipasang dulu, jadi hanya klien rusaknya yang dibetulkan.
            if (MUSIC_PACKAGE.equals(app.getPackageName()) && !marker.getBoolean(KEY_SPOOF_FIXED, false)) {
                new Handler(Looper.getMainLooper()).postDelayed(() -> turnOffBrokenSpoof(app, marker), DELAY_MS);
            }
            return;
        }

        final String settings = settingsForThisApp(app);
        if (settings == null) {
            finish(marker, "no bundled defaults for " + app.getPackageName());
            return;
        }

        // Beri waktu Morphe memuat setelannya dulu, lalu impor di thread utama.
        new Handler(Looper.getMainLooper()).postDelayed(() -> applyNow(app, marker, settings), DELAY_MS);
    }

    /** The settings object for this package, as a JSON string, or null if there is none. */
    private static String settingsForThisApp(Context app) {
        String json = getDefaults();
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            JSONObject root = new JSONObject(json);
            JSONObject mine = root.optJSONObject(app.getPackageName());
            return mine == null ? null : mine.toString();
        } catch (Throwable unreadable) {
            Log.w(TAG, "The bundled defaults are not valid JSON", unreadable);
            return null;
        }
    }

    private static void applyNow(Context app, SharedPreferences marker, String settings) {
        if (marker.getBoolean(KEY_DONE, false)) {
            return;
        }
        int attempts = marker.getInt(KEY_ATTEMPTS, 0);
        if (attempts >= MAX_ATTEMPTS) {
            finish(marker, GAVE_UP + " after " + attempts + " attempts");
            return;
        }
        marker.edit().putInt(KEY_ATTEMPTS, attempts + 1).commit();

        try {
            Class<?> setting = Class.forName(SETTING_CLASS, true, app.getClassLoader());
            Method importFromJson = find(setting, "importFromJSON", 2);
            if (importFromJson == null) {
                finish(marker, "Morphe importer not found");
                return;
            }

            // Jangan tandai selesai bila impor tidak benar-benar mengubah apa pun (setelan Morphe
            // belum dimuat): biar dicoba lagi di run berikutnya.
            String before = exportJson(setting, app);
            // Bukan run pertama dan pengguna sudah mengubah setelannya sendiri: jangan ditimpa.
            if (attempts > 0 && before != null && before.contains(":")) {
                finish(marker, "kept the user's own settings");
                return;
            }

            // Morphe meminta Activity (boleh null, hanya untuk dialog). Context aplikasi ditolak refleksi.
            Object dialogContext = importFromJson.getParameterTypes()[0].isInstance(app) ? app : null;
            importFromJson.setAccessible(true);
            importFromJson.invoke(null, dialogContext, settings);

            String after = exportJson(setting, app);
            if (before == null || after == null || !before.equals(after)) {
                finish(marker, "imported");
            } else {
                Log.i(TAG, "Nothing changed yet (settings not loaded), will retry next run");
            }
        } catch (ClassNotFoundException noMorphe) {
            finish(marker, "Morphe settings class not in this app");
        } catch (Throwable failure) {
            Log.w(TAG, "Applying default settings failed", failure);
        }
    }

    /**
     * Since December 2026 YouTube cuts the streams of the visionOS client after about a minute. Earlier
     * defaults selected that client. Mounted over the stock app the real Google Play services give a
     * valid token, so spoofing is not needed: it is turned off once, only if that client is still
     * selected. Takes effect on the next start of the app; a later choice of the user is kept.
     */
    private static void turnOffBrokenSpoof(Context app, SharedPreferences marker) {
        try {
            ClassLoader loader = app.getClassLoader();
            Object spoof = Class.forName(SHARED_SETTINGS_CLASS, true, loader)
                    .getField("SPOOF_VIDEO_STREAMS").get(null);
            Object client = Class.forName(MUSIC_SETTINGS_CLASS, true, loader)
                    .getField("SPOOF_VIDEO_STREAMS_CLIENT_TYPE").get(null);
            Object selected = client.getClass().getMethod("get").invoke(client);
            boolean broken = selected instanceof Enum && BROKEN_CLIENT.equals(((Enum<?>) selected).name());
            if (broken && Boolean.TRUE.equals(spoof.getClass().getMethod("get").invoke(spoof))) {
                spoof.getClass().getMethod("save", Object.class).invoke(spoof, false);
                Log.i(TAG, "Spoof video streams turned off (visionOS client stops after a minute)");
            }
            marker.edit().putBoolean(KEY_SPOOF_FIXED, true).commit();
        } catch (Throwable failure) {
            Log.w(TAG, "Checking the spoof client failed", failure);
        }
    }

    /** {@code Setting.exportToJson(null)}, or null if it cannot be read. */
    private static String exportJson(Class<?> setting, Context app) {
        try {
            Method export = find(setting, "exportToJson", 1);
            if (export == null) {
                return null;
            }
            export.setAccessible(true);
            Object result = export.invoke(null, new Object[]{null});
            return result == null ? null : result.toString();
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** First accessible static method of {@code type} with {@code name} and {@code params} params. */
    private static Method find(Class<?> type, String name, int params) {
        for (Method m : type.getDeclaredMethods()) {
            if (m.getName().equals(name) && m.getParameterTypes().length == params) {
                return m;
            }
        }
        return null;
    }

    private static void finish(SharedPreferences marker, String result) {
        marker.edit().putBoolean(KEY_DONE, true).putString(KEY_RESULT, result).commit();
        Log.i(TAG, "Default settings: " + result);
    }
}
