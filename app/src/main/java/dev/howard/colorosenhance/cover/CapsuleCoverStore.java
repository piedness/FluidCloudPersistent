package dev.howard.colorosenhance.cover;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import dev.howard.colorosenhance.BuildConfig;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** The user-picked cover of the persistent capsule, kept in app-private storage. */
public final class CapsuleCoverStore {
    private static final String FILE = "persistent_capsule_cover.png";
    private static final String TEMPORARY = FILE + ".tmp";
    /** Album thumbnails never exceed a 96 px slot; 512 keeps a sharp edge on any density. */
    private static final int MAX_SIDE = 512;

    private CapsuleCoverStore() { }

    public static File file(Context context) { return new File(context.getFilesDir(), FILE); }

    public static boolean has(Context context) { return file(context).isFile(); }

    /** Rewrites the stored cover once, so a picker URI never has to stay readable. */
    public static boolean save(Context context, Uri source) {
        Bitmap decoded;
        try {
            var data = ImageDecoder.createSource(context.getContentResolver(), source);
            decoded = ImageDecoder.decodeBitmap(data, (decoder, info, ignored) -> {
                int width = info.getSize().getWidth(), height = info.getSize().getHeight();
                int longest = Math.max(width, height);
                if (longest > MAX_SIDE) {
                    float scale = MAX_SIDE / (float) longest;
                    decoder.setTargetSize(Math.max(1, Math.round(width * scale)),
                            Math.max(1, Math.round(height * scale)));
                }
                // Software bitmaps can be re-encoded; hardware ones cannot.
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
        } catch (Exception | LinkageError unavailable) {
            return false;
        }
        if (decoded == null) return false;
        File target = file(context), temporary = new File(context.getFilesDir(), TEMPORARY);
        try (FileOutputStream out = new FileOutputStream(temporary)) {
            if (!decoded.compress(Bitmap.CompressFormat.PNG, 100, out)) return false;
        } catch (IOException | RuntimeException unavailable) {
            temporary.delete();
            return false;
        } finally {
            decoded.recycle();
        }
        return temporary.renameTo(target) || target.isFile();
    }

    public static void clear(Context context) {
        File target = file(context);
        if (target.isFile()) target.delete();
        File temporary = new File(context.getFilesDir(), TEMPORARY);
        if (temporary.isFile()) temporary.delete();
    }

    /** Monotonic version stamped into the shared preferences; the module reloads on change. */
    public static int revision() {
        long now = System.currentTimeMillis();
        return (int) Math.max(1, now % Integer.MAX_VALUE);
    }

    static String authority() { return BuildConfig.PUBLIC_APPLICATION_ID + ".cover"; }
}
