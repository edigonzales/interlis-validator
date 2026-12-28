package guru.interlis.validator.cli;

import guru.interlis.execution.CancellationToken;
import guru.interlis.transfer.TransferReader.XtfEncoding;
import guru.interlis.xtf.XtfHeaderProbe;
import guru.interlis.validation.InputRole;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

record ValidationInput(Path path, InputRole role, XtfHeaderProbe.Header header,
                       guru.interlis.validation.host.CsvSource csv) {
    ValidationInput(Path path, InputRole role, XtfHeaderProbe.Header header) {
        this(path, role, header, null);
    }
    static ValidationInput probe(Path path, InputRole role, CancellationToken token)
            throws IOException, XtfHeaderProbe.InvalidHeader {
        token.throwIfCancellationRequested();
        try (var stream = Files.newInputStream(path)) {
            return new ValidationInput(path, role, XtfHeaderProbe.inspect(stream, 512, token));
        }
    }

    String format() {
        return csv != null ? "csv" : header.encoding() == XtfEncoding.XTF23 ? "xtf23" : "xtf24";
    }
}
