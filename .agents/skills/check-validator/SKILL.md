---
name: check-validator
description: Prüfe INTERLIS-Validierungsregeln, SDK-Einbettung, Validator-CLI oder Auslieferung samt betroffenen Speicherprofilen, Exitcodes und der externen Validator Test Suite.
---

Lies [Verträge](../../../docs/contracts/transfer-and-validation.md) und [Testanleitung](../../../docs/development/testing.md).

1. Reproduziere den Fall mit einem kleinen ILI-/XTF-Paar und einer passenden JUnit-Auswahl. Prüfe bei Datenregeln den gültigen und den fehlerhaften Fall sowie fehlenden Kontext. Vergleiche bei Speicheränderungen `memory`, `mvstore` und `file-pool`. Trenne Code 1 für Verletzungen von Code 5 für offene Prüfungen.
2. Verwende bei SDK- oder Launcheränderungen `./gradlew packageTest`. Der Test startet die entpackte CLI ohne System-Java und kompiliert das öffentliche Beispiel auf Klassen- und Modulpfad.
3. Prüfe betroffene externe Fälle mit `./gradlew validatorTestSuite -PvalidatorTestSuiteDir=../suite-interlis` und bei Bedarf `-PvalidatorTestSuiteFilter`. Prüfe Abweichungen gegen das Original und die dokumentierte Normauslegung. Ändere die Baseline nur mit fachlicher Begründung.
4. Teste bei Verbraucherverträgen auch den lokalen Composite Build in dmav-validation oder interlis-explorer. Prüfe bei Änderungen an der Versionsausgabe aus dmav-validation mit `./gradlew --include-build ../interlis-validator :interlis-validator:packageTest installDist`, dass der eingebettete Validator seinen eigenen Git-Stand nennt. Dokumentiere die ausgeführten Tests und offene Grenzen.
