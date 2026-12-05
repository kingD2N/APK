package app.kingd2n.extension.gboarddefaults;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.lang.reflect.Method;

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

    private static boolean callBoolean(Object target, String name) throws Exception {
        Object value = target.getClass().getMethod(name).invoke(target);
        return value instanceof Boolean && (Boolean) value;
    }

    private static void finish(SharedPreferences marker, String result) {
        marker.edit().putBoolean(KEY_DONE, true).putString(KEY_RESULT, result).commit();
        Log.i(TAG, "Default settings: " + result);
    }
}
