# Build und Tests

Der Build benötigt Git und ein JDK 25. Unter Windows verwende `gradlew.bat`.
Die öffentlichen Snapshots kommen von SOGEO. `interlisVersion` wählt den Compiler, `transferVersion` die Transferbibliotheken, `version` die eigene Artefaktversion in `gradle.properties`.

```sh
./gradlew --refresh-dependencies check packageTest :interlis-validator-bindist:validatorZip
./gradlew :interlis-validator-cli:test --tests '*ValidationModelTest'
./gradlew --include-build ../interlis-compiler check packageTest
```

- `check` führt die Modultests ohne externe Testsuite aus. `--tests` grenzt einen JUnit-Lauf ein.
- `packageTest` prüft das SDK-Beispiel auf Modul- und Klassenpfad und die per `validatorAppZip` erstellte Anwendung mit jlink-Laufzeit unter `build/distributions/apps`.
- `:interlis-validator-bindist:validatorZip` baut für Java 25 ein ZIP ohne Laufzeit unter `interlis-validator-bindist/build/distributions`.
- `--include-build` ersetzt passende Maven-Artefakte durch den lokalen Gradle-Build. `--refresh-dependencies` prüft auf neuere Snapshots.
- `./gradlew validatorTestSuite -PvalidatorTestSuiteDir=../suite-interlis` führt
  die Validator Test Suite gegen die modulare Validator-Installation aus. Gradle gibt den Commit
  des Suite-Checkouts aus. Die Ergebnisse liegen unter
  `build/conformance/validator-test-suite/` und `build/test-results/validatorTestSuiteAdapterTest/`.

## CI und Auslieferung

Linux und Windows testen die Anwendung und das SDK. Linux prüft zusätzlich die externe Suite und das portable ZIP. Die Plattform-ZIPs sind als Actions-Artefakte verfügbar. Nach erfolgreichen Prüfungen veröffentlicht ein Push auf main die fünf SDK-Module und das geprüfte portable ZIP über die geschützte Umgebung `jvm-snapshots`. Die CI vergleicht die öffentlichen Downloads mit dem geprüften ZIP und den darin enthaltenen JARs. Pull Requests und manuelle Läufe veröffentlichen nichts.

## Validator Test Suite

Die Klasse `GebaeudeRegister` darf den Namen ihres Topics tragen.
Der Compiler akzeptiert diese Modellierung in 2.3 und 2.4 gemäss
[Entscheidung 09](https://github.com/edigonzales/interlis-compiler/blob/main/docs/contracts/norm-decisions.md#decision-09).
Gradle kompiliert die unveränderten Originaltests zusammen mit dem
Validatoradapter. Die Suite prüft INTERLIS 2.3 und XTF 2.3 über den Launcher aus
der mit `installDist` gebauten Installation. Bei `RHE.T05a/b` und `RSU.T17a/d` übergibt
der Adapter die Suite-Modelle explizit, damit der XTF-Reader den abweichenden
Modellnamen oder die Version im Header diagnostiziert. Für einen Einzelfall
verwende beispielsweise `-PvalidatorTestSuiteFilter='.*ConstraintTest\.RKo_T09a'`.

Die [Abweichungsliste](../../testdata/conformance/validator-test-suite-deviations.tsv)
dokumentiert die erwarteten Befunde. Technische Fehler, unerwartete Failures,
ein inzwischen bestandener Baselinefall und eine leere Auswahl lassen die
Prüfung fehlschlagen.

Am Upstream-Stand `f307111` bestehen 222 von 223 Originaltests.
`RKo.T09a` prüft UNIQUE über Rollenpfade eingebetteter Beziehungen.
`RSU.T05a/b` prüfen Aussenrand und berührende Enklave in einem Randzug
(INTERLIS 2.3 §2.8.13.1, Figur 22).
`RPO.T02a/b` prüfen unzulässige Überlagerungen und Schnitte im
Segmentinneren. Bei `RPO.T02c` ist die Kreuzung zulässig, weil beide
Durchgänge dort einen Segmentendpunkt haben. Die
[Normauslegung](https://github.com/edigonzales/interlis-compiler/blob/main/docs/contracts/norm-decisions.md#gemeinsame-segmentendpunkte-bei-linienzügen)
dokumentiert diese Kompatibilitätsregel.

`RSU.T18a–e` prüfen `INTERLIS_ext.areAreas2` pro Objekt und `RSU.T19a–e`
prüfen `INTERLIS_ext.areAreas3` über eine Objektmenge. Beide Reihen
verwenden den TEXT-Pfad `Geom->Geom1->Geom2`. `T18d` und `T19e` sind
die positiven Originalfälle. ilivalidator 1.15.1 bestätigt die zehn Erwartungen.

Bei `RSU.T16a` akzeptieren
der native Validator und ilivalidator 1.15.1 den gelieferten Kurvenrand,
für den das Original einen Fehler erwartet.
Die [Abweichungen im Detail](validator-test-suite-deviations.md)
beschreiben die Originalerwartungen und die beobachteten Befunde.

`RAt.T09e/g` prüfen die numerische Bereichsprüfung nach Rundung auf
die Modellpräzision. `RAt.T11a/b` prüfen, dass der Validator ungültige BID und TID bei einem
wirksamen `UUIDOID`-Wertebereich auch in XTF 2.3 FULL ohne `OIDSPACES` meldet.
