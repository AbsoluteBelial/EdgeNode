package com.op12.workstation.shizuku;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import moe.shizuku.api.BinderContainer;

/** Receives Shizuku v13 server IBinder handoff without external Shizuku AAR dependencies. */
public final class EdgeShizukuProvider extends ContentProvider {
    private static final String METHOD_SEND_BINDER = "sendBinder";
    private static final String EXTRA_BINDER = "moe.shizuku.privileged.api.intent.extra.BINDER";

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if (METHOD_SEND_BINDER.equals(method) && extras != null) {
            extras.setClassLoader(BinderContainer.class.getClassLoader());
            BinderContainer container = extractBinderContainer(extras);
            Context ctx = getContext();
            if (container != null && container.binder != null && ctx != null) {
                ShizukuBridge.onBinderReceived(container.binder, ctx.getPackageName());
            }
            return new Bundle();
        }
        return super.call(method, arg, extras);
    }

    // API 31/32 lacks typed getParcelable(String, Class); keep fallback to match --min-sdk-version 31.
    @SuppressWarnings("deprecation")
    private static BinderContainer extractBinderContainer(Bundle extras) {
        if (Build.VERSION.SDK_INT >= 33) {
            return extras.getParcelable(EXTRA_BINDER, BinderContainer.class);
        }
        Object raw = extras.getParcelable(EXTRA_BINDER);
        return raw instanceof BinderContainer ? (BinderContainer) raw : null;
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] sa, String so) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] sa) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] sa) { return 0; }
}
