package app.kingd2n.extension.gboarddefaults;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.util.Log;

/**
 * Added to the manifest by the "Ingres default settings" patch.
 * <p>
 * Android creates the content providers of an app when its process starts, before the
 * application and the keyboard service, so the default settings are in place before Gboard
 * reads them, without hooking any code of the app. It serves no data.
 */
public final class DefaultsProvider extends ContentProvider {

    @Override
    public boolean onCreate() {
        try {
            Context context = getContext();
            if (context != null) {
                GboardDefaults.apply(context);
            }
        } catch (Throwable t) {
            // Never let the defaults break the keyboard start.
            Log.e(GboardDefaults.TAG, "Failed to apply the default settings", t);
        }
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
