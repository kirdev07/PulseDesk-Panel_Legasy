package com.kirdev.pulsedeckpanel.legacy;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.KeyStore;
import java.security.Provider;
import java.security.SecureRandom;
import java.security.Security;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.HashSet;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.conscrypt.Conscrypt;

final class LegacyUpdater {
    static final String REPOSITORY = "github.com/kirdev07/PulseDesk-Panel_Legasy";
    static final String LATEST_URL =
            "https://api.github.com/repos/kirdev07/PulseDesk-Panel_Legasy/releases/latest";
    static final long AUTO_CHECK_INTERVAL_MS = 12L * 60 * 60 * 1000;
    private static final String APK_TYPE = "application/vnd.android.package-archive";

    /** Newer release found on GitHub. */
    static final class Release {
        final String version;
        final String apkUrl;

        Release(String version, String apkUrl) {
            this.version = version;
            this.apkUrl = apkUrl;
        }
    }

    private LegacyUpdater() {}

    /** Returns null when the repository has no published release yet. */
    static Release fetchNewer(Context context) throws Exception {
        OkHttpClient client = plainClient(context);
        Request request = new Request.Builder().url(LATEST_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "PulseDeck-Legacy").build();
        try (Response response = client.newCall(request).execute()) {
            if (response.code() == 404) return null;
            if (!response.isSuccessful()) throw new IOException("GitHub: HTTP " + response.code());
            JSONObject json = new JSONObject(response.body().string());
            String tag = json.optString("tag_name", "");
            String apkUrl = apkAsset(json.optJSONArray("assets"));
            if (tag.isEmpty() || apkUrl == null) return null;
            if (!isNewer(tag, installedVersion(context))) return null;
            return new Release(tag, apkUrl);
        }
    }

    /**
     * Saves the APK in internal storage, where other apps cannot replace it, readable by the
     * package installer. Fails unless it is this app signed with the same key.
     */
    @SuppressWarnings("deprecation")
    static File download(Context context, Release release) throws Exception {
        String name = "pulsedeck-legacy-update.apk";
        File target = context.getFileStreamPath(name);
        Request request = new Request.Builder().url(release.apkUrl)
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "PulseDeck-Legacy").build();
        try (Response response = plainClient(context).newCall(request).execute()) {
            if (!response.isSuccessful()) throw new IOException("GitHub: HTTP " + response.code());
            try (InputStream in = response.body().byteStream();
                 FileOutputStream out = context.openFileOutput(name, Context.MODE_WORLD_READABLE)) {
                byte[] buffer = new byte[16 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            }
        }
        if (!isOwnUpdate(context, target)) {
            target.delete();
            throw new IOException("файл не подписан ключом этого приложения");
        }
        return target;
    }

    private static boolean isOwnUpdate(Context context, File apk)
            throws PackageManager.NameNotFoundException {
        PackageManager manager = context.getPackageManager();
        PackageInfo update = manager.getPackageArchiveInfo(apk.getPath(), PackageManager.GET_SIGNATURES);
        PackageInfo installed = manager.getPackageInfo(context.getPackageName(), PackageManager.GET_SIGNATURES);
        return update != null && update.signatures != null
                && context.getPackageName().equals(update.packageName)
                && new HashSet<>(Arrays.asList(update.signatures))
                        .equals(new HashSet<>(Arrays.asList(installed.signatures)));
    }

    static Intent installIntent(File apk) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(Uri.fromFile(apk), APK_TYPE);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return intent;
    }

    static String installedVersion(Context context) throws PackageManager.NameNotFoundException {
        return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
    }

    /** Compares tags like "v1.0.8-legacy" against "1.0.7-legacy" by their numeric parts. */
    static boolean isNewer(String remote, String local) {
        int[] a = numbers(remote);
        int[] b = numbers(local);
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? a[i] : 0;
            int y = i < b.length ? b[i] : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    private static int[] numbers(String version) {
        String[] parts = version.replaceFirst("^[vV]", "").split("-", 2)[0].split("\\.");
        int[] result = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                result[i] = Integer.parseInt(parts[i].replaceAll("\\D", ""));
            } catch (NumberFormatException e) {
                result[i] = 0;
            }
        }
        return result;
    }

    /** The API address of the asset: the github.com download link uses a root Android 4.4 lacks. */
    private static String apkAsset(JSONArray assets) {
        if (assets == null) return null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.optJSONObject(i);
            if (asset == null) continue;
            String url = asset.optString("url", "");
            if (asset.optString("name", "").endsWith(".apk") && !url.isEmpty()) return url;
        }
        return null;
    }

    /** TLS 1.2 via Conscrypt. Trusts system roots plus bundled ISRG Root X1, which GitHub uses. */
    private static OkHttpClient plainClient(Context context) throws Exception {
        Provider provider = Conscrypt.newProvider();
        Security.insertProviderAt(provider, 1);
        X509TrustManager trust = trustManager(context);
        SSLContext sslContext = SSLContext.getInstance("TLS", provider);
        sslContext.init(null, new TrustManager[]{trust}, new SecureRandom());
        return new OkHttpClient.Builder().sslSocketFactory(sslContext.getSocketFactory(), trust)
                .connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build();
    }

    private static X509TrustManager trustManager(Context context) throws Exception {
        KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
        store.load(null, null);
        TrustManagerFactory system = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        system.init((KeyStore) null);
        int index = 0;
        for (TrustManager manager : system.getTrustManagers()) {
            if (!(manager instanceof X509TrustManager)) continue;
            for (X509Certificate cert : ((X509TrustManager) manager).getAcceptedIssuers()) {
                store.setCertificateEntry("system-" + index++, cert);
            }
        }
        CertificateFactory factory = CertificateFactory.getInstance("X.509");
        try (InputStream in = context.getResources().openRawResource(R.raw.isrg_root_x1)) {
            store.setCertificateEntry("isrg-root-x1", factory.generateCertificate(in));
        }
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(store);
        for (TrustManager manager : tmf.getTrustManagers()) {
            if (manager instanceof X509TrustManager) return (X509TrustManager) manager;
        }
        throw new IOException("No trust manager");
    }
}
