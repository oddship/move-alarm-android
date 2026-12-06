package net.oddship.movealarm;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import javax.net.ssl.HttpsURLConnection;

final class GitHubUpdates {
    private static final String REPO = "https://github.com/oddship/move-alarm-android";
    private static final String RELEASES = "https://api.github.com/repos/oddship/move-alarm-android/releases?per_page=100";
    private static final String SHA256 = "[a-f0-9]{64}";
    private static final long MAX_APK_BYTES = 256L * 1024 * 1024;
    private static final long MAX_METADATA_BYTES = 4L * 1024 * 1024;

    interface DownloadProgress {
        void onBytes(long downloaded);
        void onVerification();
    }

    record Release(String tag, String name, String url, long size, String digest, String signer) {
        Bundle encode() {
            Bundle data = new Bundle();
            data.putString("tag", tag);
            data.putString("name", name);
            data.putString("url", url);
            data.putLong("size", size);
            data.putString("digest", digest);
            data.putString("signer", signer);
            return data;
        }

        static Release decode(Bundle data) {
            return new Release(data.getString("tag"), data.getString("name"), data.getString("url"),
                    data.getLong("size"), data.getString("digest"), data.getString("signer"));
        }

        String version() { return tag.substring(1); }
        String page() { return REPO + "/releases/tag/" + tag; }
        boolean canReplace(String installedSigner) { return signer.isEmpty() || signer.equals(installedSigner); }
    }

    static Release check(String installedVersion) throws Exception {
        try (ByteArrayOutputStream response = new ByteArrayOutputStream()) {
            read(RELEASES, true, MAX_METADATA_BYTES, response, null, null);
            return findRelease(new JSONArray(response.toString(StandardCharsets.UTF_8.name())), installedVersion, Build.SUPPORTED_ABIS);
        }
    }

    static Release findRelease(JSONArray releases, String installedVersion) {
        return findRelease(releases, installedVersion, new String[0]);
    }

    static Release findRelease(JSONArray releases, String installedVersion, String[] deviceAbis) {
        int[] installed = version(installedVersion);
        if (installed == null) return null;
        int[] newest = installed;
        Release result = null;
        int bestRank = -1;
        boolean arm64 = false;
        for (String abi : deviceAbis) {
            if ("arm64-v8a".equals(abi)) arm64 = true;
        }
        for (int i = 0; i < releases.length(); i++) {
            JSONObject release = releases.optJSONObject(i);
            if (release == null || release.optBoolean("draft")) continue;
            String tag = release.optString("tag_name");
            if (!tag.startsWith("v")) continue;
            int[] candidate = version(tag.substring(1));
            if (candidate == null || compareVersions(candidate, installed) <= 0) continue;
            JSONArray assets = release.optJSONArray("assets");
            if (compareVersions(candidate, newest) < 0 || assets == null) continue;
            for (int j = 0; j < assets.length(); j++) {
                JSONObject asset = assets.optJSONObject(j);
                if (asset == null || !"uploaded".equals(asset.optString("state"))) continue;
                String name = asset.optString("name");
                String base = "Move-Alarm-" + tag;
                int rank;
                if (arm64 && name.equals(base + "-arm64-v8a.apk")) rank = 3;
                else if (name.equals(base + ".apk")) rank = 2;
                else if (name.equals(base + "-debug.apk")) rank = 1;
                else continue;
                int comparison = compareVersions(candidate, newest);
                if (comparison < 0 || (comparison == 0 && rank <= bestRank)) continue;
                String digest = asset.optString("digest");
                String url = REPO + "/releases/download/" + tag + "/" + name;
                long size = asset.optLong("size");
                if (!url.equals(asset.optString("browser_download_url")) || size < 1 || size > MAX_APK_BYTES
                        || !digest.matches("sha256:" + SHA256)) continue;
                String label = asset.optString("label");
                String signer = label.matches("signer-sha256:" + SHA256) ? label.substring("signer-sha256:".length()) : "";
                result = new Release(tag, name, url, size, digest.substring(7), signer);
                newest = candidate;
                bestRank = rank;
            }
        }
        return result;
    }

    static File download(Context context, Release release, DownloadProgress progress) throws Exception {
        File directory = directory(context);
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Update cache is unavailable");
        File[] oldFiles = directory.listFiles((dir, name) -> name.matches("move-alarm-[0-9]+\\.apk"));
        if (oldFiles != null) {
            long expire = System.currentTimeMillis() - 86_400_000;
            for (File file : oldFiles) if (file.lastModified() < expire) file.delete();
        }
        File file = File.createTempFile("move-alarm-", ".apk", directory);
        boolean verified = false;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long bytes;
            try (FileOutputStream output = new FileOutputStream(file)) {
                bytes = read(release.url(), false, release.size(), output, digest, progress);
            }
            progress.onVerification();
            if (bytes != release.size() || !release.digest().equals(hex(digest.digest()))) {
                throw new IOException("APK digest mismatch");
            }
            verifyPackage(context, file, release);
            verified = true;
            return file;
        } finally {
            if (!verified) file.delete();
        }
    }

    static File directory(Context context) {
        return new File(context.getCacheDir(), "updates");
    }

    static PackageInfo installed(Context context) throws PackageManager.NameNotFoundException {
        return context.getPackageManager().getPackageInfo(context.getPackageName(), signingFlags());
    }

    static String signer(PackageInfo info) throws Exception {
        Set<String> signers = signerDigests(info);
        return signers.size() == 1 ? signers.iterator().next() : "";
    }

    private static void verifyPackage(Context context, File file, Release release) throws Exception {
        PackageInfo installed = installed(context);
        PackageInfo archive = context.getPackageManager().getPackageArchiveInfo(file.getAbsolutePath(), signingFlags());
        if (archive == null || !context.getPackageName().equals(archive.packageName)
                || !release.version().equals(archive.versionName)
                || versionCode(archive) <= versionCode(installed)) {
            throw new IOException("APK does not match the published update");
        }
        Set<String> keys = signerDigests(installed);
        if (keys.isEmpty() || !keys.equals(signerDigests(archive))) throw new IncompatibleSigningException();
    }

    private static int signingFlags() {
        return Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
    }

    private static long versionCode(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }

    private static Set<String> signerDigests(PackageInfo info) throws Exception {
        Signature[] signatures = Build.VERSION.SDK_INT >= 28
                ? (info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners())
                : info.signatures;
        Set<String> keys = new HashSet<>();
        if (signatures != null) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (Signature signature : signatures) keys.add(hex(digest.digest(signature.toByteArray())));
        }
        return keys;
    }

    static boolean isNewer(String candidate, String installed) {
        int[] next = version(candidate);
        int[] current = version(installed);
        return next != null && current != null && compareVersions(next, current) > 0;
    }

    private static int compareVersions(int[] first, int[] second) {
        for (int i = 0; i < first.length; i++) {
            int comparison = Integer.compare(first[i], second[i]);
            if (comparison != 0) return comparison;
        }
        return 0;
    }

    private static int[] version(String name) {
        if (name == null || !name.matches("[0-9]{1,9}\\.[0-9]{1,9}(\\.[0-9]{1,9})?")) return null;
        int[] version = new int[3];
        String[] parts = name.split("\\.");
        for (int i = 0; i < parts.length; i++) version[i] = Integer.parseInt(parts[i]);
        return version;
    }

    private static long read(String address, boolean metadata, long maxBytes, OutputStream output,
                             MessageDigest digest, DownloadProgress progress) throws IOException {
        URL url = new URL(address);
        for (int redirects = 0; redirects <= 4; redirects++) {
            String host = url.getHost();
            if (!"https".equals(url.getProtocol()) || url.getUserInfo() != null || url.getPort() != -1
                    || !(metadata ? "api.github.com".equals(host)
                    : "github.com".equals(host) || "release-assets.githubusercontent.com".equals(host)
                    || "objects.githubusercontent.com".equals(host))) {
                throw new IOException("Unexpected GitHub download host");
            }
            HttpsURLConnection connection = (HttpsURLConnection) url.openConnection();
            try {
                connection.setConnectTimeout(12_000);
                connection.setReadTimeout(15_000);
                connection.setInstanceFollowRedirects(false);
                connection.setRequestProperty("User-Agent", "Move-Alarm");
                if (metadata) connection.setRequestProperty("Accept", "application/vnd.github+json");
                int status = connection.getResponseCode();
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    String target = connection.getHeaderField("Location");
                    if (target == null) throw new IOException("Missing GitHub redirect");
                    url = new URL(url, target);
                    continue;
                }
                if (status != 200) throw new IOException("GitHub returned HTTP " + status);
                if (connection.getContentLengthLong() > maxBytes) throw new IOException("GitHub file exceeds size limit");
                try (InputStream input = connection.getInputStream()) {
                    long total = 0;
                    byte[] buffer = new byte[32_768];
                    long lastUpdate = 0;
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        if (Thread.currentThread().isInterrupted()) throw new IOException("Update cancelled");
                        total += count;
                        if (total > maxBytes) throw new IOException("GitHub file exceeds size limit");
                        output.write(buffer, 0, count);
                        if (digest != null) digest.update(buffer, 0, count);
                        if (progress != null) {
                            long now = SystemClock.elapsedRealtime();
                            if (now - lastUpdate >= 250 || total == maxBytes) {
                                progress.onBytes(total);
                                lastUpdate = now;
                            }
                        }
                    }
                    return total;
                }
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("Too many GitHub redirects");
    }

    private static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) text.append(String.format(Locale.ROOT, "%02x", value & 0xff));
        return text.toString();
    }

    static final class IncompatibleSigningException extends IOException {}
}
