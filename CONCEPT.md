# Konzept: Neues metrics-aggregation-plugin

Stand: 11. Dezember 2026

## Ziel

Das veraltete metrics-aggregation-plugin (entstanden aus der Masterarbeit von Andreas Pabst, siehe `Masterarbeit_Andreas_Pabst.pdf`) wird komplett neu geschrieben. Es sammelt Metriken aus anderen Jenkins-Plugins (Coverage, Warnings, Forensics, JUnit) und stellt sie gemeinsam im Stil des neuen UI des Coverage- und Warnings-Plugins dar.

Erste Visualisierungen:

- Overview
- TreeMap
- Scatter-Plot
- Tabelle (Dateien, Methoden)

Die alten Klassen werden nicht übernommen, nur die Ideen. Den PMD-Teil der Masterarbeit braucht es nicht mehr, Software-Metriken liefert inzwischen der `MetricsParser` im coverage-model.

## Grundentscheidung: coverage-model als Metrik-Modell

Ein eigenes, zweites Metrik-Modell ist nicht nötig. Das coverage-model enthält schon alles Wesentliche:

- Das Enum `Metric` kennt bereits `WARNINGS`, `ERRORS`, `BUGS`, `DUPLICATIONS`, `VULNERABILITIES`, `AUTHORS`, `COMMITS`, `CODE_CHURN`, `TESTS`, `TEST_SUCCESS_RATE`, LOC, NCSS und die Komplexitäten.
- Der `Node`-Baum (Module → Package → File → Class → Method) mit eingebauter Aggregation (SUM/MEAN, `MetricAggregation` OVERALL/MAXIMUM/MINIMUM) ersetzt `ClassMetricsMeasurement`, `MethodMetricsMeasurement`, `MetricsTreeNode` und die alte Merge-Logik.
- Formatter, Tendenz (`MetricTendency`) und Serialisierung sind vorhanden.

Bewusste Einschränkung: `Metric` ist ein geschlossenes Enum. Fremde Plugins können keine eigenen Metriken mitbringen. Da die relevanten Quellen alle aus eigener Hand stammen, bleiben wir beim Enum; neue Metriken kommen per Release ins coverage-model. Beschreibungen der Metriken bleiben lokalisiert im `HelpModel` des Coverage-Plugins, nicht im Modell.

## Änderungen im coverage-model (Schritt 1, erledigt)

1. Neuer `MetricValueType.FILE_METRIC` für `WARNINGS`, `BUGS`, `ERRORS`, `DUPLICATIONS`, `VULNERABILITIES`, `AUTHORS`, `COMMITS`, `CODE_CHURN`. Für diese Metriken liefern `getTargetNodes()`/`getTargetNodeMetric()` Dateien statt Klassen. Das Coverage-Plugin (`WorstValuesModel`, `HelpModel`, `HotspotsModel`) behandelt `FILE` bereits.
2. Fix im `FileNodeMerger`: Werte, die direkt an einer Datei hängen und keine Coverage sind, gingen beim Merge verloren (nur Coverage aus Zeilenzählern und die Komplexität der Quelle blieben erhalten). Jetzt bleiben alle Nicht-Coverage-Werte beider Dateien erhalten; bei gleicher Metrik gewinnt der schlechtere Wert (`selectWorse`, gleiche Regel wie in `Node.merge`). Die Sonderbehandlung für `CYCLOMATIC_COMPLEXITY` entfällt.
3. Neuer `FileMetricTest`: Zielknoten, OVERALL/MAX/MIN nach Merge eines Coverage-Baums mit einem Baum mit Dateiwerten, Line Coverage bleibt erhalten, Klassenwerte werden pro Datei summiert, schlechterer Wert bei gleicher Metrik, Werte verschiedener Metriken beider Dateien bleiben erhalten.

Hinweis: Die Fallback-Logik in `ValueCalculator.collectTargetValues` nutzt gespeicherte Werte auf gröberer Ebene, wenn Klassen keinen Wert haben. Die Aggregation von Dateiwerten hätte also auch ohne `FILE_METRIC` funktioniert; der neue Typ korrigiert vor allem die Zielknoten für Listen in der UI.

Erledigt: PR #383 (Branch `file-metrics`), released als coverage-model 0.86.0.

## coverage-model-api-plugin (Schritt 2, erledigt)

Wird benötigt: Das Coverage-Plugin bündelte `coverage-model-x.y.z.jar` direkt in `WEB-INF/lib`. Bündelt ein zweites Plugin dieselbe Bibliothek, entstehen Classloader-Konflikte (die `Node`-Klassen beider Plugins sind verschieden, ein Cast schlägt fehl). Vorlage ist das `analysis-model-api-plugin`.

Stand:

- Repository `coverage-model-api-plugin` (Hosting-Request bei jenkinsci durch), erstes Release `0.86.0-13.v16ea_05ef2429`. Die Plugin-Version beginnt mit der Version des coverage-model (`revision = ${coverage-model.version}`).
- Das API-Plugin bündelt nur `coverage-model` (`hpi.strictBundledArtifacts`), die übrigen Bibliotheken kommen über `plugin-util-api` und `jackson3-api`. Die Klassen des Modells stehen in seiner `hudson.remoting.ClassFilter`.
- Das Coverage-Plugin hängt seit jenkinsci/coverage-plugin#923 vom API-Plugin ab (released als `4.3658.v99c44c55d30c`) und bündelt das Modell nicht mehr.
- Neue serialisierbare Klassen im coverage-model müssen ab jetzt in der `ClassFilter` des API-Plugins registriert werden.

## Architektur des neuen Plugins

### Extension Point

```java
public abstract class MetricsProvider implements ExtensionPoint {
    public abstract String getId();                     // "warnings", "forensics", "coverage"
    public abstract String getDisplayName();
    public abstract Set<Metric> getProvidedMetrics();   // Doku, Konflikt-Check, Spaltenauswahl
    public abstract Node createTree(Run<?, ?> run, FilteredLog log); // leerer ModuleNode als NullObject
}
```

Kein `null` im Plugin: fehlende Ergebnisse werden über NullObjects (z. B. leerer `ModuleNode`) abgebildet.

### Provider

Zunächst im Metrics-Plugin selbst, mit optionalen Dependencies und `@OptionalExtension(requirePlugins = ...)` aus dem Variant-Plugin (`@Extension(optional = true)` ist deprecated). So muss in Warnings und Forensics vorerst nichts released werden. Ziel ist der Umzug der Provider in die jeweiligen Plugins (siehe „Provider in die jeweiligen Plugins umsiedeln“).

- Coverage: Node aus `CoverageBuildAction.getResult()` übernehmen (mit oder ohne Coverage-Werte, konfigurierbar).
- Warnings: alle `ResultAction`s eines Builds → `Report` → nach Datei gruppieren → FileNodes mit WARNINGS/ERRORS. Die Logik aus dem alten `WarningsMetricsProviderFactory` kann als Vorlage dienen.
- Forensics: `RepositoryStatistics` → FileNodes mit AUTHORS, COMMITS, CODE_CHURN.
- JUnit: `TESTS` und `TEST_SUCCESS_RATE` je Testklasse (siehe „JUnit-Provider“, umgesetzt in PR #59).

Regel: Jede Metrik gehört genau einem Provider. Der Provider fasst intern selbst zusammen (z. B. Summe über alle `ResultAction`s). Der Aggregator merged nur Bäume mit disjunkten Metriken und protokolliert Konflikte (der Merge nimmt bei gleicher Metrik den schlechteren Wert, das ist für Zähler aus zwei Quellen falsch).

### Aggregator

Baut einen kanonischen Baum mit workspace-relativen, normalisierten Pfaden als Schlüssel und hängt die FileNodes der Provider dort ein (`FileNode.getId()` = relativer Pfad + Name). Größtes Risiko ist die Pfad-Identität: Warnings liefert oft absolute Pfade, Forensics relative zum Repository-Root, Coverage relative zu Source-Roots (`PathResolver` im Coverage-Plugin). Dafür zuerst Tests schreiben.

### Berechnungszeitpunkt

- Phase 1: transient über `TransientActionFactory<Run>` (wie `RunTabFactory` im Coverage-Plugin). Kein Pipeline-Step nötig. Umgesetzt: Cache `WeakHashMap<Run, SoftReference<ModuleNode>>` in `MetricsRunTab`, laufende Builds werden nicht gecacht.
- Phase 2: optionaler Step `recordMetrics`, der den aggregierten Node persistiert (wie `CoverageXmlStream`). Erst damit Trends, Deltas zum Referenz-Build und Quality Gates.

## Stand der Umsetzung (Schritt 3 und erste UI)

Branch `aggregation-model`, Draft-PR jenkinsci/metrics-aggregation-plugin#41. Die alten Klassen, Views, JS-Charts, die Spalte und der PMD-Teil sind entfernt.

Pakete:

- `model`: `MetricsProvider` (Extension Point wie oben), `MetricsAggregator`, `PathNormalizer`.
- `providers`: `CoverageMetricsProvider`, `WarningsMetricsProvider`, `JUnitMetricsProvider` und die zugehörigen `TrendChartProvider`, alle mit `@OptionalExtension(requirePlugins = "coverage" | "warnings-ng" | "junit")` und optionalen Dependencies; `variant` ist deshalb eine Pflicht-Dependency. Der `ForensicsMetricsProvider` lag ursprünglich auch hier und ist nach `forensics-api` umgezogen (siehe „Provider in die jeweiligen Plugins umsiedeln“).
- `view`: `MetricsRunTabFactory`, `MetricsRunTab` (`jenkins.model.Tab`, neue Build-Seite und Legacy-Layout), `MetricsTableModel`.

Details:

- `PathNormalizer` arbeitet nur auf Strings (Dateien liegen auf dem Agent): `normalize()` (Backslashes, `.`/`..`, Laufwerksbuchstabe groß), `relativize(path, base)` (Workspace-Präfix entfernen, Windows ohne Groß-/Kleinschreibung), `getFileName()`.
- `MetricsAggregator` kopiert alle `FileNode`s der Provider, normalisiert den Pfad und merged Dateien mit gleichem Pfad über `Node.merge`. Die Pakete des aggregierten Baums sind die Ordner der Pfade (`src/main/java/edu/hm` → `src.main.java.edu.hm`). Meldet derselbe Wert einer Datei aus mehreren Quellen, wird ein Fehler protokolliert und der schlechtere Wert genommen. Stimmen die Dateinamen bei gleichem Pfad nicht überein, wird die zweite Datei übersprungen (`Node.setName` ist package-private).
- Coverage: Die Dateien aller `CoverageBuildAction`s werden über ihren Pfad zusammengeführt (noch nicht konfigurierbar, ob Coverage-Werte übernommen werden). `Node.merge(List)` reicht nicht: die Wurzeln der Ergebnisse (z. B. Coverage, Software-Metriken, PIT) haben verschiedene Namen und landen sonst nebeneinander in einem `ContainerNode`, jede Datei erschiene mehrfach. Doppelte Coverage-Metriken (z. B. LINE aus zwei JaCoCo-Läufen) werden protokolliert, bei Software-Metriken gewinnt ohne Meldung der schlechtere Wert (JaCoCo und der METRICS-Parser liefern beide die Cyclomatic Complexity). Geliefert werden alle Metriken außer Containern und `FILE_METRIC`.
- Warnings: Issues aller `ResultAction`s nach Datei gruppiert, Pfad über `relativize(issue.getAbsolutePath(), issue.getPath())`. `ERRORS` = Severity ERROR (nur wenn > 0), `WARNINGS` = übrige Issues. Issues ohne Datei werden ignoriert.
- Forensics: `FileStatistics` aller `ForensicsBuildAction`s → AUTHORS, COMMITS, CODE_CHURN.
- Tab „Insights“ (de: „Einblicke“), URL `insights`. `metrics` scheidet aus, weil Coverage-Ergebnisse mit der ID `metrics` dieselbe URL belegen (die gespeicherte Action gewinnt), `metrics-aggregation` war zu lang. Tabelle mit Datei, Ordner und einer Spalte pro Metrik (`DetailedCell` mit Anzeige- und Sortierwert, „-“ ohne Wert).
- Spaltenauswahl: eigener Dialog „Spalten“ (Jenkins `dialog.modal`, Inhalt aus einem `<template>`) statt des `colvis`-Buttons von DataTables (dessen Liste scrollt bei vielen Metriken nicht, weil das Popover im scrollenden `table-responsive`-Container hängt). Gruppen: Datei (Ordner), Coverage (`MetricValueType.COVERAGE`), Software-Metriken (METRIC, METHOD_METRIC, CLASS_METRIC), je Provider die `FILE_METRIC`s, „Sonstige“. Gruppen-Checkbox mit Zwischenzustand, Voreinstellungen „Standard“ und „Alle“. Standardmäßig sichtbar: Line, Branch, Mutation, LOC, Cyclomatic Complexity, Warnings, Errors, Authors, Commits, Code Churn. Die Spalten werden über `columns.name` angesprochen.
- Dateifilter in der App-Bar: Alle Dateien, Quelldateien (Coverage oder Software-Metriken), Dateien mit Warnungen (WARNINGS, ERRORS, BUGS, DUPLICATIONS, VULNERABILITIES > 0), jeweils mit Anzahl. Standard: Quelldateien, falls vorhanden. Filter im Browser über `$.fn.dataTable.ext.search` und Zeilen-Flags `sourceFile`/`withWarnings`, Auswahl in `localStorage`.
- Zustand der Tabelle (sichtbare Spalten, Sortierung) mit festem Schlüssel `metrics-aggregation-files`, also für alle Builds gleich; Seitenlänge „Optimal“.
- Dafür erweitert: `data-tables-api` (jenkinsci/data-tables-api-plugin#753, Release `2.3.8-1673.vf661a_d2c895c`): `ColumnBuilder.withVisible/withName/withClassName`, `TableConfiguration.columnVisibility()` und `stateSave(String key)`. Details zur Recherche in `.claude/notes/metrics-column-selection.md` der Entwicklungsumgebung.

- Sidepanel und Scatter-Plot (Branch `scatter-plot`): Beide Seiten nutzen `l:run-subpage` (auch im Legacy-Layout) mit einem eigenen Sidepanel (`insights-sidepanel.jelly`: Dateien, Streudiagramm) links und dem Inhalt rechts, Layout wie im Coverage-Plugin (`insights.css`). `insights.js` markiert den Tab „Insights“ und den aktiven Eintrag im Sidepanel auch auf Unterseiten. Scatter unter `insights/scatter` (`MetricsRunTab.getScatter()` → `ScatterModel`), Daten spaltenweise wie im Coverage-Plugin, Achsen frei wählbar mit denselben Gruppen wie im Spaltendialog (`MetricGroups`, aus `MetricsTableModel` herausgezogen), Aggregation Gesamt/Maximum/Minimum, Punktgröße über eine absolute Metrik (Standard NCSS bzw. LOC). Standardachsen: Line Coverage gegen Cyclomatic Complexity, sonst Warnings bzw. Code Churn. Noch kein Klick auf einen Punkt (es gibt noch keine Detailansicht einer Datei).
- TreeMap (Branch `treemap`, basiert auf `scatter-plot`): URL `insights/treemap` (`MetricsRunTab.getTreemap()` → `TreeMapModel`). Die Hierarchie entsteht aus den Ordnern der Dateipfade (verschachtelte `PackageNode`s, damit `Node.getValue` die Werte jeder Ebene berechnet; `splitPackages` scheidet aus, weil es auch an Punkten trennt, z. B. `.github`). Ordner mit nur einem Unterordner werden zusammengefasst (`src/main/java`). Farbe über eine frei wählbare Metrik (Gruppen wie im Spaltendialog) mit Aggregation, Größe über eine absolute Metrik (Standard NCSS bzw. LOC, Dateien ohne Wert bekommen die Mindestgröße 1) oder konstant. Die Farben berechnet der Browser (Interpolation Rot–Gelb–Grün aus den Jenkins-Farben `--red`, `--yellow`, `--green`), da `ThresholdColorProvider` im optionalen Coverage-Plugin liegt. Schwellwerte pro Metrik und Aggregation im `localStorage`; Standard für Prozentwerte 90/70 wie im Coverage-Plugin, sonst Minimum/Maximum der Dateiwerte gemäß `Metric.getTendency()`.

- Overview (Branch `overview`, basiert auf `treemap`): Startseite des Tabs (`insights/`, `MetricsRunTab.getOverview()` → `OverviewModel`), die Tabelle der Dateien liegt jetzt unter `insights/files`. Reihenfolge im Sidepanel wie im Coverage-Plugin: Übersicht, Treemap, Streudiagramm, Dateien. Karten: Dateien (Zähler wie im Dateifilter, Anzahl der Provider mit Daten), Coverage (Ringe der Coverage-Metriken ohne Container mit „covered / total“ und „missed“, Schwellwerte Grün/Rot in der App-Bar, Standard 90/70, im `localStorage`), Software-Metriken (Gesamtwert und schlechtester Wert über `MAXIMUM` bzw. `MINIMUM` gemäß `Metric.getTendency()`), je Provider die `FILE_METRIC`s (Gesamtwert, Anzahl betroffener Dateien, schlechteste Datei). Keine Klassen aus dem Coverage-Plugin: die Ringe zeichnet CSS (`conic-gradient`), die Farbinterpolation teilen sich Overview und TreeMap (`insights-colors.js`). Keine Deltas, kein Referenz-Build und keine Quality Gates (erst mit Phase 2).
- Pfadabgleich (Branch `path-matching`, basiert auf `overview`): Coverage-Pfade sind nur dann workspace-relativ, wenn das Coverage-Plugin die Quelldateien gefunden hat, sonst relativ zum Source-Root (`edu/hm/Foo.java`); Forensics-Pfade sind relativ zum Repository-Root. Die Source-Roots stehen nicht in der `CoverageBuildAction`. Daher gleicht `PathMatcher` die Pfade aller Provider über ihre Endungen ab: ein Pfad wird durch den längeren Pfad eines anderen Providers ersetzt, der auf `/` + Pfad endet. Regeln: nur Pfade mit Ordner (kein `pom.xml` → `module/pom.xml`); Pfade desselben Providers sind keine Kandidaten; Kandidaten, die Endung eines anderen Kandidaten sind, beschreiben dieselbe Datei (der längste gewinnt); bleiben mehrere Kandidaten (gleiche Datei in mehreren Modulen), bleibt der Pfad und ein Fehler wird protokolliert; Treffer werden transitiv verfolgt (Coverage `edu/hm/X.java` → Forensics `src/main/java/edu/hm/X.java` → `module/src/main/java/edu/hm/X.java`). Suche über einen Index aller Endungen. Der Coverage-Provider gleicht mit demselben `PathMatcher` auch die Pfade seiner Ergebnisse untereinander ab (z. B. JaCoCo ohne gefundene Quellen, METRICS mit workspace-relativen Pfaden aus der `pmd.xml`). Erhalten alle abgeglichenen Pfade eines Providers dasselbe Präfix (mindestens 3, z. B. `module/`, wenn das Repository in einem Unterordner liegt), wird dieses Präfix auch vor die übrigen Pfade des Providers gesetzt (`PathPrefix`), damit der Baum nur eine Wurzel hat. Das Log zeigt dann nur eine Zusammenfassung (Präfix und Anzahl), sonst die ersten 20 Zuordnungen. Die Meldungen der Provider stehen eingerückt unter ihrer Zusammenfassung im Log. Meldet ein Provider denselben Pfad mehrfach (z. B. Coverage mehrerer Module ohne gefundene Quellen), wird das als Fehler protokolliert und zusammengeführt. Test mit echtem JaCoCo-Report (`jacoco-codingstyle.xml` aus dem coverage-model).
- Log (Branch `log`, basiert auf `path-matching`, PR #48): Baum und `FilteredLog` der Aggregation werden zusammen gecacht (`AggregationCache`). Seite `insights/log` (`MetricsRunTab.getLog()` → `LogModel`) als letzter Eintrag im Sidepanel, wie im Coverage-Plugin: Fehler und Informationen. Pro Provider eine Zusammenfassung (Anzahl Dateien, umgeschriebene Pfade sortiert, höchstens 20), am Ende die Gesamtzahl der Dateien. Fehler begrenzt `FilteredLog` auf 20 Zeilen. Gibt es Fehler, zeigt die Overview einen Hinweis mit Link zum Log. Die Meldungen gehen nicht ins Jenkins-Log.

Bekannte Einschränkungen:

- Liefert nur Coverage eine Datei, bleibt ihr Pfad relativ zum Source-Root, außer das Präfix der übrigen Dateien ist eindeutig erkannt. Bei mehreren Modulen ohne gefundene Quellen werden Dateien mit gleichem Package und Namen zusammengeführt (nur im Log sichtbar).
- Der Baum wird beim ersten Aufruf des Tabs berechnet (alle Ergebnisse werden geladen).
- `AUTHORS` und `COMMITS` sind im coverage-model mit `Computation.SUM` definiert. Auf Projekt- und Ordnerebene ist die Summe falsch, denn ein Autor bzw. Commit zählt in jeder geänderten Datei. Projekt- und Ordnerwerte (Branches `project-statistics`, `folder-statistics`): Nach dem Zusammenführen ruft der `MetricsAggregator` für jeden Provider `MetricsProvider.createFolderValues(run, paths, log)` auf; `paths` bildet die (normalisierten) Pfade des Provider-Baums auf die Pfade im aggregierten Baum ab, so dass die Ordner die des aggregierten Baums sind. Der Forensics-Provider zählt damit für das Projekt (`FolderValues.ROOT`) und jeden Ordner die verschiedenen Autoren und Commits (`FileStatistics.getCommits()`). Die Werte des Projekts landen in der Wurzel des aggregierten Baums (dort liefert `getValue` den gespeicherten Wert statt der Summe), alle Ordnerwerte im `Aggregation`-Ergebnis (`FolderValues`, zusammen mit Baum und Log im `AggregationCache`). Die Overview zeigt die Projektwerte groß in der Karte „Repository“ rechts neben der Karte „Dateien“ (gemeinsame Zeile, eine einzelne Karte nimmt die ganze Breite ein, ohne Projektwerte keine Karte); in der Karte des Providers stehen für `OverviewModel.NOT_SUMMABLE` nur Anzahl der Dateien und schlechteste Datei, der Gesamtwert ist „–“ mit Hinweis auf die Repository-Karte. Die TreeMap verwendet bei Aggregation „Gesamt“ die Ordnerwerte (Pfad des zusammengefassten Ordners, z. B. `src/main/java`), bei Maximum/Minimum weiterhin die Dateien. Tabelle und Streudiagramm zeigen nur Dateien und sind nicht betroffen.

Erfahrungen:

- Optionale Dependencies: Ist die installierte Version älter als die im Manifest geforderte (z. B. SNAPSHOT `4.999999` gegen Release `4.3658`), hängt Jenkins die Dependency nicht an, und die optionale Extension wird ohne sichtbare Meldung übersprungen. Daher immer gegen Releases bauen.
- Das Coverage-Plugin verlangt neuere Versionen von `prism-api` und `data-tables-api` als der BOM, daher `dependencyManagement` in der POM (sonst schlägt der InjectedTest fehl).
- Der Maven-Wrapper fehlt noch (PR #40). Bis dahin mit `mvn` und `JAVA_HOME` auf JDK 21 oder 25 bauen (Homebrew-Maven nutzt sonst Java 27, der Enforcer lehnt das ab).

## TODO (nach dem ersten Release)

1. **Renderer/Badges wie im Coverage-Plugin**: Coverage-Metriken (Prozentwerte) als gefärbte Badges darstellen, damit die Tabelle wie der Coverage-Tab aussieht. Absolute Metriken (LOC, Komplexität, Warnungen, Commits) zunächst nicht färben; später ggf. relativ (Quantile über alle Dateien) oder über Schwellwerte, Richtung über `Metric.getTendency()`. Coverage ist nur optionale Dependency: die generischen Bausteine (Farbgebung, `ElementFormatter`) besser in eine gemeinsame Bibliothek bzw. langfristig ins Metrics-Plugin ziehen, statt das Coverage-Plugin zur Pflicht zu machen.
2. **Package-Spalte**: Das echte Package geht bei der Aggregation verloren (Pakete werden aus den Ordnern gebildet). Package von den Providern übernehmen (Coverage: `PackageNode` der Datei, Warnings: `Issue.getPackageName()`, Coverage bevorzugt), sonst Fallback auf den Ordner. In der Tabelle eigene Spalte „Package“ in der Gruppe „Datei“, standardmäßig sichtbar, wenn es Packages gibt; dann den Ordner standardmäßig ausblenden.
3. **Deltas**: Für den ersten Stand nur Gesamtwerte. Deltas zum Referenz-Build später („Was hat sich in diesem Build/PR verschlechtert?“): Baum des Referenz-Builds transient mitberechnen (Referenz-Build über Forensics bzw. Coverage) oder robuster mit dem persistierenden Step aus Phase 2. UI wie im Coverage-Plugin: Spaltenmodus Werte/Deltas/kombiniert und Dateifilter „Geänderte Dateien“.

## Weitere Features (Evaluation vom 10. Dezember 2026)

### Histogramme

Pabst zeigt Histogramme der Methodenabdeckung, der LOC und der Warnungen pro Klasse (Kap. 4.3, 5). Laut seiner Auswertung waren die Klassen oft zu klein (LOC: Breite 5 bei 1 bis 5.466 Zeilen ergibt 1.093 Klassen). Das ist mit `HistogramBuckets` aus dem Coverage-Plugin (`HotspotsModel`) gelöst: höchstens 10 Klassen mit „schönen“ Breiten (1/2/5), bei schiefen Verteilungen automatisch logarithmisch.

- Mehrwert im Metrics-Plugin: Verteilung über die Dateien für jede Metrik aller Provider (Warnungen, Churn, Autoren, Komplexität, Coverage), nicht nur für die Metriken des Coverage-Plugins.
- Nur sinnvoll mit Interaktion: Klick auf einen Balken filtert die Tabelle der Dateien bzw. markiert die Dateien in der TreeMap.
- `HistogramBuckets` nicht kopieren, sondern in eine gemeinsame Bibliothek verschieben, am besten `echarts-build-trends` (reines Chart-Modell ohne Jenkins). Coverage- und Metrics-Plugin nutzen sie dann gemeinsam.
- Auch als Kachel im Trend-Dashboard denkbar (siehe unten).

### Trend-Dashboard mit Kacheln

Die Trend-Charts der Provider werden auf einem eigenen Tab als Kacheln in einem festen Raster gezeigt (ähnlich wie auf dem iPad). Der Nutzer wählt die Charts aus und legt die Größe fest (1x1, 2x1, 2x2).

Bestandsaufnahme: Alle Plugins liefern `LinesChartModel` aus `echarts-build-trends`, also dasselbe Format.

| Plugin | Charts | Zugänglich |
|---|---|---|
| Warnings | `SeverityTrendChart`, `ToolsTrendChart`, `NewVersusFixedTrendChart`, `HealthTrendChart` | öffentliches Interface `TrendChart` |
| Coverage | `CoverageTrendChart`, `MetricsTrendChart` | öffentlich |
| Forensics | `CodeMetricTrendChart`, `FilesCountTrendChart`, `RelativeCountTrendChart`, `AddedVersusDeletedLinesTrendChart` | package-private |
| JUnit | Ergebnis- und Dauer-Trends (ECharts) | Fremd-Plugin |

Extension Point: ein zweiter Extension Point, `MetricsProvider` wird nicht erweitert. Der `MetricsProvider` liefert den Dateibaum eines Builds, Trends gehören zum Job. Plugins sollen auch nur Charts liefern können (z. B. JUnit).

```java
public abstract class TrendChartProvider implements ExtensionPoint {
    public abstract String getId();                                  // "warnings"
    public abstract List<TrendChartDefinition> getCharts(Job<?, ?> job);
}

public interface TrendChartDefinition {
    String getId();                                                   // stabil, z. B. "warnings.severity"
    String getDisplayName();
    TileSize getDefaultSize();                                       // ONE_BY_ONE, TWO_BY_ONE, TWO_BY_TWO
    LinesChartModel create(Run<?, ?> latest, ChartModelConfiguration configuration);
}
```

UI:

- Eigener Run-Tab „Trends“ (Historie ab dem angezeigten Build), passend zur neuen Build-Seite.
- CSS Grid mit fester Spaltenzahl (z. B. 4, auf schmalen Bildschirmen weniger) und fester Zeilenhöhe; Größen über `grid-column: span 2` / `grid-row: span 2`, `grid-auto-flow: dense` füllt Lücken.
- Bearbeitungsmodus „Anpassen“: Charts hinzufügen/entfernen, Größe wählen, Reihenfolge per Drag & Drop.
- Kompakte Darstellung für 1x1 (keine Legende, keine Achsenbeschriftung, nur Linien und Tooltip) als eigene ECharts-Option im Metrics-Plugin, `echarts-api` bleibt unverändert.
- Auswahl, Größe und Reihenfolge zunächst im `localStorage` (wie die Trend-Konfiguration von `echarts-api`), später ggf. als `UserProperty` (geräteübergreifend).
- Performance: Jede Kachel lädt ihr Modell asynchron per `@JavaScriptMethod`, möglichst erst wenn sie sichtbar ist; Anzahl der Builds begrenzt wie in den Plugins (Warnings lädt pro Build die `AnalysisResult`s).
- Später mit dem persistierenden Step (Phase 2): generischer Trend für jede `Metric` als weiterer `TrendChartProvider` des Metrics-Plugins.

Stand der Umsetzung (Branch `trend-dashboard`):

- `model`: `TrendChartProvider` (`createCharts(Run)`), `TrendChartDefinition` (unveränderlich, `withSize`, `withUrl`, `hiddenByDefault`; das Modell entsteht erst in `createModel` und wird dort nach JSON serialisiert, weil Warnings `edu.hm.hafner.echarts.LinesChartModel` und Coverage `edu.hm.hafner.echarts.line.LinesChartModel` liefern) und `TileSize` (SMALL 1x1, WIDE 2x1, LARGE 2x2).
- `providers`: `WarningsTrendChartProvider` (ab zwei Tools „Alle Werkzeuge“ über `SeverityTrendChart.aggregate`, SMALL; pro Tool Schweregrade, SMALL, und „Neu vs. Behoben“; sichtbar ist nur ein Chart: alle Tools bzw. bei einem Tool dessen Schweregrade, damit alle Standard-Charts initial auf den Bildschirm passen) und `CoverageTrendChartProvider` (pro `CoverageBuildAction` ein Chart aller Prozentwerte, WIDE, falls Coverage vorhanden; pro absoluter Metrik ein SMALL-Chart, sichtbar nur LOC, Cyclomatic Complexity und Tests, ignorierte Metriken wie im Coverage-Plugin; liefern mehrere Ergebnisse dieselbe Metrik, z. B. LOC aus JaCoCo und dem METRICS-Parser, gibt es nur ein Chart und das Ergebnis ohne Coverage gewinnt). Nicht verfügbar: Health-Trend (`getHealthDescriptor` ist package-private) und Tools-Trend über alle Tools (`CompositeBuildResultsIterable` ist package-private).
- `view`: `TrendsRunTab` (URL `trends`, ausgeblendet ohne Charts, eigene `TrendsRunTabFactory` mit Ordinal -50). IDs der Kacheln: `<Provider-ID>.<Chart-ID>`. `getDashboardModel()` liefert Kacheln und Größen als JSON, `getTrendModel(id, configuration)` das Modell eines Charts (unbekannte ID: leeres Chart). Historie jeweils ab dem angezeigten Build; Anzahl der Builds in der App-Bar einstellbar (Standard 50, mindestens 2, im `localStorage` unter `jenkins-metrics-aggregation-trends-builds`, gilt für alle Kacheln).
- UI (`trends.js`, `trends.css`): CSS Grid mit festen Proportionen wie beim iPad: Spaltenzahl über `auto-fill` (mindestens 260px pro Spalte, also mehr Spalten auf breiten Bildschirmen statt breiterer Kacheln), die Zeilenhöhe berechnet `trends.js` aus der Spaltenbreite (4:3, begrenzt auf 180 bis 320px), `grid-auto-flow: dense`. Bei nur einer Spalte belegen alle Kacheln eine Spalte. Verworfen: feste Zeilenhöhe (Kacheln werden auf breiten Monitoren flach) und immer n sichtbare Zeilen (bei mehr Kacheln scrollt man trotzdem, Charts werden je nach Fensterhöhe winzig oder gestreckt; höchstens später als Modus „An Bildschirm anpassen“). Kacheln im Markup von `l:card` (`jenkins-card`, Titel mit Chevron `symbol-chevron-forward` als Link auf die Details, das Icon kommt aus einem `<template>`), der Provider steht nur im Bearbeitungsmodus neben dem Titel. 1x1 kompakt ohne Legende, mit kleinerer Schrift der Achsen (überlappende Beschriftungen der X-Achse werden ausgeblendet). Modelle werden per `IntersectionObserver` erst geladen, wenn die Kachel sichtbar wird; Klick in den Plot (`containPixel('grid')`) öffnet den Build (mit Unterseite des Charts), Klicks auf die Legende blenden Serien aus, der Titel verlinkt die Details. Bearbeitungsmodus „Anpassen“: Größe (1×1, 2×1, 2×2), Entfernen, Drag & Drop, „Zurücksetzen“ und „Chart hinzufügen“. Hinzufügen über eine Galerie im Jenkins-Dialog (`dialog.modal`, Inhalt aus `<template id="trends-gallery-template">`) statt einer Liste unter dem Grid: ein ausgeblendetes Chart nach dem anderen als echte Vorschau in der gewählten Größe (Proportionen wie im Grid), blättern wie in einem Album mit ‹ ›, Pfeiltasten, Punkten oder Wischen, Filter nach Provider mit Anzahl, Größenwahl (Standard ist die Größe des Charts) und „Zum Dashboard hinzufügen“. Der Dialog bleibt offen und zeigt danach das nächste Chart, so lassen sich mehrere Charts nacheinander hinzufügen. Auswahl der Legende pro Kachel im `localStorage` (`jenkins-metrics-aggregation-trends-legend-<ID>`, wie im Coverage-Trend; gilt auch für 1x1 ohne Legende). Layout im `localStorage` (`jenkins-metrics-aggregation-trends-layout`) als Liste `{id, size, visible}` für alle Jobs gemeinsam; neue Charts werden mit ihren Standardwerten angehängt.

### Provider in die jeweiligen Plugins umsiedeln

Statt die Forensics-Charts öffentlich zu machen, wandern die Provider (`MetricsProvider` und `TrendChartProvider`) in die Plugins, deren Daten sie liefern. Das ist die Zielarchitektur, sie passt zum Ziel aus dem Abschnitt UI („das Coverage-Plugin wird selbst ein Provider“).

Vorteile:

- Zugriff auf Interna (package-private Charts, Modelle), keine zusätzliche öffentliche API nur für das Metrics-Plugin.
- Änderungen am Modell eines Plugins brechen den Provider beim Kompilieren im selben Repository und nicht erst im Metrics-Plugin.
- Das Metrics-Plugin verliert die optionalen Dependencies auf Coverage, Warnings und Forensics und damit das Problem der stillschweigend übersprungenen Extensions bei zu alten Versionen (siehe Erfahrungen). Es ist dann nur noch Aggregator und UI.

Nachteile und Bedingungen:

- Die Abhängigkeit dreht sich um: Die Plugins hängen optional am Metrics-Plugin (`@OptionalExtension(requirePlugins = "metrics-aggregation")`). Zyklen vermeiden: Der Umzug eines Providers muss die Dependency des Metrics-Plugins auf dieses Plugin vollständig entfernen (z. B. Coverage ↔ Metrics).
- Die Extension Points sind noch jung. Jede Änderung zieht Releases in mehreren Repositories nach sich. Deshalb erst umziehen, wenn `MetricsProvider` und `TrendChartProvider` stabil sind.
- Übergang: Ein Überlappen beider Provider ist nicht möglich, Jenkins lädt bei einem Abhängigkeitszyklus (auch über optionale Dependencies) keines der beiden Plugins. Deshalb zuerst das Metrics-Plugin ohne den Provider releasen, danach das Plugin mit dem Provider, das von diesem Release abhängt. Bis dahin fehlen die Metriken des Plugins.
- JUnit ist ein Fremd-Plugin: der JUnit-Provider bleibt im Metrics-Plugin.

Vorgehen: Forensics als Pilot (`forensics-api` enthält `FileStatistics` und die Charts, ein Umzug ersetzt das Öffentlichmachen der Charts). Coverage und Warnings folgen, wenn sich die API im Pilot bewährt hat.

Status: Pilot erledigt (11. Dezember 2026). PR #57 hat den Forensics-Provider aus dem Metrics-Plugin entfernt (Release 2.239), jenkinsci/forensics-api-plugin#770 enthält `ForensicsMetricsProvider` und den neuen `ForensicsTrendChartProvider` (Autoren/Commits/Dateien, Dateien, LOC und Churn, hinzugefügte und gelöschte Zeilen pro Repository), released als forensics-api 4.2001. Coverage und Warnings folgen, wenn sich der Pilot im Betrieb bewährt hat.

### JUnit-Provider

Die meisten Pipelines nutzen den `junit`-Step und nicht den JUnit-Parser des Coverage-Plugins; Tests fehlen daher bisher fast immer.

Umgesetzt in PR #59, der JUnit-Provider bleibt im Metrics-Plugin (Fremd-Plugin):

- `JUnitTrendChartProvider`: der Trend der Testergebnisse des JUnit-Plugins (`TestResultTrendChart`, bestanden/übersprungen/fehlgeschlagen) als 1x1-Kachel, standardmäßig sichtbar, verlinkt auf den Testbericht, erster Provider (Ordinal 0 wie bei den Pills der Build-Historie). Dazu der Trend der Testdauer (`TestResultDurationChart`) als ausgeblendete Kachel (PR #62).
- `JUnitMetricsProvider`: `TESTS` und `TEST_SUCCESS_RATE` je Testklasse. `TestResultAction` kennt nur Klassennamen: `edu.hm.FooTest` → `edu/hm/FooTest.java`, danach `PathMatcher`; verschachtelte Klassen gehören zur Datei der äußeren Klasse. Die Erfolgsquote ist wie im coverage-model bestanden / ausgeführt, übersprungene Tests zählen nicht. Liefert das Coverage-Plugin die Tests schon (JUnit-Berichte auch mit `recordCoverage` aufgezeichnet), werden die Ergebnisse des JUnit-Plugins übersprungen, sonst zählen die Tests doppelt.

Offen:

- Die Zuordnung `FooTest` → `Foo` wäre eine Heuristik und kommt vorerst nicht, die Werte hängen an den Testklassen.
- Testdauer, fehlgeschlagene und übersprungene Tests fehlen im `Metric`-Enum (Release des coverage-model nötig).

## UI

Vorlage ist das neue UI des Coverage-Plugins (`RunTab`, `OverviewModel`, `TreeMapModel`, `ScatterModel`, `FilesModel`, `HistogramBuckets`). Die Models dort hängen an `CoverageViewModel` (`parent`) und haben package-private Konstruktoren.

- Kurzfristig: öffentliche Bausteine direkt nutzen (`TreeMapNodeConverter`, `ElementFormatter`, `ColorProviderFactory`); `ScatterModel`, `TreeMapModel` und Tabellen als schlanke Varianten gegen ein eigenes `MetricsViewModel` nachbauen.
- Langfristig: Die Software-Metriken (`METRICS`-Parser, LOC, Komplexität) wandern aus dem Coverage-Plugin ins Metrics-Plugin; das Coverage-Plugin konzentriert sich auf Coverage, Mutation und Tests und wird selbst ein Provider. Generische Chart- und Tabellen-Bausteine liegen dann im Metrics-Plugin. Kompatibilität für bestehende Pipelines mit `recordCoverage(tools: [[parser: 'METRICS']])` beachten.

## Was vom alten Plugin bleibt

Übernommen werden Ideen:

- Extension Point für Provider, Seite „verfügbare Metriken"
- Gruppierungslogik aus `WarningsMetricsProviderFactory`
- Projekt-Übersichtszeilen pro Provider (neu als Overview-Karten)
- Metrik-Kombinationen aus Kapitel 3.3 der Masterarbeit, vor allem CRAP (Methoden-Coverage und Komplexität liegen im coverage-model schon auf Methodenebene vor; `HotspotsModel` kombiniert beides bereits)

Ersetzt werden: Paket `model`, `MetricsTreeNode`, `MetricsTableModel`, `JacksonFacade`, eigene JS-Charts (histogram, scatterplot, tree-chart), `ClassDetailsView` (→ `FileDetailsModel`/Source-View), `ProjectMetricsColumn` (→ Vorlage `CoverageMetricColumn`), PMD-Teil.

## Reihenfolge

1. coverage-model: `FILE_METRIC` und Merge-Fix. Erledigt (0.86.0).
2. coverage-model-api-plugin nach dem Muster von `analysis-model-api-plugin`. Erledigt (`0.86.0-13.v16ea_05ef2429`, Coverage-Plugin `4.3658.v99c44c55d30c`).
3. Neues Metrics-Plugin: Extension Point, Aggregator mit Pfad-Normalisierung, Provider für Warnings, Forensics und Coverage. Umgesetzt (PR #41); Pfadabgleich über Endungen (Branch `path-matching`).
4. UI: Overview, Tabelle, Scatter, TreeMap im Coverage-Stil, transient berechnet. Tabelle der Dateien mit Dateifilter und Spaltendialog umgesetzt (PR #41, erstes Release 2.x), Sidepanel und Scatter-Plot (PR #42), TreeMap (PR #44), Overview (Branch `overview`). Später: Upgrade von `data-tables-api` auf DataTables 3 (eigenes Projekt, alle Extensions auf neue Major-Versionen).
5. Trend-Dashboard: Extension Point `TrendChartProvider` und Kachel-Raster mit den Charts von Warnings und Coverage, Bearbeitungsmodus (Auswahl, Größe, Reihenfolge im `localStorage`). Erledigt (PR #53, Feinschliff in #56 und #58).
6. Forensics-Provider als Pilot nach `forensics-api` umsiedeln (Dateimetriken und Trend-Charts), JUnit-Trend-Charts im Metrics-Plugin. Erledigt (PR #57 und jenkinsci/forensics-api-plugin#770, JUnit als Trend-Chart und Dateimetrik in PR #59).
7. `HistogramBuckets` nach `echarts-build-trends` verschieben, Histogramm im Insights-Tab mit Filter auf die Tabelle, optional als Kachel.
8. Danach: persistierender Step, generische Metrik-Trends und Quality Gates, abgeleitete Metriken (CRAP), Umzug der Provider von Coverage und Warnings, Migration der Software-Metriken aus dem Coverage-Plugin.
