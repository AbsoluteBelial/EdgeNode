package com.op12.workstation.shizuku;

import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Minimal zero-dependency Shizuku v13 Binder IPC client (IShizukuService + IRemoteProcess). */
public final class ShizukuBridge {
    public interface StateListener {
        void onShizukuChanged(boolean available, boolean granted);
    }

    private static final String SVC_DESC = "moe.shizuku.server.IShizukuService";
    private static final String APP_DESC = "moe.shizuku.server.IShizukuApplication";
    private static final String PROC_DESC = "moe.shizuku.server.IRemoteProcess";

    private static final int TX_GET_UID = 3;
    private static final int TX_NEW_PROCESS = 7;
    private static final int TX_REQUEST_PERM = 14;
    private static final int TX_CHECK_PERM = 15;
    private static final int TX_ATTACH_APP = 17;

    private static final int APP_TX_BIND = 1;
    private static final int APP_TX_PERM_RESULT = 2;

    private static final int PROC_TX_INPUT = 2;
    private static final int PROC_TX_ERROR = 3;
    private static final int PROC_TX_EXIT_VALUE = 5;
    private static final int PROC_TX_DESTROY = 6;
    private static final int PROC_TX_WAIT_TIMEOUT = 8;

    private static final int MAX_OUT_BYTES = 16384;

    private static volatile IBinder serviceBinder;
    private static volatile int serverUid = -1;
    private static volatile boolean permissionGranted = false;
    private static volatile StateListener listener;

    private static final Binder APP_STUB = new Binder() {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            if (code == APP_TX_BIND) {
                data.enforceInterface(APP_DESC);
                if (data.readInt() != 0) {
                    Bundle b = Bundle.CREATOR.createFromParcel(data);
                    serverUid = b.getInt("shizuku:attach-reply-uid", -1);
                    permissionGranted = b.getBoolean("shizuku:attach-reply-permission-granted", false);
                    notifyListener();
                }
                return true;
            }
            if (code == APP_TX_PERM_RESULT) {
                data.enforceInterface(APP_DESC);
                data.readInt(); // requestCode
                if (data.readInt() != 0) {
                    Bundle b = Bundle.CREATOR.createFromParcel(data);
                    permissionGranted = b.getBoolean("shizuku:request-permission-reply-allowed", false);
                    notifyListener();
                }
                return true;
            }
            return false;
        }
    };

    private ShizukuBridge() {}

    public static void setListener(StateListener l) {
        listener = l;
    }

    static void onBinderReceived(IBinder binder, String packageName) {
        serviceBinder = binder;
        try {
            binder.linkToDeath(() -> {
                serviceBinder = null;
                serverUid = -1;
                permissionGranted = false;
                notifyListener();
            }, 0);
            attachApplication(binder, packageName);
            if (!permissionGranted) {
                permissionGranted = checkPermissionDirect(binder);
            }
            if (serverUid < 0) {
                serverUid = queryUid(binder);
            }
        } catch (Exception ignored) {
        }
        notifyListener();
    }

    public static boolean isBinderAlive() {
        IBinder b = serviceBinder;
        return b != null && b.pingBinder();
    }

    public static boolean isPermissionGranted() {
        IBinder b = serviceBinder;
        if (b == null || !b.pingBinder()) return false;
        if (!permissionGranted) {
            permissionGranted = checkPermissionDirect(b);
        }
        return permissionGranted;
    }

    public static int getServerUid() {
        return serverUid;
    }

    public static boolean requestPermission(int requestCode) {
        IBinder b = serviceBinder;
        if (b == null || !b.pingBinder()) return false;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(SVC_DESC);
            data.writeInt(requestCode);
            b.transact(TX_REQUEST_PERM, data, reply, 0);
            reply.readException();
            return true;
        } catch (Exception ex) {
            return false;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    public static final class ExecResult {
        public final boolean ok;
        public final String output;

        public ExecResult(boolean ok, String output) {
            this.ok = ok;
            this.output = output;
        }
    }

    public static ExecResult exec(String command, long timeoutSec) {
        IBinder svc = serviceBinder;
        if (svc == null || !svc.pingBinder() || !isPermissionGranted()) {
            return new ExecResult(false, "");
        }
        IBinder proc = null;
        try {
            proc = spawnRemoteProcess(svc, new String[]{"/system/bin/sh", "-c", command});
            if (proc == null) return new ExecResult(false, "Shizuku newProcess failed");

            final ParcelFileDescriptor outFd = fetchStream(proc, PROC_TX_INPUT);
            final ParcelFileDescriptor errFd = fetchStream(proc, PROC_TX_ERROR);
            final String[] buf = new String[]{"", ""};

            Thread tOut = startReader(outFd, buf, 0);
            Thread tErr = startReader(errFd, buf, 1);

            boolean done = waitRemoteTimeout(proc, timeoutSec);
            if (!done) {
                destroyRemote(proc);
                if (tOut != null) tOut.join(400L);
                if (tErr != null) tErr.join(400L);
                return new ExecResult(false, "Shizuku command timed out (" + timeoutSec + "s)");
            }
            if (tOut != null) tOut.join(800L);
            if (tErr != null) tErr.join(400L);

            int rc = readExitValue(proc);
            String combined = buf[0].trim();
            if (!buf[1].trim().isEmpty()) {
                combined = combined.isEmpty() ? buf[1].trim() : (combined + "\n" + buf[1].trim());
            }
            return new ExecResult(rc == 0, combined);
        } catch (Exception ex) {
            return new ExecResult(false, ex.getMessage() != null ? ex.getMessage() : "Shizuku IPC error");
        } finally {
            if (proc != null) destroyRemote(proc);
        }
    }

    private static void attachApplication(IBinder svc, String pkg) throws Exception {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            Bundle args = new Bundle();
            args.putInt("shizuku:attach-api-version", 13);
            args.putString("shizuku:attach-package-name", pkg);
            data.writeInterfaceToken(SVC_DESC);
            data.writeStrongBinder(APP_STUB);
            data.writeInt(1);
            args.writeToParcel(data, 0);
            svc.transact(TX_ATTACH_APP, data, reply, 0);
            reply.readException();
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private static boolean checkPermissionDirect(IBinder svc) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(SVC_DESC);
            svc.transact(TX_CHECK_PERM, data, reply, 0);
            reply.readException();
            return reply.readInt() != 0;
        } catch (Exception ex) {
            return false;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private static int queryUid(IBinder svc) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(SVC_DESC);
            svc.transact(TX_GET_UID, data, reply, 0);
            reply.readException();
            return reply.readInt();
        } catch (Exception ex) {
            return -1;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private static IBinder spawnRemoteProcess(IBinder svc, String[] cmd) throws Exception {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(SVC_DESC);
            data.writeStringArray(cmd);
            data.writeStringArray(null);
            data.writeString(null);
            svc.transact(TX_NEW_PROCESS, data, reply, 0);
            reply.readException();
            return reply.readStrongBinder();
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private static ParcelFileDescriptor fetchStream(IBinder proc, int tx) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(PROC_DESC);
            proc.transact(tx, data, reply, 0);
            reply.readException();
            return reply.readInt() != 0 ? ParcelFileDescriptor.CREATOR.createFromParcel(reply) : null;
        } catch (Exception ex) {
            return null;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private static boolean waitRemoteTimeout(IBinder proc, long sec) throws Exception {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(PROC_DESC);
            data.writeLong(sec);
            data.writeString("SECONDS");
            proc.transact(PROC_TX_WAIT_TIMEOUT, data, reply, 0);
            reply.readException();
            return reply.readInt() != 0;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private static int readExitValue(IBinder proc) throws Exception {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(PROC_DESC);
            proc.transact(PROC_TX_EXIT_VALUE, data, reply, 0);
            reply.readException();
            return reply.readInt();
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private static void destroyRemote(IBinder proc) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(PROC_DESC);
            proc.transact(PROC_TX_DESTROY, data, reply, 0);
        } catch (Exception ignored) {
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private static Thread startReader(ParcelFileDescriptor pfd, String[] outHolder, int idx) {
        if (pfd == null) return null;
        Thread t = new Thread(() -> {
            try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(pfd)) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream(1024);
                byte[] buf = new byte[2048];
                int n;
                while ((n = in.read(buf)) != -1) {
                    int rem = MAX_OUT_BYTES - bos.size();
                    if (rem > 0) bos.write(buf, 0, Math.min(n, rem));
                }
                outHolder[idx] = bos.toString(StandardCharsets.UTF_8);
            } catch (IOException ignored) {
            }
        }, "edgenode-shizuku-io");
        t.setDaemon(true);
        t.start();
        return t;
    }

    private static void notifyListener() {
        StateListener l = listener;
        if (l != null) {
            l.onShizukuChanged(isBinderAlive(), permissionGranted);
        }
    }
}
