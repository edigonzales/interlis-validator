# Architektur

Der Validator verwendet die Maven-Snapshots des [Compiler-SDK](https://github.com/edigonzales/interlis-compiler).
Compiler, Workspace, Repository, Modell, Transfer, XTF und CSV bleiben dort.
Der [Importstand](https://github.com/edigonzales/interlis-compiler/tree/69c182611ecbf3d35587af2b6411391941f40d35)
enthält die frühere Historie. JPMS-Namen, Maven-Koordinaten und die öffentliche Java-API 0.23 bleiben erhalten.

| Projekt | Direkte Abhängigkeiten | Aufgabe |
|---|---|---|
| `interlis-validation` | transfer | Revisionsgebundener Regelplan sowie lokale und datensatzweite Validierung neutraler Transferereignisse |
| `interlis-validation-host` | validation, repository, compiler, transfer, xtf, csv | INI, bedingte Modellauswahl, Scope, Meldungen, lokale Referenzen und HTTP-Cache |
| `interlis-validation-functions` | validation, compiler | Provider für ObjectPool, Text, Math und Elements, INTERLIS-Fragmentparser für Filter und Pfade |
| `interlis-validation-jts` | validation, JTS | Optionales JVM-Modul für analytische Geometrieoperationen |
| `interlis-validation-mvstore` | validation, H2 MVStore | Optionaler JVM-Speicher für einen Datensatzlauf |
| `interlis-validator-cli` | compiler, workspace, repository, transfer, xtf, csv, validation, validation-host, validation-functions, validation-jts, validation-mvstore, Gson | JVM-Host für Modellbeschaffung, XTF-Dateien und Validatorausgabe |
| `interlis-validator-bindist` | CLI | Plattformunabhängiges Maven-ZIP ohne Laufzeit |

## Ablauf

`interlis-validation` bindet Regeln an denselben Schema-Snapshot und prüft
neutrale Transferereignisse. Der Plan ist unveränderlich. Die lokale Sitzung
hält Basketkontext, Zähler und begrenzte Diagnosebeispiele. Die
Datensatzsitzung erfasst Darstellungsfehler bei der Aufnahme vor der
Auswahl der gespeicherten Werte. Sie verwendet einen vom Host
bereitgestellten Byte-Speicher.
Der Regelplan verweist auf die Revision des gebundenen Schemas.
Bei einer Einzelobjektprüfung liefert der Host das Objekt mit dem originalen
Basketkontext. Der Explorer führt die lokale Prüfung mit der JTS-Engine
ausserhalb der Swing-Ereignisverarbeitung aus.
Die Laufzeitabhängigkeiten des Validators bleiben Modell und Transferkern.
Der Host kann `interlis-validation-mvstore` für dateigestützte Prüfungen
wählen. Dieses Modul besitzt die temporären Dateien und bindet H2 MVStore.

Der [Validierungshost](usage/sdk.md#konfiguration-und-referenzdaten) löst
die Konfiguration vor der Modellplanung auf. Er verwendet die lokalen
DatasetIdx16-Kataloge aus `interlis-repository`. Für die Versionswahl teilen
sich Repository und Validator-CLI die Headerabfrage des XTF-Codecs über den
qualifizierten Repository-Export `guru.interlis.repository.header`. Das
Repository bereitet für jede verwendete Modellversion einen eigenen Transferplan
mit gebundenen Feldern vor. Nur der Plan ist über Kataloge hinweg wiederverwendbar.
Das unabhängige Mapping-Schema
enthält die unveränderte ilitools-Quelle `IliVRefData_V1_0` vom 1. Oktober 2025.
Die Primärtopics entstehen bei der Dekodierung. Das gebundene Fachschema bleibt
bei der anschliessenden Referenzauswahl unverändert.

Das [Funktions-API](contracts/transfer-and-validation.md#java-funktionen)
liegt in `interlis-validation`. Der Host wählt die Provider und übergibt
ihre Bindungen bei der Planung. Die CLI registriert die mitgelieferten
Provider aus `interlis-validation-functions` über denselben Vertrag.
Sie verwenden ausschliesslich öffentliche Schnittstellen. Die optionale
Geometrieengine besitzt die räumlichen Indizes. Die Datensatzsitzung
begrenzt die Lebensdauer von Auswahlen, Indizes und Flächenvereinigungen auf ihren Prüflauf.
Externe Provider können numerische Punktmengen halten. Die Geometrieengine verwaltet
räumliche Segmentindizes und die vorbereiteten Ringe der Flächenprüfung.
Die Mengenauswertung liefert externen Funktionen die ausgewählten Zeilen von
`ALL` mit ihrem Ursprung. ObjectPool bindet Filter über die öffentlichen
Syntax- und Validierungsdienste. Das externe [DMAV-Plugin](https://github.com/edigonzales/dmav-validation) verwendet den
abstrakten Geometriedienst, die JTS-Typen bleiben im Geometriemodul.
Nur die Validator-CLI lädt lokale Module
per `ServiceLoader` in eigene JPMS-Layer. Der Compiler bindet Deklarationen
und Attributpfade unabhängig von der Wahl der Implementierung. Die
Transferplanung isoliert die tatsächlich übertragenen Modellwurzeln vom
gemeinsamen Schema für Fach- und Validierungsmodelle.
