package dev.howard.colorosenhance.cover;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.ParcelFileDescriptor;
import android.os.Process;
import java.io.File;
import java.io.FileNotFoundException;

/**
 * Read-only access to the uploaded cover for SystemUI. Only the system process, the SystemUI
 * package and this app can open it, so the picture never becomes readable by unrelated apps.
 */
public final class CapsuleCoverProvider extends ContentProvider {
    private static final String SEGMENT = "cover";
    /** The only injected host that draws the uploaded cover. */
    private static final String HOST = "com.android.systemui";

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!SEGMENT.equals(uri.getLastPathSegment())) throw new FileNotFoundException("Unknown cover");
        if (!allowed()) throw new FileNotFoundException("Denied");
        Context context = getContext();
        if (context == null) throw new FileNotFoundException("Unavailable");
        File file = CapsuleCoverStore.file(context);
        if (!file.isFile()) throw new FileNotFoundException("No cover");
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    private boolean allowed() {
        int uid = Binder.getCallingUid();
        if (uid == Process.SYSTEM_UID || uid == Process.myUid() || uid == Process.ROOT_UID) return true;
        // ColorOS builds do not all run SystemUI under the shared system uid, so the host
        // package is resolved instead of assuming a single uid.
        Context context = getContext();
        if (context == null) return false;
        try {
            ApplicationInfo host = context.getPackageManager().getApplicationInfo(HOST, 0);
            return host.uid == uid
                    && (host.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
        } catch (PackageManager.NameNotFoundException missing) {
            return false;
        }
    }

    @Override public String getType(Uri uri) {
        return SEGMENT.equals(uri.getLastPathSegment()) ? "image/png" : null;
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        return null;
    }

    @Override public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("Read-only cover");
    }

    @Override public int delete(Uri uri, String selection, String[] args) {
        throw new UnsupportedOperationException("Read-only cover");
    }

    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) {
        throw new UnsupportedOperationException("Read-only cover");
    }
}
