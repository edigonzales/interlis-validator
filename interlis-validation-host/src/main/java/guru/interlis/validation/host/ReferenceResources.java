package guru.interlis.validation.host;

import guru.interlis.execution.CancellationToken;
import guru.interlis.repository.DatasetIndex;
import javax.xml.stream.*;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;

/** Request-local origins and access policy. A catalogue snapshot never initiates downloads itself. */
public final class ReferenceResources {
    private final ResourceResolver cache;
    private final boolean online;
    private final CancellationToken token;
    private final Map<Path, URI> origins = new LinkedHashMap<>();
    private final Map<String, Path> files = new LinkedHashMap<>();

    public ReferenceResources(ResourceResolver cache, boolean online, CancellationToken token) {
        this.cache = Objects.requireNonNull(cache);
        this.online = online;
        this.token = Objects.requireNonNull(token);
    }

    ReferenceResources() {
        cache = null;
        online = false;
        token = CancellationToken.none();
    }

    /** No usable local copy and network access disabled. */
    public static final class Unavailable extends IOException {
        private Unavailable(URI uri) { super("No fresh offline copy for " + uri); }
    }

    /** Original locations with dataset metadata, in retrieval order. */
    public Map<String, Path> files() { return Collections.unmodifiableMap(files); }

    /** Reads local directories and remote repository roots, never discovering further repositories. */
    public DatasetIndex index(Path cwd, List<String> locations) throws IOException {
        var local = new ArrayList<Path>();
        var cached = new LinkedHashMap<URI, Path>();
        for (var location : locations) {
            if (location.startsWith("https:")) {
                var uri = https(location);
                if (uri.getQuery() != null) throw new IllegalArgumentException("Expected repository directory");
                var catalog = URI.create(location + (location.endsWith("/") ? "" : "/") + "ilidata.xml");
                cached.put(catalog, fetch(catalog, "catalog", "", 32L << 20,
                        file -> new DatasetIndex(List.of(), Map.of(catalog, file), token)));
            } else {
                if (location.contains("://")) throw new IllegalArgumentException("Expected directory or HTTPS repository");
                local.add(cwd.resolve(location));
            }
        }
        return new DatasetIndex(local, cached, token);
    }

    private static URI https(String value) {
        var uri = URI.create(value);
        if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null
                || uri.getFragment() != null) throw new IllegalArgumentException("Expected an HTTPS address");
        return uri;
    }

    boolean remote(Path file) { return origins.containsKey(file); }

    String relativeTo(Path file, String value) {
        var origin = origins.get(file);
        if (origin == null || value.startsWith("ilidata:") || value.startsWith("datasource:"))
            return LocalSources.relativeTo(file.getParent(), value);
        var path = value.startsWith("file:") ? value.substring(5) : value;
        if (path.startsWith("https:") && path.equals(value)) return https(path).toString();
        var relative = URI.create(path.replace(" ", "%20"));
        if (relative.isAbsolute() || relative.getAuthority() != null || relative.getPath().startsWith("/")
                || relative.getPath().contains("\\"))
            throw new IllegalArgumentException("Expected a relative path or HTTPS address in " + origin);
        return https(origin.resolve(relative).toString()).toString();
    }

    List<Path> resolve(DatasetIndex index, String source, DatasetIndex.Format format) throws IOException {
        if (source.startsWith("ilidata:")) {
            var paths = new ArrayList<Path>();
            for (var part : index.resources(source.substring(8), format))
                paths.add(resolve(part.uri(), format, source + " id=" + part.id() + " version=" + part.version()));
            return List.copyOf(paths);
        }
        if (source.startsWith("https:")) return List.of(resolve(https(source), format, ""));
        var path = Path.of(source);
        if (!Files.isRegularFile(path)) throw new IOException("Not a regular file: " + path);
        return List.of(path.toRealPath());
    }

    private Path resolve(URI uri, DatasetIndex.Format format, String identity) throws IOException {
        if ("file".equals(uri.getScheme())) return Path.of(uri);
        if (format == DatasetIndex.Format.INI)
            return fetch(uri, "ini", identity, 1L << 20, file -> ConfigurationResolver.parse(file, token, this));
        return fetch(uri, "xtf", identity, 2L << 30, file -> {
            var factory = XMLInputFactory.newDefaultFactory();
            factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
            factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
            try (var input = Files.newInputStream(file)) {
                var xml = factory.createXMLStreamReader(input);
                try {
                    if (xml.nextTag() != XMLStreamConstants.START_ELEMENT ||
                            !Set.of("TRANSFER", "transfer").contains(xml.getLocalName()))
                        throw new IOException("Expected XTF transfer from " + uri);
                    while (xml.hasNext()) {
                        token.throwIfCancellationRequested();
                        xml.next();
                    }
                } finally { xml.close(); }
            } catch (XMLStreamException invalid) {
                throw new IOException("Invalid XTF from " + uri, invalid);
            }
        });
    }

    private Path fetch(URI uri, String type, String identity, long limit, ResourceResolver.Preparation check)
            throws IOException {
        token.throwIfCancellationRequested();
        String key = (identity + " " + type + " " + uri).strip();
        if (files.containsKey(key)) return files.get(key);
        if (cache == null) throw new Unavailable(uri);
        var path = cache.resolve(uri, key, Duration.ofHours(12), online, limit, token, candidate -> {
            origins.put(candidate, uri);
            try { check.prepare(candidate); }
            finally { origins.remove(candidate); }
        }).orElseThrow(() -> new Unavailable(uri)).localPath().toRealPath();
        origins.put(path, uri);
        files.put(key, path);
        return path;
    }
}
