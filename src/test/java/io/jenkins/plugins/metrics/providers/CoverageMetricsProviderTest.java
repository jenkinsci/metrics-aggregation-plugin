package io.jenkins.plugins.metrics.providers;

import static edu.hm.hafner.coverage.assertions.Assertions.*;
import static org.mockito.Mockito.*;

import edu.hm.hafner.coverage.Coverage.CoverageBuilder;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.util.FilteredLog;
import edu.hm.hafner.util.TreeString;
import hudson.model.Run;
import io.jenkins.plugins.coverage.metrics.steps.CoverageBuildAction;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests the class {@link CoverageMetricsProvider}.
 *
 * @author Ullrich Hafner
 */
class CoverageMetricsProviderTest {
    @Test
    void shouldProvideCoverageAndSoftwareMetrics() {
        var provider = new CoverageMetricsProvider();

        assertThat(provider.getId()).isEqualTo("coverage");
        assertThat(provider.getDisplayName()).isEqualTo("Coverage");
        assertThat(provider.getProvidedMetrics())
                .contains(
                        Metric.LINE,
                        Metric.BRANCH,
                        Metric.MUTATION,
                        Metric.LOC,
                        Metric.CYCLOMATIC_COMPLEXITY,
                        Metric.TESTS)
                .doesNotContain(Metric.FILE, Metric.CLASS, Metric.WARNINGS, Metric.AUTHORS, Metric.CODE_CHURN);
    }

    @Test
    void shouldCreateEmptyTreeWithoutCoverageResults() {
        var run = createRun();

        var tree = new CoverageMetricsProvider().createTree(run, createLog());

        assertThat(tree.getAllFileNodes()).isEmpty();
    }

    @Test
    void shouldMergeTreesOfAllCoverageResults() {
        var run = createRun(
                createAction(createTree("A.java", Metric.LINE)), createAction(createTree("B.java", Metric.BRANCH)));

        var tree = new CoverageMetricsProvider().createTree(run, createLog());

        assertThat(tree.getAllFileNodes()).extracting(Node::getName).containsExactlyInAnyOrder("A.java", "B.java");
        assertThat(tree.getValue(Metric.LINE)).isPresent();
        assertThat(tree.getValue(Metric.BRANCH)).isPresent();
    }

    private Run<?, ?> createRun(final CoverageBuildAction... actions) {
        Run<?, ?> run = mock(Run.class);
        when(run.getActions(CoverageBuildAction.class)).thenReturn(List.of(actions));
        return run;
    }

    private CoverageBuildAction createAction(final Node tree) {
        var action = mock(CoverageBuildAction.class);
        when(action.getResult()).thenReturn(tree);
        return action;
    }

    private ModuleNode createTree(final String fileName, final Metric metric) {
        var root = new ModuleNode("Coverage");
        var method = root.createPackageNode("edu.hm.hafner")
                .createFileNode(fileName, TreeString.valueOf("src/main/java/edu/hm/hafner/" + fileName))
                .createClassNode("edu.hm.hafner." + fileName)
                .createMethodNode("method", "()V");
        method.addValue(new CoverageBuilder()
                .withMetric(metric)
                .withCovered(5)
                .withMissed(5)
                .build());
        return root;
    }

    private FilteredLog createLog() {
        return new FilteredLog("Errors");
    }
}
