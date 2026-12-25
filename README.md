# INTERLIS Validator

Der Validator prüft XTF-Lieferungen für INTERLIS 2.3 und 2.4 einschliesslich datensatzweiter Regeln, Zusatzmodellen und Geometrietopologie. Er steht als CLI und Java-SDK zur Verfügung.

## Voraussetzungen

Die Plattform-ZIPs enthalten Java 25. Für den Build aus einem Git-Checkout benötigst du ein JDK 25 und den mitgelieferten Gradle-Wrapper. Unter Windows verwende `gradlew.bat` und die `.bat`-Launcher.

## Eine XTF-Lieferung prüfen

```sh
./gradlew :interlis-validator-cli:installDist
interlis-validator-cli/build/install/interlis-validator/bin/interlis-validator --offline --json \
  interlis-validator-cli/src/test/resources/geometry/area-elevation-24/matching-elevations.xtf
```

Der Validator findet das Modell neben der Datei. Erwartet werden `"status":"passed"`, null Verletzungen und Exitcode 0. `--version --json` zeigt die Version und den Git-Commit des Validators.

## Dokumentation

[Übersicht](docs/README.md) · [CLI, Optionen und Exitcodes](docs/usage/validator.md) · [Java-SDK und Plugins](docs/usage/sdk.md) · [Build und Tests](docs/development/testing.md)
