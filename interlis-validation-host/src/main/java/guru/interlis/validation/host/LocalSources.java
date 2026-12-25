package guru.interlis.validation.host;

import java.net.URI;
import java.nio.file.Path;

/** Local path syntax is allowed in the CLI and INI. Mappings have already passed URI validation. */
final class LocalSources {
    private LocalSources() { }

    static String relativeTo(Path base, String source) {
        if (source.matches("datasource:[A-Za-z][A-Za-z0-9_]*")) return source;
        if (source.startsWith("ilidata:") && source.length() > 8) return source;
        if (source.startsWith("https:")) return source;
        Path file;
        if (source.startsWith("file:")) {
            var uri = URI.create(source);
            if (uri.getRawAuthority() != null || uri.getFragment() != null || source.contains("?"))
                throw new IllegalArgumentException("Expected a local file URI");
            file = uri.isOpaque() ? Path.of(uri.getSchemeSpecificPart()) : Path.of(uri);
            if (uri.isOpaque() && file.isAbsolute()) throw new IllegalArgumentException("Invalid relative URI");
        } else {
            file = Path.of(source);
            if (!file.isAbsolute() && source.matches("[a-zA-Z][a-zA-Z0-9+.-]*:.*"))
                throw new IllegalArgumentException("Only local files, HTTPS and ilidata: identifiers are supported");
        }
        return base.resolve(file).toAbsolutePath().normalize().toString();
    }
}
