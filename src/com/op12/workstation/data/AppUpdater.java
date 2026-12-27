package com.op12.workstation.data;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import com.op12.workstation.domain.ReleaseChecker;
import com.op12.workstation.domain.ReleaseChecker.ReleaseInfo;
import com.op12.workstation.util.I18n;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.function.IntConsumer;

/** Checks GitHub Releases for newer EdgeNode APKs, verifies SHA-256, and launches Android PackageInstaller. */
public final class AppUpdater {
    private static final String CN_GH_PROXY = "https://gh-proxy.com/";

    private AppUpdater() {}

    public static String currentVersion(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return pi.versionName != null ? pi.versionName : "0.0.0";
        } catch (Exception ex) {
            return "0.0.0";
        }
    }

    public static ReleaseInfo checkLatest(Context ctx) throws IOException {
        HttpURLConnection conn = open(ReleaseChecker.LATEST_API_URL, 10000);
        try {
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException("GitHub API HTTP " + code);
            ByteArrayOutputStream bos = new ByteArrayOutputStream(4096);
            byte[] buf = new byte[4096];
            try (InputStream in = conn.getInputStream()) {
                int n;
                while ((n = in.read(buf)) != -1 && bos.size() < 262144) bos.write(buf, 0, n);
            }
            return ReleaseChecker.parseLatestRelease(bos.toString(StandardCharsets.UTF_8), currentVersion(ctx));
        } finally {
            conn.disconnect();
        }
    }

    public static File downloadAndVerify(Context ctx, ReleaseInfo info, IntConsumer onProgress) throws Exception {
        if (info == null || info.apkUrl.isEmpty()) {
            throw new IOException(I18n.t("未找到 APK 下载地址", "APK download URL missing"));
        }
        File dest = UpdateApkProvider.apkFile(ctx);
        try {
            downloadFile(info.apkUrl, dest, onProgress);
        } catch (IOException ex) {
            downloadFile(CN_GH_PROXY + info.apkUrl, dest, onProgress);
        }
        if (!info.sha256.isEmpty()) {
            String actual = sha256(dest);
            if (!info.sha256.equalsIgnoreCase(actual)) {
                dest.delete();
                throw new IOException(I18n.t("APK SHA-256 校验失败，已中止安装", "APK SHA-256 mismatch; install aborted"));
            }
        }
        return dest;
    }

    public static void launchInstaller(Context ctx) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(UpdateApkProvider.contentUri(), "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        ctx.startActivity(intent);
    }

    private static void downloadFile(String urlStr, File dest, IntConsumer onProgress) throws IOException {
        HttpURLConnection conn = open(urlStr, 25000);
        try {
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            long total = conn.getContentLengthLong(), read = 0L;
            int lastPct = -1;
            byte[] buf = new byte[16384];
            try (InputStream in = conn.getInputStream(); FileOutputStream out = new FileOutputStream(dest)) {
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                    read += n;
                    if (total > 0 && onProgress != null) {
                        int pct = (int) ((read * 100L) / total);
                        if (pct >= lastPct + 10 || pct == 100) {
                            lastPct = pct;
                            onProgress.accept(pct);
                        }
                    }
                }
            }
        } finally {
            conn.disconnect();
        }
    }

    private static HttpURLConnection open(String urlStr, int timeoutMs) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setInstanceFollowRedirects(true);
        conn.setConnectTimeout(timeoutMs);
        conn.setReadTimeout(timeoutMs);
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        conn.setRequestProperty("User-Agent", "EdgeNode-Updater/4.2");
        return conn;
    }

    private static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[16384];
        try (FileInputStream in = new FileInputStream(f)) {
            int n;
            while ((n = in.read(buf)) != -1) md.update(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder(64);
        for (byte b : md.digest()) sb.append(String.format(Locale.US, "%02x", b));
        return sb.toString();
    }
}
