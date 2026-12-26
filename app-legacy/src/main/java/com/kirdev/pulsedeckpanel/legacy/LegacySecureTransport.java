package com.kirdev.pulsedeckpanel.legacy;

import android.content.Context;
import android.security.KeyPairGeneratorSpec;
import android.util.Base64;

import java.math.BigInteger;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Calendar;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import javax.crypto.Cipher;
import javax.net.ssl.SSLContext;
import javax.net.ssl.X509TrustManager;
import javax.security.auth.x500.X500Principal;

import okhttp3.OkHttpClient;
import org.conscrypt.Conscrypt;

final class LegacySecureTransport {
    private LegacySecureTransport() {}

    static String encryptToken(Context context, String token) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (!store.containsAlias("pulsedeck_panel_legacy")) {
            Calendar start = Calendar.getInstance();
            Calendar end = Calendar.getInstance();
            end.add(Calendar.YEAR, 20);
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA", "AndroidKeyStore");
            generator.initialize(new KeyPairGeneratorSpec.Builder(context).setAlias("pulsedeck_panel_legacy")
                    .setSubject(new X500Principal("CN=PulseDeck Panel Legacy"))
                    .setSerialNumber(BigInteger.ONE).setStartDate(start.getTime()).setEndDate(end.getTime()).build());
            generator.generateKeyPair();
        }
        Cipher cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        cipher.init(Cipher.ENCRYPT_MODE, store.getCertificate("pulsedeck_panel_legacy").getPublicKey());
        return Base64.encodeToString(cipher.doFinal(token.getBytes("UTF-8")), Base64.NO_WRAP);
    }

    static String decryptToken(String encrypted) throws Exception {
        if (encrypted == null) return null;
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        Cipher cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        cipher.init(Cipher.DECRYPT_MODE,
                (java.security.PrivateKey)store.getKey("pulsedeck_panel_legacy", null));
        return new String(cipher.doFinal(Base64.decode(encrypted, Base64.NO_WRAP)), "UTF-8");
    }

    static OkHttpClient client(PinTrust trust) throws Exception {
        java.security.Provider provider = Conscrypt.newProvider();
        java.security.Security.insertProviderAt(provider, 1);
        SSLContext context = SSLContext.getInstance("TLS", provider);
        context.init(null, new javax.net.ssl.TrustManager[]{trust}, new SecureRandom());
        return new OkHttpClient.Builder().sslSocketFactory(context.getSocketFactory(), trust)
                .hostnameVerifier((name, session) -> true)
                .connectTimeout(6, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS).pingInterval(20, TimeUnit.SECONDS).build();
    }

    static final class PinTrust implements X509TrustManager {
        private final String pin;
        volatile String seen;

        PinTrust(String pin) { this.pin = pin; }

        @Override public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            if (chain == null || chain.length == 0) throw new CertificateException("Нет сертификата сервера");
            try {
                byte[] hash = MessageDigest.getInstance("SHA-256").digest(chain[0].getEncoded());
                StringBuilder fingerprint = new StringBuilder();
                for (byte b : hash) {
                    if (fingerprint.length() > 0) fingerprint.append(':');
                    fingerprint.append(String.format(Locale.US, "%02X", b & 255));
                }
                seen = fingerprint.toString();
                if (pin != null && !pin.equalsIgnoreCase(seen))
                    throw new CertificateException("Сертификат ПК изменился");
            } catch (CertificateException e) {
                throw e;
            } catch (Exception e) {
                throw new CertificateException(e);
            }
        }

        @Override public void checkClientTrusted(X509Certificate[] chain, String authType)
                throws CertificateException {
            throw new CertificateException("Client certificates are not used");
        }

        @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
    }
}
