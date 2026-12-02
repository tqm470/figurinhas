package io.github.tqm470.daily;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Exposes exactly one file, cache/camera/shot.jpg, so the camera app can write a new photo into it.
 * A tiny stand-in for AndroidX FileProvider. Not exported; access is granted per intent.
 */
public final class CameraProvider extends ContentProvider {

    static final String FILE = "shot.jpg";

    static File shotFile(android.content.Context c) {
        File dir = new File(c.getCacheDir(), "camera");
        dir.mkdirs();
        return new File(dir, FILE);
    }

    static Uri shotUri(android.content.Context c) {
        return Uri.parse("content://" + c.getPackageName() + ".camera/" + FILE);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!FILE.equals(uri.getLastPathSegment())) throw new FileNotFoundException(uri.toString());
        return ParcelFileDescriptor.open(shotFile(getContext()), ParcelFileDescriptor.parseMode(mode));
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        // Some camera apps ask for the name/size before writing.
        MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        c.addRow(new Object[]{FILE, shotFile(getContext()).length()});
        return c;
    }

    @Override
    public String getType(Uri uri) {
        return "image/jpeg";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] args) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] args) {
        return 0;
    }
}
