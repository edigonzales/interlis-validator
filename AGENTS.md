# Arbeitsregeln für interlis-validator

- Prüfe Branch, Index und Arbeitsbaum vor Änderungen. Erhalte fremde Änderungen. Lies [Architektur](docs/architecture.md) und die betroffenen [Verträge](docs/contracts/transfer-and-validation.md).
- Unterstütze INTERLIS 2.3 und 2.4. Die Reader sind Codecs. Modellgültigkeit prüft der Compiler, Datenwerte, Beziehungen und Topologie prüft der Validator. Datei- und Netzwerkzugriffe gehören in den Host. Fachliche DMAV-Funktionen bleiben beim externen Plugin.
- Erhalte unveränderliche Pläne sowie revisions- und sitzungsgebundene Daten. Bewahre Reihenfolge, Basketkontext und Herkunft. Ungeprüfte Regeln, nachgewiesene Fehler, Eingabefehler und Abbruch müssen unterscheidbar bleiben. Ressourcen auch bei Abbruch schliessen.
- Produktionscode und API-Namen sind Englisch. Pflege Javadoc, Beispiele, Verbraucher, Tests und Vertragsdokumente gemeinsam. Benenne betroffene Vertragsversionen, begründe kompatible Änderungen und versioniere Brüche.
- Verwende den Gradle-Wrapper mit Java 25 und expliziten JPMS-Abhängigkeiten. Wähle gezielte JUnit-Tests und echte ILI-/XTF-Fälle. Teste fachliche Ergebnisse und Isolation. Keine abgeschwächten Assertions oder separaten Testregister. Bei Paketänderungen siehe [Prüfablauf](.agents/skills/check-validator/SKILL.md).
- Veröffentlichungen brauchen einen konkreten Auftrag und erfolgen als Snapshots ausschliesslich durch die main-CI. Keine Releases oder Tags.
