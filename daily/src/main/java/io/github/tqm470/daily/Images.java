package io.github.tqm470.daily;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Downsampled, EXIF-rotated bitmap loading off the main thread, with a small memory cache. */
final class Images {

    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> CACHE =
            new LruCache<>((int) Math.min(Runtime.getRuntime().maxMemory() / 8, 48L << 20)) {
                @Override
                protected int sizeOf(String key, Bitmap b) {
                    return b.getAllocationByteCount();
                }
            };

    private Images() {}

    /** Shows `file` in `view`, decoded to roughly `size` pixels on its shorter side. */
    static void load(ImageView view, File file, int size) {
        String key = file.getPath() + "@" + size;
        view.setTag(key);
        Bitmap cached = CACHE.get(key);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        view.setImageDrawable(null);
        POOL.execute(() -> {
            Bitmap b = decode(file, size);
            if (b == null) return;
            CACHE.put(key, b);
            MAIN.post(() -> {
                if (key.equals(view.getTag())) view.setImageBitmap(b);
            });
        });
    }

    static Bitmap decode(File file, int size) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        int sample = 1;
        while (Math.min(o.outWidth, o.outHeight) / (sample * 2) >= size) sample *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        Bitmap b = BitmapFactory.decodeFile(file.getPath(), o);
        if (b == null) return null;
        int degrees = 0;
        try {
            switch (new ExifInterface(file.getPath()).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                case ExifInterface.ORIENTATION_ROTATE_90: degrees = 90; break;
                case ExifInterface.ORIENTATION_ROTATE_180: degrees = 180; break;
                case ExifInterface.ORIENTATION_ROTATE_270: degrees = 270; break;
                default: break;
            }
        } catch (Exception ignored) {
            // Not a JPEG/HEIF with EXIF data: show as is.
        }
        if (degrees == 0) return b;
        Matrix m = new Matrix();
        m.postRotate(degrees);
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }
}
