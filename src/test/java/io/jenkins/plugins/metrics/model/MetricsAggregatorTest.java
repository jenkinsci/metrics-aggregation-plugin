package io.jenkins.plugins.metrics.model;

import static edu.hm.hafner.coverage.assertions.Assertions.*;
import static org.mockito.Mockito.*;

import edu.hm.hafner.coverage.Coverage.CoverageBuilder;
import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.coverage.Value;
import edu.hm.hafner.coverage.parser.JacocoParser;
import edu.hm.hafner.util.FilteredLog;
import edu.hm.hafner.util.TreeString;
import hudson.model.Job;
import hudson.model.Run;
import io.jenkins.plugins.util.JenkinsFacade;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Tests the class {@link MetricsAggregator}.
 *
 * @author Ullrich Hafner
 */
class MetricsAggregatorTest {
    private static final String PROJECT = "project";
    private static final String PATH = "src/main/java/edu/hm/hafner/A.java";
    private static final String FILE_NAME = "A.java";
    private static final String ERRORS_TITLE = "Errors";
    private static final String SUBFOLDER = "repository/";
    private static final String PATH_PREFIX = "src/main/java/edu/hm/";
    private static final String JACOCO_REPORT = "jacoco-codingstyle.xml";
    private static final String WORKSPACE_FOLDER = "src/main/java/edu/hm/hafner/util/";
    private static final List<String> JACOCO_FILES = List.of(
            "TreeStringBuilder.java",
            "NoSuchElementException.java",
            "Ensure.java",
            "TreeString.java",
            "VisibleForTesting.java",
            "Generated.java",
            "PrefixLogger.java",
            "FilteredLog.java",
            "StringContainsUtils.java",
            "PathUtil.java");

    @Test
    void shouldCreateEmptyTreeWithoutTrees() {
        var log = createLog();

        var aggregated = new MetricsAggregator().aggregate(PROJECT, List.of(), log);

        assertThat(aggregated).hasName(PROJECT).hasNoChildren();
        assertThat(log.getErrorMessages()).isEmpty();
    }

    @Test
    void shouldMatchFilesOfDifferentProviders() {
        var log = createLog();

        var coverage = createCoverageTree(PATH);
        var warnings = createTree("src\\main\\java\\edu\\hm\\hafner\\A.java", new Value(Metric.WARNINGS, 3));
        var forensics = createTree("./" + PATH, new Value(Metric.AUTHORS, 2), new Value(Metric.COMMITS, 5));

        var aggregated = new MetricsAggregator().aggregate(PROJECT, List.of(coverage, warnings, forensics), log);

        assertThat(aggregated.getAllFileNodes()).hasSize(1);
        var file = aggregated.getAllFileNodes().getFirst();
        assertThat(file).hasName(FILE_NAME).hasRelativePath(PATH);
        assertThat(file.getParent()).hasName("src.main.java.edu.hm.hafner");
        assertThat(file.getValue(Metric.WARNINGS)).contains(new Value(Metric.WARNINGS, 3));
        assertThat(file.getValue(Metric.AUTHORS)).contains(new Value(Metric.AUTHORS, 2));
        assertThat(file.getValue(Metric.COMMITS)).contains(new Value(Metric.COMMITS, 5));
        assertThat(file.getValue(Metric.LINE)).contains(createLineCoverage());
        assertThat(aggregated.getValue(Metric.LINE)).contains(createLineCoverage());
        assertThat(log.getErrorMessages()).isEmpty();
    }

    @Test
    void shouldPassMappedPathsToProvidersAndUseTheirFolderValues() {
        var warnings = createProvider("Warnings", createTree("module/src/A.java", new Value(Metric.WARNINGS, 1)));
        var forensics = createProvider("Forensics", createTree("src/A.java", new Value(Metric.AUTHORS, 2)));
        var folderValues = new FolderValues(Map.of(
                FolderValues.ROOT,
                List.of(new Value(Metric.AUTHORS, 3)),
                "module",
                List.of(new Value(Metric.AUTHORS, 2))));
        when(forensics.createFolderValues(any(), any(), any())).thenReturn(folderValues);
        var jenkins = mock(JenkinsFacade.class);
        when(jenkins.getExtensionsFor(MetricsProvider.class)).thenReturn(List.of(warnings, forensics));

        var aggregation = new MetricsAggregator(jenkins).aggregate(createRun(), createLog());

        verify(warnings).createFolderValues(any(), eq(Map.of("module/src/A.java", "module/src/A.java")), any());
        verify(forensics).createFolderValues(any(), eq(Map.of("src/A.java", "module/src/A.java")), any());
        assertThat(aggregation.folderValues().getValue("module", Metric.AUTHORS))
                .contains(new Value(Metric.AUTHORS, 2));
        assertThat(aggregation.tree().getValues()).containsExactly(new Value(Metric.AUTHORS, 3));
    }

    @Test
    void shouldKeepFilesThatAreReportedBySingleProviders() {
        var log = createLog();

        var coverage = createCoverageTree(PATH);
        var warnings = createTree("src/main/java/B.java", new Value(Metric.WARNINGS, 3));

        var aggregated = new MetricsAggregator().aggregate(PROJECT, List.of(coverage, warnings), log);

        assertThat(aggregated.getAllFileNodes())
                .extracting(FileNode::getRelativePath)
                .containsExactlyInAnyOrder(PATH, "src/main/java/B.java");
        assertThat(aggregated.getChildren())
                .extracting(Node::getName)
                .containsExactlyInAnyOrder("src.main.java.edu.hm.hafner", "src.main.java");
        assertThat(log.getErrorMessages()).isEmpty();
    }

    @Test
    void shouldUseEmptyPackageForFilesWithoutFolder() {
        var log = createLog();

        var aggregated = new MetricsAggregator()
                .aggregate(PROJECT, List.of(createTree(FILE_NAME, new Value(Metric.WARNINGS, 1))), log);

        assertThat(aggregated.getChildren())
                .singleElement()
                .satisfies(folder -> assertThat(folder).hasName("-"));
        assertThat(aggregated.getAllFileNodes())
                .singleElement()
                .satisfies(file -> assertThat(file).hasRelativePath(FILE_NAME));
    }

    @Test
    void shouldLogDuplicateMetricsAndUseWorseValue() {
        var log = createLog();

        var first = createTree(PATH, new Value(Metric.WARNINGS, 3));
        var second = createTree(PATH, new Value(Metric.WARNINGS, 7), new Value(Metric.AUTHORS, 2));

        var aggregated = new MetricsAggregator().aggregate(PROJECT, List.of(first, second), log);

        var file = aggregated.getAllFileNodes().getFirst();
        assertThat(file.getValue(Metric.WARNINGS)).contains(new Value(Metric.WARNINGS, 7));
        assertThat(file.getValue(Metric.AUTHORS)).contains(new Value(Metric.AUTHORS, 2));
        assertThat(log.getErrorMessages())
                .containsExactly(
                        ERRORS_TITLE,
                        "Metrics [WARNINGS] of file '" + PATH
                                + "' are reported by several providers, using the worse values");
    }

    @Test
    void shouldSkipFilesWithDifferentNames() {
        var log = createLog();

        var first = createTree(PATH, new Value(Metric.WARNINGS, 3));
        var second = new ModuleNode("other");
        second.addChild(new FileNode("other.java", PATH));

        var aggregated = new MetricsAggregator().aggregate(PROJECT, List.of(first, second), log);

        assertThat(aggregated.getAllFileNodes())
                .singleElement()
                .satisfies(file -> assertThat(file).hasName(FILE_NAME));
        assertThat(log.getErrorMessages())
                .containsExactly(
                        ERRORS_TITLE,
                        "Skipping file '" + PATH + "': the file names 'A.java' and 'other.java' do not match");
    }

    @Test
    void shouldNotModifyTreesOfProviders() {
        var log = createLog();

        var warnings = createTree("./" + PATH, new Value(Metric.WARNINGS, 3));
        var forensics = createTree(PATH, new Value(Metric.AUTHORS, 2));

        new MetricsAggregator().aggregate(PROJECT, List.of(warnings, forensics), log);

        assertThat(warnings.getAllFileNodes()).singleElement().satisfies(file -> {
            assertThat(file).hasRelativePath("./" + PATH);
            assertThat(file.getValue(Metric.AUTHORS)).isEmpty();
        });
    }

    @Test
    void shouldAggregateTreesOfAllProviders() {
        var log = createLog();

        var warnings = createProvider("Warnings", createTree(PATH, new Value(Metric.WARNINGS, 3)));
        var forensics = createProvider("Forensics", createTree(PATH, new Value(Metric.AUTHORS, 2)));
        var jenkins = mock(JenkinsFacade.class);
        when(jenkins.getExtensionsFor(MetricsProvider.class)).thenReturn(List.of(warnings, forensics));

        var aggregator = new MetricsAggregator(jenkins);
        var aggregated = aggregator.aggregate(createRun(), log).tree();

        assertThat(aggregator.getProviders()).containsExactly(warnings, forensics);
        assertThat(aggregated).hasName(PROJECT);
        assertThat(aggregated.getAllFileNodes())
                .singleElement()
                .satisfies(file -> assertThat(file).hasOnlyValueMetrics(Metric.WARNINGS, Metric.AUTHORS));
        assertThat(log.getInfoMessages()).contains("-> Warnings: 1 files", "-> Forensics: 1 files");
    }

    @Test
    void shouldProvidePackagesOfProviders() {
        var coverage = new ModuleNode("coverage");
        coverage.findOrCreatePackageNode("edu.hm.hafner").addChild(createFile(PATH, new Value(Metric.LOC, 1)));
        var unknown = new ModuleNode("unknown");
        unknown.findOrCreatePackageNode("-").addChild(createFile("B.java", new Value(Metric.LOC, 2)));
        var other = new ModuleNode("other");
        other.findOrCreatePackageNode("other.package").addChild(createFile(PATH, new Value(Metric.COMMITS, 3)));
        var warnings = createTree("C.java", new Value(Metric.WARNINGS, 3));

        var jenkins = mock(JenkinsFacade.class);
        var providers = List.of(
                createProvider("Coverage", coverage),
                createProvider("Unknown", unknown),
                createProvider("Other", other),
                createProvider("Warnings", warnings));
        when(jenkins.getExtensionsFor(MetricsProvider.class)).thenReturn(providers);

        var aggregation = new MetricsAggregator(jenkins).aggregate(createRun(), createLog());

        assertThat(aggregation.tree().getAllFileNodes()).hasSize(3);
        assertThat(aggregation.packages())
                .as("the package of the first provider is used, unknown packages and files without package are skipped")
                .containsExactly(Map.entry(PATH, "edu.hm.hafner"));
    }

    @Test
    void shouldMapPathsOfJacocoReportToWorkspacePaths() {
        var log = createLog();

        var coverage = readJacocoReport("coverage");
        var forensics = new ModuleNode("forensics");
        for (String fileName : JACOCO_FILES) {
            forensics.addChild(createFile(WORKSPACE_FOLDER + fileName, new Value(Metric.COMMITS, 2)));
        }
        var warnings = createTree(WORKSPACE_FOLDER + "PathUtil.java", new Value(Metric.WARNINGS, 3));

        var aggregated = new MetricsAggregator().aggregate(PROJECT, List.of(coverage, warnings, forensics), log);

        assertThat(coverage.getAllFileNodes())
                .extracting(FileNode::getRelativePath)
                .as("JaCoCo paths are relative to the source folder")
                .contains("edu/hm/hafner/util/PathUtil.java");
        assertThat(aggregated.getAllFileNodes())
                .hasSize(JACOCO_FILES.size())
                .allSatisfy(file -> assertThat(file.getRelativePath()).startsWith(WORKSPACE_FOLDER))
                .allSatisfy(file -> assertThat(file.getValue(Metric.COMMITS)).isPresent());
        assertThat(aggregated.getAllFileNodes())
                .as("annotations have no lines")
                .filteredOn(file -> file.getValue(Metric.LINE).isEmpty())
                .extracting(FileNode::getName)
                .containsExactlyInAnyOrder("VisibleForTesting.java", "Generated.java");
        assertThat(aggregated.getAllFileNodes())
                .filteredOn(file -> file.getName().equals("PathUtil.java"))
                .singleElement()
                .satisfies(file -> assertThat(file.getValue(Metric.WARNINGS)).contains(new Value(Metric.WARNINGS, 3)));
        assertThat(aggregated.getValue(Metric.LINE)).isEqualTo(coverage.getValue(Metric.LINE));
        assertThat(log.getInfoMessages())
                .contains(
                        "-> " + coverage.getName() + ": 10 files, mapped 10 paths to the paths of other providers "
                                + "by adding the prefix 'src/main/java/'",
                        "-> tree: 1 files",
                        "Aggregated 10 files of 3 providers");
        assertThat(log.getErrorMessages()).isEmpty();
    }

    @Test
    void shouldKeepPathsOfJacocoReportIfFileIsInSeveralModules() {
        var log = createLog();

        var coverage = readJacocoReport("coverage");
        var warnings = new ModuleNode("warnings");
        warnings.addChild(createFile("module-a/" + WORKSPACE_FOLDER + "Ensure.java", new Value(Metric.WARNINGS, 1)));
        warnings.addChild(createFile("module-b/" + WORKSPACE_FOLDER + "Ensure.java", new Value(Metric.WARNINGS, 2)));

        var aggregated = new MetricsAggregator().aggregate(PROJECT, List.of(coverage, warnings), log);

        assertThat(aggregated.getAllFileNodes())
                .extracting(FileNode::getRelativePath)
                .hasSize(JACOCO_FILES.size() + 2)
                .contains("edu/hm/hafner/util/Ensure.java");
        assertThat(log.getErrorMessages())
                .containsExactly(
                        ERRORS_TITLE,
                        "Path 'edu/hm/hafner/util/Ensure.java' matches several files, keeping the path: [module-a/"
                                + WORKSPACE_FOLDER + "Ensure.java, module-b/" + WORKSPACE_FOLDER + "Ensure.java]");
    }

    @Test
    void shouldLogFilesThatAreReportedSeveralTimesBySameProvider() {
        var log = createLog();

        var provider = new ModuleNode("warnings");
        provider.addChild(createFile(PATH, new Value(Metric.WARNINGS, 1)));
        var otherModule = new ModuleNode("other");
        otherModule.addChild(createFile("./" + PATH, new Value(Metric.WARNINGS, 2)));
        provider.addChild(otherModule);

        var aggregated = new MetricsAggregator().aggregate(PROJECT, List.of(provider), log);

        assertThat(aggregated.getAllFileNodes())
                .singleElement()
                .satisfies(file -> assertThat(file).hasRelativePath(PATH));
        assertThat(log.getErrorMessages())
                .containsExactly(
                        ERRORS_TITLE,
                        "File '" + PATH
                                + "' is reported several times by the same provider (e.g., in different modules), "
                                + "merging the values");
    }

    @Test
    void shouldLimitLoggedPathMappings() {
        var log = createLog();

        var coverage = new ModuleNode("coverage");
        var warnings = new ModuleNode("warnings");
        for (int i = 0; i < 25; i++) {
            coverage.addChild(createFile("edu/hm/F" + i + ".java", new Value(Metric.LOC, 1)));
            warnings.addChild(createFile("src" + i + "/edu/hm/F" + i + ".java", new Value(Metric.WARNINGS, 1)));
        }

        new MetricsAggregator().aggregate(PROJECT, List.of(coverage, warnings), log);

        assertThat(log.getInfoMessages())
                .hasSize(1 + 20 + 1 + 1 + 1)
                .startsWith("-> coverage: 25 files, mapped 25 paths to the paths of other providers:")
                .contains("   ... and 5 more", "-> warnings: 25 files", "Aggregated 25 files of 2 providers");
        assertThat(log.getErrorMessages()).isEmpty();
    }

    @Test
    void shouldAddPrefixToPathsWithoutCounterpart() {
        var log = createLog();

        var coverage = new ModuleNode("coverage");
        var forensics = new ModuleNode("forensics");
        for (String fileName : List.of("A.java", "B.java", "C.java")) {
            coverage.addChild(createFile(SUBFOLDER + PATH_PREFIX + fileName, new Value(Metric.LOC, 1)));
            forensics.addChild(createFile(PATH_PREFIX + fileName, new Value(Metric.COMMITS, 1)));
        }
        forensics.addChild(createFile("src/test/java/edu/hm/ATest.java", new Value(Metric.COMMITS, 1)));
        forensics.addChild(createFile("pom.xml", new Value(Metric.COMMITS, 1)));

        var aggregated = new MetricsAggregator().aggregate(PROJECT, List.of(coverage, forensics), log);

        assertThat(aggregated.getAllFileNodes())
                .hasSize(5)
                .allSatisfy(file -> assertThat(file.getRelativePath()).startsWith(SUBFOLDER));
        assertThat(log.getInfoMessages())
                .containsExactly(
                        "-> coverage: 3 files",
                        "-> forensics: 5 files, mapped 3 paths to the paths of other providers "
                                + "by adding the prefix '" + SUBFOLDER + "'",
                        "   added the prefix to the 2 other paths as well",
                        "Aggregated 5 files of 2 providers");
        assertThat(log.getErrorMessages()).isEmpty();
    }

    @Test
    void shouldNotAddPrefixIfThereAreTooFewMappings() {
        var log = createLog();

        var coverage = createTree(SUBFOLDER + PATH_PREFIX + "A.java", new Value(Metric.LOC, 1));
        var forensics = new ModuleNode("forensics");
        forensics.addChild(createFile(PATH_PREFIX + "A.java", new Value(Metric.COMMITS, 1)));
        forensics.addChild(createFile("pom.xml", new Value(Metric.COMMITS, 1)));

        var aggregated = new MetricsAggregator().aggregate(PROJECT, List.of(coverage, forensics), log);

        assertThat(aggregated.getAllFileNodes())
                .extracting(FileNode::getRelativePath)
                .containsExactlyInAnyOrder(SUBFOLDER + PATH_PREFIX + "A.java", "pom.xml");
    }

    @Test
    void shouldShowMessagesOfProvidersBelowTheirSummary() {
        var log = createLog();

        var coverage = createProvider("Coverage", createTree(PATH, new Value(Metric.LOC, 1)));
        when(coverage.createTree(any(), any())).thenAnswer(invocation -> {
            FilteredLog providerLog = invocation.getArgument(1);
            providerLog.logInfo("mapped 1 paths");
            providerLog.logError("Conflict in coverage");
            return createTree(PATH, new Value(Metric.LOC, 1));
        });
        var jenkins = mock(JenkinsFacade.class);
        when(jenkins.getExtensionsFor(MetricsProvider.class)).thenReturn(List.of(coverage));

        new MetricsAggregator(jenkins).aggregate(createRun(), log);

        assertThat(log.getInfoMessages())
                .containsExactly("-> Coverage: 1 files", "   mapped 1 paths", "Aggregated 1 files of 1 providers");
        assertThat(log.getErrorMessages()).containsExactly(ERRORS_TITLE, "Conflict in coverage");
    }

    private ModuleNode readJacocoReport(final String name) {
        try (var stream = MetricsAggregatorTest.class.getResourceAsStream(JACOCO_REPORT);
                var reader = new InputStreamReader(Objects.requireNonNull(stream), StandardCharsets.UTF_8)) {
            return new JacocoParser().parse(reader, name, new FilteredLog(ERRORS_TITLE));
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private Run<?, ?> createRun() {
        var job = mock(Job.class);
        when(job.getDisplayName()).thenReturn(PROJECT);
        Run<?, ?> run = mock(Run.class);
        doReturn(job).when(run).getParent();
        return run;
    }

    private MetricsProvider createProvider(final String name, final Node tree) {
        var provider = mock(MetricsProvider.class);
        when(provider.getDisplayName()).thenReturn(name);
        when(provider.getProvidedMetrics()).thenReturn(Set.of());
        when(provider.createTree(any(), any())).thenReturn(tree);
        when(provider.createFolderValues(any(), any(), any())).thenReturn(new FolderValues());
        return provider;
    }

    private ModuleNode createTree(final String path, final Value... values) {
        var root = new ModuleNode("tree");
        root.addChild(createFile(path, values));
        return root;
    }

    private FileNode createFile(final String path, final Value... values) {
        var file = new FileNode(new PathNormalizer().normalize(path).replaceAll(".*/", ""), path);
        for (Value value : values) {
            file.addValue(value);
        }
        return file;
    }

    private ModuleNode createCoverageTree(final String path) {
        var root = new ModuleNode("coverage");
        var file = root.createPackageNode("edu.hm.hafner").createFileNode(FILE_NAME, TreeString.valueOf(path));
        var method = file.createClassNode("edu.hm.hafner.A").createMethodNode("method", "()V");
        method.addValue(createLineCoverage());
        return root;
    }

    private Value createLineCoverage() {
        return new CoverageBuilder()
                .withMetric(Metric.LINE)
                .withCovered(8)
                .withMissed(2)
                .build();
    }

    private FilteredLog createLog() {
        return new FilteredLog(ERRORS_TITLE);
    }
}
