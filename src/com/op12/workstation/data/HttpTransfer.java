package com.op12.workstation.data;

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
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;

final class HttpTransfer {
    private HttpTransfer() {}

    static HttpURLConnection open(String urlStr, int timeoutMs, String userAgent, String accept) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setInstanceFollowRedirects(true);
        conn.setConnectTimeout(timeoutMs);
        conn.setReadTimeout(timeoutMs);
        if (accept != null && !accept.isEmpty()) conn.setRequestProperty("Accept", accept);
        if (userAgent != null && !userAgent.isEmpty()) conn.setRequestProperty("User-Agent", userAgent);
        return conn;
    }

    static String getText(String urlStr, int timeoutMs, String userAgent, String accept, int maxBytes) throws IOException {
        HttpURLConnection conn = open(urlStr, timeoutMs, userAgent, accept);
        try {
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            ByteArrayOutputStream bos = new ByteArrayOutputStream(4096);
            byte[] buf = new byte[4096];
            try (InputStream in = conn.getInputStream()) {
                int n;
                while ((n = in.read(buf)) != -1 && bos.size() < maxBytes) {
                    bos.write(buf, 0, Math.min(n, maxBytes - bos.size()));
                }
            }
            return bos.toString(StandardCharsets.UTF_8);
        } finally {
            conn.disconnect();
        }
    }

    static void downloadAtomic(String urlStr, File dest, int timeoutMs, String userAgent, String accept,
                               BooleanSupplier isCancelled, BiConsumer<Long, Long> onProgress) throws IOException {
        File parent = dest.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Cannot create dir: " + parent.getAbsolutePath());
        }
        // Write to sibling .tmp first so interrupted downloads never leave a partial final artifact.
        File tmp = new File(parent, dest.getName() + ".tmp");
        HttpURLConnection conn = open(urlStr, timeoutMs, userAgent, accept);
        boolean ok = false;
        try {
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            long total = conn.getContentLengthLong();
            long read = 0L;
            byte[] buf = new byte[16384];
            try (InputStream in = conn.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (isCancelled != null && isCancelled.getAsBoolean()) {
                        throw new IOException("Cancelled");
                    }
                    out.write(buf, 0, n);
                    read += n;
                    if (onProgress != null && total > 0) {
                        onProgress.accept(read, total);
                    }
                }
            }
            if (dest.exists() && !dest.delete()) {
                throw new IOException("Failed to replace " + dest.getName());
            }
            if (!tmp.renameTo(dest)) {
                throw new IOException("Failed to commit " + dest.getName());
            }
            ok = true;
        } finally {
            conn.disconnect();
            if (!ok) tmp.delete();
        }
    }

    static String sha256(File f) throws Exception {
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
