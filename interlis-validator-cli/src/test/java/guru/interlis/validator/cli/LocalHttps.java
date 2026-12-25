package guru.interlis.validator.cli;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;

import javax.net.ssl.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

final class LocalHttps implements AutoCloseable {
    final SSLContext tls;
    final Map<String, String> files = new ConcurrentHashMap<>();
    final List<String> requests = new CopyOnWriteArrayList<>();
    final String root;
    private final HttpsServer server;

    LocalHttps(Path dir) throws Exception {
        var store = dir.resolve("local.p12");
        var keytool = Path.of(System.getProperty("java.home"), "bin", "keytool");
        var process = new ProcessBuilder(keytool.toString(), "-genkeypair", "-alias", "localhost", "-keyalg", "EC",
                "-dname", "CN=localhost", "-ext", "SAN=ip:127.0.0.1", "-storepass", "changeit",
                "-keystore", store.toString()).inheritIO().start();
        if (process.waitFor() != 0) throw new IllegalStateException("keytool failed");
        var password = "changeit".toCharArray();
        var keys = KeyStore.getInstance(store.toFile(), password);
        var keyFactory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keyFactory.init(keys, password);
        var trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trust.init(keys);
        tls = SSLContext.getInstance("TLS");
        tls.init(keyFactory.getKeyManagers(), trust.getTrustManagers(), null);
        server = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        root = "https://127.0.0.1:" + server.getAddress().getPort() + "/repo";
        server.setHttpsConfigurator(new HttpsConfigurator(tls));
        server.createContext("/", exchange -> {
            try (exchange) {
                String path = exchange.getRequestURI().getPath();
                requests.add(path);
                var data = files.getOrDefault(path, "").getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(data.length == 0 ? 404 : 200, data.length);
                exchange.getResponseBody().write(data);
            }
        });
        server.start();
    }

    @Override public void close() { server.stop(0); }
}
