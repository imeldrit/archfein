package com.eldrit.archfein.online;

import com.eldrit.archfein.Archfein;
import com.eldrit.archfein.config.Config;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.X509ExtendedTrustManager;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * Talks to the Archfein server over HTTPS. The server's certificate is self-signed, so instead of a certificate
 * authority the mod trusts exactly one certificate: the one whose SHA-256 fingerprint is pinned in the config.
 * Any other certificate (a different server, someone in the middle) is refused.
 */
final class ServerApi {
    /** An answer the server refused, with its HTTP status and message. */
    static final class Failure extends RuntimeException {
        final int status;

        Failure(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    private static HttpClient client;
    private static String clientPin;

    private ServerApi() {
    }

    static boolean configured() {
        Config.Online o = Config.get().online;
        return o.enabled && !o.pin.isBlank() && !o.url.isBlank();
    }

    private static synchronized HttpClient client() {
        String pin = normalise(Config.get().online.pin);
        if (client == null || !pin.equals(clientPin)) {
            try {
                SSLContext tls = SSLContext.getInstance("TLS");
                tls.init(null, new javax.net.ssl.TrustManager[]{new Pinned(pin)}, null);
                client = HttpClient.newBuilder().sslContext(tls).connectTimeout(Duration.ofSeconds(6)).build();
                clientPin = pin;
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
        return client;
    }

    static CompletableFuture<JsonElement> get(String path, String token) {
        return send(request(path, token).GET().build());
    }

    static CompletableFuture<JsonElement> post(String path, String token, JsonObject body) {
        return send(request(path, token).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build());
    }

    private static HttpRequest.Builder request(String path, String token) {
        String base = Config.get().online.url.replaceAll("/+$", "");
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(10))
                .header("User-Agent", "Archfein/" + Archfein.version());
        if (token != null) b.header("Authorization", "Bearer " + token);
        return b;
    }

    private static CompletableFuture<JsonElement> send(HttpRequest request) {
        if (!configured()) return CompletableFuture.failedFuture(new Failure(0, "online features are off"));
        return client().sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply(res -> {
            JsonElement body = res.body().isBlank() ? new JsonObject() : JsonParser.parseString(res.body());
            if (res.statusCode() != 200) {
                String message = body.isJsonObject() && body.getAsJsonObject().has("error")
                        ? body.getAsJsonObject().get("error").getAsString() : "HTTP " + res.statusCode();
                throw new Failure(res.statusCode(), message);
            }
            return body;
        });
    }

    static String normalise(String fingerprint) {
        return fingerprint == null ? "" : fingerprint.replaceAll("(?i)sha256|fingerprint|[^0-9a-fA-F]", "")
                .toLowerCase(Locale.ROOT);
    }

    /** Trusts one certificate by fingerprint; also skips host-name checks, since the pin already says who it is. */
    private static final class Pinned extends X509ExtendedTrustManager {
        private final String pin;

        Pinned(String pin) {
            this.pin = pin;
        }

        private void check(X509Certificate[] chain) throws CertificateException {
            if (chain == null || chain.length == 0) throw new CertificateException("no certificate");
            try {
                String actual = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(chain[0].getEncoded()));
                if (pin.isEmpty() || !MessageDigest.isEqual(actual.getBytes(), pin.getBytes())) {
                    throw new CertificateException("server certificate doesn't match the pinned fingerprint");
                }
            } catch (java.security.NoSuchAlgorithmException e) {
                throw new CertificateException(e);
            }
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket) throws CertificateException {
            check(chain);
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine) throws CertificateException {
            check(chain);
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            check(chain);
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket) throws CertificateException {
            throw new CertificateException("not a server");
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine) throws CertificateException {
            throw new CertificateException("not a server");
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            throw new CertificateException("not a server");
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }
}
