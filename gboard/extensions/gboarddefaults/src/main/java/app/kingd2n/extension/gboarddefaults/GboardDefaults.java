package app.kingd2n.extension.gboarddefaults;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;

/**
 * Restores the bundled Gboard Patches backup once, on a fresh Gboard.
 * <p>
 * The "Ingres default settings" patch makes {@link #getDefaults()} return the JSON backup
 * (format {@code gboard.patches.backup}) and adds {@link DefaultsProvider} to the manifest.
 * The restore itself is done by Gboard Patches' own Backup &amp; Restore code, called by
 * reflection so this extension does not depend on that bundle at build time.
 * <p>
 * Settings the user already made are never overwritten: the restore only runs while the
 * Gboard Patches settings store is still empty. Clearing Gboard's data restores the
 * defaults again.
 * <p>
 * The backup may carry an extra section {@code ingresGboardSettings} with Gboard's own
 * settings (keyboard theme, key borders, toolbar, auto-correction...) in the layout of
 * Gboard Patches' Gboard data backup ({@code settings/default_preferences.json}). It is taken
 * out before the backup goes to Gboard Patches, and each of its keys is written to Gboard's
 * {@code <package>_preferences} only when Gboard does not have that key yet.
 */
public final class GboardDefaults {
    static final String TAG = "kingD2N-Gboard";

    private static final String MARKER_PREFS = "kingd2n_gboard_defaults";
    private static final String KEY_DONE = "done";
    private static final String KEY_RESULT = "result";
    private static final String KEY_ATTEMPTS = "attempts";
    private static final int MAX_ATTEMPTS = 3;

    /** Store of the "Core Patches settings" module (GboardPatchesSettings.PREF_FILE). */
    private static final String PATCHES_CORE_PREFS = "gboard_patches_settings";
    private static final String BACKUP_MANAGER =
            "dev.jason.gboardpatches.extension.backuprestore.GboardPatchesBackupManager";
    /** Extra section with Gboard's own settings, see the class comment. */
    private static final String GBOARD_SETTINGS_SECTION = "ingresGboardSettings";

    private GboardDefaults() {
    }

    /** Replaced by the patch with the bundled JSON backup. */
    public static String getDefaults() {
        return "";
    }

    static void apply(Context context) {
        Context app = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;
        SharedPreferences marker = app.getSharedPreferences(MARKER_PREFS, Context.MODE_PRIVATE);
        if (marker.getBoolean(KEY_DONE, false)) {
            return;
        }
        int attempts = marker.getInt(KEY_ATTEMPTS, 0);
        if (attempts >= MAX_ATTEMPTS) {
            return;
        }

        String json = getDefaults();
        if (json == null || json.isEmpty()) {
            finish(marker, "no bundled defaults");
            return;
        }
        if (!app.getSharedPreferences(PATCHES_CORE_PREFS, Context.MODE_PRIVATE).getAll().isEmpty()) {
            finish(marker, "kept the existing Gboard Patches settings");
            return;
        }

        // Counted before the call: a restore that keeps failing is given up after a few starts.
        marker.edit().putInt(KEY_ATTEMPTS, attempts + 1).commit();
        try {
            json = applyGboardSettings(app, json);
            Class<?> manager = Class.forName(BACKUP_MANAGER, true, app.getClassLoader());
            Method restore = manager.getMethod("restoreBackup", Context.class, String.class);
            Object result = restore.invoke(null, app, json);
            boolean success = callBoolean(result, "isSuccess");
            boolean partial = callBoolean(result, "isPartialSuccess");
            if (success || partial) {
                finish(marker, success ? "restored" : "partly restored");
            } else {
                Log.w(TAG, "Gboard Patches did not restore the default settings");
            }
        } catch (ClassNotFoundException missing) {
            finish(marker, "Gboard Patches is not in this APK");
        } catch (Throwable failure) {
            Log.w(TAG, "Restoring the default settings failed", failure);
        }
    }

    /**
     * Writes the {@code ingresGboardSettings} section into Gboard's own preferences and returns
     * the backup without it. Keys Gboard already has are left alone.
     */
    private static String applyGboardSettings(Context app, String json) {
        JSONObject root;
        JSONObject settings;
        try {
            root = new JSONObject(json);
            JSONObject sections = root.optJSONObject("sections");
            settings = sections == null ? null
                    : (JSONObject) sections.remove(GBOARD_SETTINGS_SECTION);
        } catch (Throwable unreadable) {
            Log.w(TAG, "The bundled defaults are not valid JSON", unreadable);
            return json;
        }
        if (settings == null) {
            return json;
        }
        int written = 0;
        try {
            String name = app.getPackageName() + "_preferences";
            JSONArray stores = settings.optJSONArray("stores");
            for (int i = 0; stores != null && i < stores.length(); i++) {
                JSONObject store = stores.getJSONObject(i);
                Context target = "device_protected".equals(store.optString("storage"))
                        && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                        ? app.createDeviceProtectedStorageContext() : app;
                SharedPreferences prefs = target.getSharedPreferences(name, Context.MODE_PRIVATE);
                SharedPreferences.Editor editor = prefs.edit();
                JSONArray entries = store.optJSONArray("entries");
                for (int j = 0; entries != null && j < entries.length(); j++) {
                    JSONObject item = entries.getJSONObject(j);
                    String key = item.getString("key");
                    if (prefs.contains(key)) {
                        continue;
                    }
                    switch (item.getString("type")) {
                        case "boolean":
                            editor.putBoolean(key, item.getBoolean("value"));
                            break;
                        case "int":
                            editor.putInt(key, Integer.parseInt(item.getString("value")));
                            break;
                        case "long":
                            editor.putLong(key, Long.parseLong(item.getString("value")));
                            break;
                        case "float_bits":
                            editor.putFloat(key, Float.intBitsToFloat(
                                    Integer.parseInt(item.getString("value"))));
                            break;
                        case "string":
                            editor.putString(key, item.getString("value"));
                            break;
                        case "string_set": {
                            JSONArray values = item.getJSONArray("value");
                            Set<String> set = new HashSet<>();
                            for (int k = 0; k < values.length(); k++) {
                                set.add(values.getString(k));
                            }
                            editor.putStringSet(key, set);
                            break;
                        }
                        default:
                            continue;
                    }
                    written++;
                }
                editor.commit();
            }
            Log.i(TAG, "Gboard settings: " + written + " default(s) written");
        } catch (Throwable failure) {
            Log.w(TAG, "Writing the Gboard settings failed", failure);
        }
        return root.toString();
    }

    private static boolean callBoolean(Object target, String name) throws Exception {
        Object value = target.getClass().getMethod(name).invoke(target);
        return value instanceof Boolean && (Boolean) value;
    }

    private static void finish(SharedPreferences marker, String result) {
        marker.edit().putBoolean(KEY_DONE, true).putString(KEY_RESULT, result).commit();
        Log.i(TAG, "Default settings: " + result);
    }
}
