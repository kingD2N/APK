package app.kingd2n.extension.updater;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.util.Log;

/**
 * Added to the manifest by the "Update notifier" patch.
 * <p>
 * Android creates the content providers of an app when its process starts, before any activity,
 * so this starts the update checker without hooking any code of the app. It serves no data.
 */
public final class UpdateProvider extends ContentProvider {

    @Override
    public boolean onCreate() {
        try {
            Context context = getContext();
            if (context != null) {
                UpdateChecker.install(context);
            }
        } catch (Throwable t) {
            // Never let the update checker break the app start.
            Log.e(UpdateChecker.TAG, "Failed to start the update checker", t);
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
