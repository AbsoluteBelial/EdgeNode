package com.op12.workstation.data;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

/** Zero-AndroidX read-only ContentProvider serving the downloaded EdgeNode update APK to PackageInstaller. */
public final class UpdateApkProvider extends ContentProvider {
    public static final String AUTHORITY = "com.op12.workstation.apk";
    public static final String APK_NAME = "edgenode-update.apk";

    public static Uri contentUri() {
        return Uri.parse("content://" + AUTHORITY + "/" + APK_NAME);
    }

    public static File apkFile(Context ctx) {
        return new File(ctx.getCacheDir(), APK_NAME);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        Context ctx = getContext();
        if (ctx == null || uri == null || !("/" + APK_NAME).equals(uri.getPath())) {
            throw new FileNotFoundException("Invalid APK URI");
        }
        File f = apkFile(ctx);
        if (!f.exists()) throw new FileNotFoundException("Update APK missing");
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return "application/vnd.android.package-archive";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String s, String[] sa, String so) {
        Context ctx = getContext();
        File f = ctx != null ? apkFile(ctx) : null;
        MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        if (f != null && f.exists()) {
            c.addRow(new Object[]{APK_NAME, f.length()});
        }
        return c;
    }

    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] sa) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] sa) { return 0; }
}
