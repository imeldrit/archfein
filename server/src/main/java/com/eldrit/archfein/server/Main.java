package com.eldrit.archfein.server;

import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import java.io.FileInputStream;
import java.net.InetSocketAddress;
import java.security.KeyStore;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.logging.Logger;

/**
 * The Archfein server: leaderboards, the stat line over nametags and VIP name styles.
 *
 * <p>Everything secret comes from the environment (on the VPS, /etc/archfein/server.env, readable by root only);
 * nothing secret lives in this code or the repository:
 * <pre>
 * DB_URL             jdbc:postgresql://localhost:5432/archfein
 * DB_USER / DB_PASSWORD
 * PORT               port to listen on
 * KEYSTORE / KEYSTORE_PASSWORD   PKCS12 with the TLS key (self-signed; the mod pins its fingerprint)
 * ADMIN_UUID         the only account that can grant VIP (Eldritt)
 * </pre>
 */
public final class Main {
    static final Logger LOG = Logger.getLogger("archfein");

    private Main() {
    }

    public static void main(String[] args) throws Exception {
        String dbUrl = required("DB_URL");
        Db db = new Db(dbUrl, required("DB_USER"), required("DB_PASSWORD"));
        db.migrate();
        UUID admin = UUID.fromString(required("ADMIN_UUID"));
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8443"));

        String keystore = System.getenv("KEYSTORE");
        HttpServer server;
        if (keystore != null && !keystore.isBlank()) {
            char[] password = required("KEYSTORE_PASSWORD").toCharArray();
            KeyStore ks = KeyStore.getInstance("PKCS12");
            try (FileInputStream in = new FileInputStream(keystore)) {
                ks.load(in, password);
            }
            KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            kmf.init(ks, password);
            SSLContext tls = SSLContext.getInstance("TLS");
            tls.init(kmf.getKeyManagers(), null, null);
            HttpsServer https = HttpsServer.create(new InetSocketAddress(port), 128);
            https.setHttpsConfigurator(new HttpsConfigurator(tls));
            server = https;
        } else {
            LOG.warning("No KEYSTORE set: serving plain HTTP (only for local testing)");
            server = HttpServer.create(new InetSocketAddress(port), 128);
        }
        Api api = new Api(db, new Mojang(), admin);
        server.createContext("/v1/", api);
        server.setExecutor(Executors.newFixedThreadPool(16));
        server.start();
        LOG.info("Archfein server on port " + port);
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalStateException("Missing environment variable " + name);
        return value;
    }
}
