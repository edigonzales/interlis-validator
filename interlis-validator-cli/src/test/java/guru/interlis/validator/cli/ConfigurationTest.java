package guru.interlis.validator.cli;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import guru.interlis.execution.CancellationToken;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class ConfigurationTest {
    private static final Path EXAMPLE = Path.of(System.getProperty("repo.root"), "examples/sdk/validation/functions");
    private static final String BID = "b0f1ce9e-7387-47eb-a7be-dcabeda9c420";
    @TempDir Path dir;

    private JsonObject run(int expected, String... options) {
        var args = new ArrayList<>(List.of("--json"));
        if (!List.of(options).contains("--online-refdata")) args.add("--offline");
        args.addAll(List.of(options));
        var stdout = new StringWriter();
        var stderr = new StringWriter();
        int status = ValidatorCommand.run(args, dir, new PrintWriter(stdout), new PrintWriter(stderr), CancellationToken.none());
        assertEquals(expected, status, stdout + " " + stderr);
        var json = JsonParser.parseString(stdout.toString()).getAsJsonObject();
        assertEquals(expected, json.get("exitCode").getAsInt());
        return json;
    }

    private void write(String name, String value) throws Exception {
        Files.createDirectories(dir.resolve(name).getParent());
        Files.writeString(dir.resolve(name), value);
    }

    private void points() throws Exception {
        for (String name : List.of("Points.ili", "HeightChecks.ili", "points.xtf"))
            Files.copy(EXAMPLE.resolve(name), dir.resolve(name));
    }

    private static String mapping(String entries) {
        return """
                <i:transfer xmlns:i="http://www.interlis.ch/xtf/2.4/INTERLIS" xmlns="http://www.interlis.ch/xtf/2.4/IliVRefData_V1_0">
                 <i:headersection><i:models><i:model>IliVRefData_V1_0</i:model></i:models><i:sender>test</i:sender></i:headersection>
                 <i:datasection><Mapping i:bid="%s">%s</Mapping></i:datasection>
                </i:transfer>
                """.formatted(BID, entries);
    }

    private static String entry(String fields) {
        return "<RefData i:tid=\"r1\">" + fields + "</RefData>";
    }

    @Test void inheritsViaBothReferencesAndExplainsInactiveConditionsWithoutReadingPlugins() throws Exception {
        write("config/base.ini", """
                ["PARAMETER"]
                additionalModels="First;Second"
                [interlis.validator]
                scope=BE
                [interlis.validator.model.Points]
                additionalModels=HeightChecks
                """);
        write("config/other.ini", "[interlis.validator]\nscope=FR\n");
        write("messages.ini", "[CONFIGURATION]\nbaseConfig=file:config/base.ini;file:config/other.ini\n");
        write("project.ini", """
                [CONFIGURATION]
                org.interlis2.validator.config=file:messages.ini
                ["PARAMETER"]
                additionalModels="Second;Third"
                """);
        var base = run(0, "--explain-config", "--config", "project.ini", "--plugin", "missing.jar");
        assertEquals("BE", base.get("validationScope").getAsString());
        assertEquals("[\"First\",\"Second\",\"Third\"]", base.get("validationModels").toString());
        assertEquals(4, base.getAsJsonArray("configFiles").size());
        write("reset.ini", "[ch.ehi.ilivalidator]\nconfig=file:project.ini\n[PARAMETER]\nadditionalModels=NULL\n");
        var changed = run(0, "--config", "reset.ini", "--explain-config", "--model", "Points", "--scope", "SO");
        assertEquals("SO", changed.get("validationScope").getAsString());
        assertEquals("[\"HeightChecks\"]", changed.get("validationModels").toString());
        assertTrue(changed.get("assignments").toString().contains("overridden"));
    }

    @Test void rejectsCyclesUnknownOptionsAndDuplicateKeysWithLocation() throws Exception {
        write("a.ini", "[CONFIGURATION]\nbaseConfig=file:b.ini");
        write("b.ini", "[ch.ehi.ilivalidator]\nconfig=file:./a.ini");
        assertTrue(run(2, "--config", "a.ini", "--explain-config").toString().contains("cycle"));
        write("b.ini", "[PARAMETER]\ndegeneratedArcValidation=off");
        assertTrue(run(2, "--config", "a.ini", "--explain-config").toString().contains("b.ini:2 Unsupported [PARAMETER] degeneratedArcValidation"));
        write("b.ini", "[interlis.validator]\nscope=BE\nscope=SO");
        assertTrue(run(2, "--config", "b.ini", "--explain-config").toString().contains("b.ini:3 Repeated scope"));
    }

    @Test void bindsLocalizedMessagesToTheActiveModelForAllOutputs() throws Exception {
        points();
        write("project.ini", """
                [interlis.validator.model.Missing]
                additionalModels=NeverLoaded
                [interlis.validator.model.Points]
                additionalModels=HeightChecks
                ["Missing.Data.Measure.Unknown"]
                message="Inactive"
                ["HeightChecks.Checks.Measured.NonZero"]
                message="No zero"
                message_fr="Hauteur non nulle"
                """);
        var result = run(1, "--config", "project.ini", "--language", "fr", "--log", "errors.log",
                "--xtflog", "errors.xtf", "points.xtf");
        assertEquals(1, result.get("violations").getAsLong());
        assertTrue(result.toString().contains("Hauteur non nulle"));
        for (var file : List.of("errors.xtf", "errors.log"))
            assertTrue(Files.readString(dir.resolve(file)).contains("Hauteur non nulle"));
        assertTrue(run(1, "--config", "project.ini", "points.xtf").toString().contains("No zero"));
        write("bad.ini", "[Points.Survey.Point.Missing]\nmessage=No");
        assertTrue(run(2, "--config", "bad.ini", "points.xtf").toString().contains("Unknown constraint"));
    }

    @Test void noMatchDiscardsEvenAlreadyDetectedLocalViolationsAndDirectReferences() throws Exception {
        points();
        var input = Files.readString(dir.resolve("points.xtf"));
        write("bad.xtf", input.replace("<number>001</number>", ""));
        write("other.xtf", input.replace("i:bid=\"data\"", "i:bid=\"other\""));
        write("mapping.xtf", mapping(entry("<scope>449</scope><refdata>file:unused.xtf</refdata>")));
        assertTrue(run(1, "bad.xtf").toString().contains("REQUIRED_VALUE_MISSING"));
        var result = run(5, "--scope", "2548", "--refmapping", "mapping.xtf", "--refdata", "other.xtf",
                "--log", "attempt.log", "--xtflog", "attempt.xtf", "bad.xtf");
        assertFalse(result.get("completed").getAsBoolean());
        assertFalse(result.has("violations"));
        assertEquals("reference selection", result.get("phase").getAsString());
        for (var text : List.of(Files.readString(dir.resolve("attempt.log")), Files.readString(dir.resolve("attempt.xtf")),
                result.toString())) {
            assertFalse(text.contains("REQUIRED_VALUE_MISSING"), text);
            assertTrue(text.contains("No matching reference"), text);
        }
    }

    @Test void lastEmptyBasketChoosesMappingsRelativeToTheirOwnDirectoryAndUnionsAllMatches() throws Exception {
        points();
        write("Points.ili", Files.readString(dir.resolve("Points.ili")).replace("END Points.",
                "TOPIC More = CLASS Other = END Other; END More; END Points."));
        var xtf = Files.readString(dir.resolve("points.xtf"));
        write("more.xtf", xtf.replaceAll("(?s)<Survey.*?</Survey>", "<More i:bid=\"last\"/>"));
        for (var id : List.of("a", "b", "c"))
            write(id + ".xtf", xtf.replaceAll("(?s)<Survey.*?</Survey>", "<Survey i:bid=\"ref" + id + "\"/>"));
        write("cfg/mapping.xtf", mapping("""
                <RefData i:tid="s"><scope>449</scope><refdata>file:../b.xtf</refdata></RefData>
                <RefData i:tid="t"><topic>Points.More</topic><refdata>file:../c.xtf</refdata></RefData>
                <RefData i:tid="i"><ignore>true</ignore><topic>Points.More</topic><refdata>file:missing.xtf</refdata></RefData>
                <RefData i:tid="e"><topic>Points.More</topic><scope>449</scope><refdata>file:../a.xtf</refdata></RefData>
                """));
        write("cfg/project.ini", "[ch.ehi.ilivalidator]\nrefmapping=file:mapping.xtf\n");
        var args = List.of("--config", "cfg/project.ini", "--scope", "449", "--refdata", "a.xtf", "points.xtf");
        var first = run(0, args.toArray(String[]::new));
        assertEquals(1, first.getAsJsonArray("mappedReferences").size());
        var all = new ArrayList<>(args);
        all.add("more.xtf");
        var result = run(0, all.toArray(String[]::new));
        assertEquals(3, result.getAsJsonArray("mappedReferences").size());
        assertEquals(5, result.getAsJsonArray("inputs").size());
        assertEquals("[\"Points.Survey\",\"Points.More\"]", result.get("primaryTopics").toString());
        assertEquals(3, result.get("objects").getAsInt());
        write("only.xtf", mapping(entry("<topic>Points.More</topic><refdata>file:c.xtf</refdata>")));
        run(5, "--refmapping", "only.xtf", "points.xtf");
        assertEquals("[\"Points.Survey\"]", run(0, "--refmapping", "only.xtf", "points.xtf", "more.xtf")
                .get("unmatchedTopics").toString());
    }

    @Test void extraHeaderNamesAreMetadataWithExplicitModelsOrLateReferences() throws Exception {
        points();
        var xml = Files.readString(dir.resolve("points.xtf")).replace("</i:models>",
                "<i:model>Unused</i:model></i:models>");
        write("extra.xtf", xml);
        run(0, "--model", "Points", "extra.xtf");
        run(3, "extra.xtf");
        write("mapping.xtf", mapping(entry("<topic>Points.Survey</topic><refdata>file:extra.xtf</refdata>")));
        run(0, "--refmapping", "mapping.xtf", "points.xtf");
        write("extra.xtf", xml.replace(">Unused<", ">not valid<"));
        run(1, "--model", "Points", "extra.xtf");
    }

    @Test void unexpectedReferenceModelRequiresExplicitRootAndCannotTriggerAnotherMapping() throws Exception {
        points();
        write("Other.ili", Files.readString(dir.resolve("Points.ili")).replace("Points", "Other"));
        write("other.xtf", Files.readString(dir.resolve("points.xtf")).replace("Points", "Other").replace("data\"", "ref\""));
        write("mapping.xtf", mapping("""
                <RefData i:tid="r"><topic>Points.Survey</topic><refdata>file:other.xtf</refdata></RefData>
                <RefData i:tid="u"><topic>Other.Survey</topic><refdata>file:missing.xtf</refdata></RefData>
                """));
        assertTrue(run(2, "--refmapping", "mapping.xtf", "points.xtf").toString().contains("--ref-model Other"));
        var result = run(0, "--refmapping", "mapping.xtf", "--ref-model", "Other", "points.xtf");
        assertEquals(3, result.get("objects").getAsInt());
    }

    @Test void rejectsNonConformingMappingsInsteadOfNormalizingInput() throws Exception {
        points();
        String valid = mapping(entry("<topic>Points.Survey</topic><refdata>file:points.xtf</refdata>"));
        for (var invalid : List.of(valid.replace(BID, BID.toUpperCase(Locale.ROOT)),
                valid.replace("file:points", "./points"), valid.replace("<topic>Points.Survey</topic>", ""))) {
            write("mapping.xtf", invalid);
            var report = run(2, "--refmapping", "mapping.xtf", "points.xtf");
            assertEquals("configuration", report.get("phase").getAsString());
        }
    }

    @Test void explicitScopeOverridesTheRuntimeFallbackAndRemainsText() throws Exception {
        points();
        write("IliVRuntime_V1_0.ili", """
                INTERLIS 2.4;
                MODEL IliVRuntime_V1_0 AT "mailto:ceis@localhost" VERSION "2025-10-01" =
                  PARAMETER Scope : TEXT*250;
                END IliVRuntime_V1_0.
                """);
        write("HeightChecks.ili", Files.readString(dir.resolve("HeightChecks.ili"))
                .replace("IMPORTS Points;", "IMPORTS Points, IliVRuntime_V1_0;")
                .replace("doubled <> 0.00", "PARAMETER IliVRuntime_V1_0.Scope == \"0449\""));
        write("validation.ini", "[PARAMETER]\nadditionalModels=HeightChecks\n[interlis.validator]\nscope=other");
        var bound = run(0, "--config", "validation.ini", "--scope", "0449", "--parameter",
                "IliVRuntime_V1_0.Scope=BE", "points.xtf");
        assertEquals("0449", bound.get("validationScope").getAsString());
        assertEquals("supplied-dataset", bound.get("scope").getAsString());
        var fallback = run(1, "--config", "validation.ini", "--parameter", "IliVRuntime_V1_0.Scope=BE", "points.xtf");
        assertEquals("BE", fallback.get("validationScope").getAsString());
        assertEquals(2, fallback.get("violations").getAsInt());
    }

    @Test void httpsCatalogueAndMappingUseOriginalLocationsAndOnlyFetchSelectedData() throws Exception {
        points();
        var previousHome = System.getProperty("user.home");
        var previousTls = javax.net.ssl.HttpsURLConnection.getDefaultSSLSocketFactory();
        try (var server = new LocalHttps(dir)) {
            System.setProperty("user.home", dir.toString());
            javax.net.ssl.HttpsURLConnection.setDefaultSSLSocketFactory(server.tls.getSocketFactory());
            var root = server.root;
            server.files.put("/repo/ilidata.xml", """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <TRANSFER xmlns="http://www.interlis.ch/INTERLIS2.3">
                    <HEADERSECTION SENDER="test" VERSION="2.3"><MODELS>
                    <MODEL NAME="DatasetIdx16" VERSION="2018-11-21" URI="mailto:ce@eisenhutinformatik.ch"/>
                    </MODELS></HEADERSECTION>
                    <DATASECTION><DatasetIdx16.DataIndex BID="a">
                    %s%s%s
                    </DatasetIdx16.DataIndex></DATASECTION></TRANSFER>
                    """.formatted(metadata("profile", "text/plain", "cfg/profile.ini"),
                    metadata("mapping", "text/xml", "map/index.xtf"), metadata("data", "text/xml", "ref/data.xtf")));
            server.files.put("/repo/cfg/profile.ini", "[CONFIGURATION]\nbaseConfig=file:base.ini\n");
            server.files.put("/repo/cfg/base.ini", "[interlis.validator]\nrefmapping=ilidata:mapping\n");
            server.files.put("/repo/map/index.xtf", mapping("""
                    <RefData i:tid="a"><scope>0449</scope><refdata>ilidata:data</refdata>
                    <refdata>%s/direct.xtf</refdata><refdata>file:relative.xtf</refdata></RefData>
                    <RefData i:tid="b"><scope>449</scope><refdata>%s/unused.xtf</refdata></RefData>
                    """.formatted(root, root)));
            for (String path : List.of("ref/data", "direct", "map/relative"))
                server.files.put("/repo/" + path + ".xtf", Files.readString(dir.resolve("points.xtf"))
                        .replaceAll("(?s)<Survey.*?</Survey>", "<Survey i:bid=\"" + Path.of(path).getFileName() + "\"/>"));
            var args = new ArrayList<>(List.of("--config", "ilidata:profile", "--data-repository", root,
                    "--scope", "0449", "points.xtf"));
            run(5, args.toArray(String[]::new));
            assertTrue(server.requests.isEmpty());
            args.add("--online-refdata");
            var result = run(0, args.toArray(String[]::new));
            assertEquals(3, result.getAsJsonArray("mappedReferences").size());
            assertTrue(result.get("resources").toString().contains("id=data version=1"));
            assertEquals(7, server.requests.size());
            assertFalse(server.requests.contains("/repo/unused.xtf"));
            args.removeLast();
            assertEquals(result.get("diagnostics"), run(0, args.toArray(String[]::new)).get("diagnostics"));
            assertEquals(7, server.requests.size());
            server.files.put("/repo/error.ini", "[CONFIGURATION]\nbaseConfig=file:/etc/local.ini");
            run(2, "--config", root + "/error.ini", "--online-refdata", "--explain-config");
            server.files.put("/repo/broken.xtf", "<transfer>");
            run(3, "--refdata", root + "/broken.xtf", "--online-refdata", "points.xtf");
            run(5, "--refdata", root + "/broken.xtf", "points.xtf");
        } finally {
            javax.net.ssl.HttpsURLConnection.setDefaultSSLSocketFactory(previousTls);
            System.setProperty("user.home", previousHome);
        }
    }

    private static String metadata(String id, String format, String path) {
        return """
                <DatasetIdx16.DataIndex.DatasetMetadata TID="%1$s"><id>%1$s</id><version>1</version>
                <owner>https://example.org</owner><files><DatasetIdx16.DataFile>
                <fileFormat>%2$s</fileFormat><file><DatasetIdx16.File><path>%3$s</path></DatasetIdx16.File></file>
                </DatasetIdx16.DataFile></files></DatasetIdx16.DataIndex.DatasetMetadata>
                """.formatted(id, format, path);
    }

    @Test void basketRulesDistinguishDeliveryAndReferencesAndExcludeObjects() throws Exception {
        points();
        String data = Files.readString(dir.resolve("points.xtf"));
        write("empty.xtf", data.replaceAll("(?s)<Survey.*?</Survey>", "<Survey i:bid=\"empty\"/>"));
        write("header.xtf", data.replaceAll("(?s)<Survey.*?</Survey>", ""));
        var config = "[ch.ehi.ilivalidator]\nmodels=Points\nmandatoryBaskets=Points.Survey\nbannedBaskets=ANY\n";
        write("rules.ini", config);
        run(0, "--config", "rules.ini", "empty.xtf");
        run(1, "--config", "rules.ini", "header.xtf");
        run(0, "--config", "rules.ini", "--refdata", "empty.xtf", "header.xtf");
        run(1, "--separate-models", "--config", "rules.ini", "--refdata", "empty.xtf", "header.xtf");
        write("rules.ini", "[PARAMETER]\noptionalBaskets=Points.More\n");
        run(1, "--config", "rules.ini", "points.xtf");
        write("rules.ini", "[PARAMETER]\nmandatoryBaskets=ANY\nbannedBaskets=Points.Survey\n");
        run(0, "--config", "rules.ini", "points.xtf");
        write("rules.ini", "[PARAMETER]\nskippedBaskets=Points.Survey\nbannedBaskets=ANY\n");
        assertEquals(0, run(0, "--config", "rules.ini", "points.xtf").get("objects").getAsInt());
        run(1, "--config", "rules.ini", "--refdata", "empty.xtf", "points.xtf");
        write("rules.ini", config + "skipBaskets=Points.Survey\n");
        run(1, "--config", "rules.ini", "points.xtf");
        run(0, "--config", "rules.ini", "--refdata", "empty.xtf", "points.xtf");
        write("rules.ini", "[PARAMETER]\nmandatoryBaskets=Points.Survey;bad\n");
        run(2, "--config", "rules.ini", "points.xtf");
    }

    @Test void xtf23AdditionalTopicsAreCollectedOnceAcrossRepeatedBaskets() throws Exception {
        write("Data.ili", """
                INTERLIS 2.3;
                MODEL Data AT "https://example.org" VERSION "1" =
                  TOPIC Base = CLASS Item = END Item; END Base;
                  TOPIC Extra EXTENDS Base = CLASS Extension = END Extension; END Extra;
                END Data.
                """);
        write("data.xtf", """
                <?xml version="1.0" encoding="UTF-8"?>
                <TRANSFER xmlns="http://www.interlis.ch/INTERLIS2.3">
                  <HEADERSECTION SENDER="test" VERSION="2.3">
                    <MODELS><MODEL NAME="Data" VERSION="1" URI="https://example.org"/></MODELS>
                  </HEADERSECTION>
                  <DATASECTION>
                    <Data.Base BID="b1" TOPICS="Data.Extra"/>
                    <Data.Base BID="b2" TOPICS="Data.Extra"/>
                  </DATASECTION>
                </TRANSFER>
                """);
        write("rules.ini", "[PARAMETER]\nmandatoryBaskets=Data.Base\nbannedBaskets=ANY\n");
        run(0, "--config", "rules.ini", "data.xtf");
        write("rules.ini", "[PARAMETER]\nbannedBaskets=Data.Base\n");
        run(1, "--config", "rules.ini", "data.xtf");
        write("mapping.xtf", mapping(entry("<topic>Data.Extra</topic><refdata>file:data.xtf</refdata>")));
        var result = run(0, "--refmapping", "mapping.xtf", "data.xtf");
        assertEquals("[\"Data.Base\",\"Data.Extra\"]", result.get("primaryTopics").toString());
        assertEquals("[\"Data.Base\"]", result.get("unmatchedTopics").toString());
        assertEquals(1, result.getAsJsonArray("inputs").size());
    }
}
