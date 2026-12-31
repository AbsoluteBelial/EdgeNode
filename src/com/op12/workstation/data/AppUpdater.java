package com.op12.workstation.data;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import com.op12.workstation.domain.ReleaseChecker;
import com.op12.workstation.domain.ReleaseChecker.ReleaseInfo;
import com.op12.workstation.util.I18n;
import java.io.File;
import java.io.IOException;
import java.util.function.IntConsumer;

/** Checks GitHub Releases for newer EdgeNode APKs, verifies SHA-256, and launches Android PackageInstaller. */
public final class AppUpdater {
    private static final String CN_GH_PROXY = "https://gh-proxy.com/";
    private static final String UA = "EdgeNode-Updater/4.2";
    private static final String ACCEPT_GH = "application/vnd.github+json";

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
        String body = HttpTransfer.getText(ReleaseChecker.LATEST_API_URL, 10000, UA, ACCEPT_GH, 262144);
        return ReleaseChecker.parseLatestRelease(body, currentVersion(ctx));
    }

    public static File downloadAndVerify(Context ctx, ReleaseInfo info, IntConsumer onProgress) throws Exception {
        if (info == null || info.apkUrl.isEmpty()) {
            throw new IOException(I18n.t("未找到 APK 下载地址", "APK download URL missing"));
        }
        if (!info.sha256.matches("[a-fA-F0-9]{64}") || !info.apkUrl.startsWith(ReleaseChecker.REPO_URL + "/releases/download/")) {
            throw new IOException(I18n.t("未找到对应的可信 APK 摘要", "Missing APK digest or invalid source"));
        }
        File dest = UpdateApkProvider.apkFile(ctx);
        try {
            downloadFile(info.apkUrl, dest, onProgress);
        } catch (IOException ex) {
            downloadFile(CN_GH_PROXY + info.apkUrl, dest, onProgress);
        }
        if (!info.sha256.equalsIgnoreCase(HttpTransfer.sha256(dest))) {
            dest.delete();
            throw new IOException(I18n.t("APK SHA-256 校验失败，已中止安装", "APK SHA-256 mismatch; install aborted"));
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
        int[] lastPct = new int[]{-1};
        HttpTransfer.downloadAtomic(urlStr, dest, 25000, UA, ACCEPT_GH, null, (read, total) -> {
            if (onProgress == null) return;
            int pct = (int) ((read * 100L) / total);
            if (pct >= lastPct[0] + 10 || pct == 100) {
                lastPct[0] = pct;
                onProgress.accept(pct);
            }
        });
    }
}
