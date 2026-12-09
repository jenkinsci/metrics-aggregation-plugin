package io.jenkins.plugins.metrics.model;

import static edu.hm.hafner.coverage.assertions.Assertions.*;
import static org.mockito.Mockito.*;

import edu.hm.hafner.coverage.Coverage.CoverageBuilder;
import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.coverage.Value;
import edu.hm.hafner.util.FilteredLog;
import edu.hm.hafner.util.TreeString;
import hudson.model.Job;
import hudson.model.Run;
import io.jenkins.plugins.util.JenkinsFacade;
import java.util.List;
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
        var aggregated = aggregator.aggregate(createRun(), log);

        assertThat(aggregator.getProviders()).containsExactly(warnings, forensics);
        assertThat(aggregated).hasName(PROJECT);
        assertThat(aggregated.getAllFileNodes())
                .singleElement()
                .satisfies(file -> assertThat(file).hasOnlyValueMetrics(Metric.WARNINGS, Metric.AUTHORS));
        assertThat(log.getInfoMessages()).contains("-> Warnings: 1 files", "-> Forensics: 1 files");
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
        return provider;
    }

    private ModuleNode createTree(final String path, final Value... values) {
        var root = new ModuleNode("tree");
        var file = new FileNode(new PathNormalizer().normalize(path).replaceAll(".*/", ""), path);
        for (Value value : values) {
            file.addValue(value);
        }
        root.addChild(file);
        return root;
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
