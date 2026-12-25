package guru.interlis.packaging;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipFile;

final class DistributionChecks {
    private static final Gson JSON = new Gson();

    @Test
    void validatorDistribution() throws Exception {
        checkValidatorArchive(Path.of(System.getProperty("validator.zip")));
    }

    private static void verifyBundledRuntime(Path app, String notices) {
        boolean windows = System.getProperty("os.name").startsWith("Windows");
        Path java = app.resolve("runtime/bin/" + (windows ? "java.exe" : "java"));
        require(Files.isRegularFile(java) && (windows || Files.isExecutable(java)), "Missing bundled Java launcher");
        require(Files.isRegularFile(app.resolve("LICENSE"))
                && Files.isRegularFile(app.resolve("licenses/LICENSE"))
                && Files.isRegularFile(app.resolve("licenses/UNICODE-LICENSE.txt"))
                && Files.isRegularFile(app.resolve(notices))
                && Files.isRegularFile(app.resolve("runtime/legal/java.base/LICENSE")), "Missing application licenses");
    }

    private static Map<String, String> withoutJava(Path folder) throws IOException {
        if (System.getProperty("os.name").startsWith("Windows")) {
            return Map.of("PATH", Path.of(System.getenv("SystemRoot"), "System32").toString());
        }
        Path tools = Files.createDirectory(folder.resolve("system tools"));
        // Gradle launchers need these POSIX tools; exclude the system's Java launcher.
        for (String tool : List.of("echo", "ls", "uname", "sed", "tr", "xargs")) {
            Path source = Path.of("/usr/bin", tool);
            Files.createSymbolicLink(tools.resolve(tool), Files.exists(source) ? source : Path.of("/bin", tool));
        }
        return Map.of("PATH", tools.toString());
    }

    private static void deleteTree(Path folder) throws IOException {
        try (var paths = Files.walk(folder)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }

    static Path launcher(Path distribution, String name) {
        return distribution.resolve("bin").resolve(name + (System.getProperty("os.name").startsWith("Windows") ? ".bat" : ""));
    }

    record Result(int exit, String stdout, String stderr) {
        void requireExit(int expected) {
            require(exit == expected, "Expected exit " + expected + ", got " + exit + "\n" + stdout + stderr);
        }
    }

    private static void checkValidatorArchive(Path archive) throws Exception {
        Path folder = Files.createTempDirectory("interlis validator ä ");
        try {
            DistributionChecks.extractArchive(archive, folder);
            Path installed = folder.resolve("interlis-validator");
            Path cwd = Files.createDirectory(folder.resolve("data files"));
            verifyBundledRuntime(installed, "licenses/THIRD-PARTY.txt");
            Map<String, String> environment = withoutJava(folder);
            var launcher = launcher(installed, "interlis-validator").toString();
            var version = runBundled(cwd, List.of(launcher, "--version", "--json"), environment);
            version.requireExit(0);
            var info = (Map<?, ?>) JSON.fromJson(version.stdout(), Map.class);
            if (!version.stderr().isEmpty() || !"interlis-validator".equals(info.get("tool"))
                    || !System.getProperty("product.version").equals(info.get("version"))) {
                throw new IllegalStateException("Wrong installed validator version:\n" + version.stdout() + version.stderr());
            }
            var commit = run(Path.of(System.getProperty("repo.root")), List.of("git", "rev-parse", "--verify", "HEAD"));
            commit.requireExit(0);
            require(commit.stdout().strip().equals(info.get("gitCommit")), "Wrong validator commit");
            var plain = runBundled(cwd, List.of(launcher, "--version"), environment);
            plain.requireExit(0);
            require(plain.stderr().contains(commit.stdout().strip()), "Missing commit in text version");
            Files.writeString(cwd.resolve("Smoke.ili"), """
                    INTERLIS 2.3;
                    MODEL Smoke AT "https://example.org" VERSION "1" =
                      TOPIC Data = CLASS Item = label : MANDATORY TEXT*3; END Item; END Data;
                    END Smoke.
                    """);
            String xtf = """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <TRANSFER xmlns="http://www.interlis.ch/INTERLIS2.3">
                      <HEADERSECTION VERSION="2.3" SENDER="smoke"><MODELS>
                        <MODEL NAME="Smoke" VERSION="1" URI="https://example.org"/>
                      </MODELS></HEADERSECTION>
                      <DATASECTION><Smoke.Data BID="b"><Smoke.Data.Item TID="i">
                        <label>%s</label>
                      </Smoke.Data.Item></Smoke.Data></DATASECTION>
                    </TRANSFER>
                    """;
            Files.writeString(cwd.resolve("reference data.xtf"), xtf.formatted("reference"));
            for (String value : List.of("ok", "long")) {
                String file = "-Daten ä " + value + ".xtf";
                Files.writeString(cwd.resolve(file), xtf.formatted(value));
                var result = runBundled(cwd, List.of(launcher, "--offline", "--json", "--repository", ".",
                        "--refdata", "reference data.xtf", "--", file), environment);
                int expected = value.equals("ok") ? 0 : 1;
                result.requireExit(expected);
                var report = (Map<?, ?>) JSON.fromJson(result.stdout(), Map.class);
                if (!Boolean.TRUE.equals(report.get("completed"))
                        || !Double.valueOf(expected).equals(report.get("exitCode"))
                        || !Double.valueOf(1).equals(report.get("objects"))
                        || expected == 1 && !result.stdout().contains("TEXT_TOO_LONG")) {
                    throw new IllegalStateException("Unexpected installed validator report: " + result.stdout());
                }
            }
        } finally {
            deleteTree(folder);
        }
    }

    static void extractArchive(Path archive, Path folder) throws Exception {
        boolean windows = System.getProperty("os.name").startsWith("Windows");
        try (var zip = new ZipFile(archive.toFile())) {
            var paths = new HashSet<Path>();
            for (var entry : zip.stream().toList()) {
                Path target = folder.resolve(entry.getName()).normalize();
                require(!entry.getName().contains("\\") && target.startsWith(folder)
                        && !target.equals(folder) && paths.add(target), "Unsafe or duplicate ZIP entry " + entry.getName());
                if (!windows) continue;
                if (entry.isDirectory()) Files.createDirectories(target);
                else {
                    Files.createDirectories(target.getParent());
                    try (var input = zip.getInputStream(entry)) { Files.copy(input, target); }
                }
            }
        }
        if (!windows) run(folder, List.of("unzip", "-q", archive.toString())).requireExit(0);
    }

    static String javaTool(String name) {
        return Path.of(System.getProperty("java.home"), "bin", name).toString();
    }

    static Result run(Path cwd, List<String> command) throws Exception {
        return run(cwd, command, Map.of());
    }

    private static Result run(Path cwd, List<String> command, Map<String, String> environment) throws Exception {
        return run(cwd, command, environment, Duration.ofSeconds(90));
    }

    static Result run(Path cwd, List<String> command, Map<String, String> environment, Duration timeout) throws Exception {
        return run(cwd, command, environment, timeout, false);
    }

    private static Result runBundled(Path cwd, List<String> command, Map<String, String> environment) throws Exception {
        return run(cwd, command, environment, Duration.ofSeconds(90), true);
    }

    private static Result run(Path cwd, List<String> command, Map<String, String> environment,
                              Duration timeout, boolean bundledJava) throws Exception {
        Path logs = Files.createTempDirectory("interlis-process-");
        Path stdout = logs.resolve("stdout"), stderr = logs.resolve("stderr");
        Process process = null;
        try {
            var builder = new ProcessBuilder(command).directory(cwd.toFile())
                    .redirectOutput(stdout.toFile()).redirectError(stderr.toFile());
            if (bundledJava) builder.environment().remove("JAVA_HOME");
            else builder.environment().put("JAVA_HOME", System.getProperty("java.home"));
            builder.environment().putAll(environment);
            process = builder.start();
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) throw new IOException("Process timed out: " + command);
            return new Result(process.exitValue(), Files.readString(stdout), Files.readString(stderr));
        } finally {
            if (process != null && process.isAlive()) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly().waitFor();
            }
            Files.deleteIfExists(stdout);
            Files.deleteIfExists(stderr);
            Files.delete(logs);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
