package io.jenkins.plugins.metrics.view;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import edu.hm.hafner.coverage.ClassNode;
import edu.hm.hafner.coverage.Coverage.CoverageBuilder;
import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.MethodNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.coverage.Value;
import hudson.model.Run;
import io.jenkins.plugins.metrics.model.MetricsProvider;
import io.jenkins.plugins.metrics.view.OverviewModel.CoverageSummary;
import io.jenkins.plugins.metrics.view.OverviewModel.FileMetricSummary;
import io.jenkins.plugins.metrics.view.OverviewModel.MetricSummary;
import io.jenkins.plugins.metrics.view.OverviewModel.ProviderSummary;
import io.jenkins.plugins.metrics.view.OverviewModel.RepositoryCount;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * Tests the class {@link OverviewModel}.
 *
 * @author Ullrich Hafner
 */
class OverviewModelTest {
    private static final String FIRST_FILE = "src/main/A.java";
    private static final String SECOND_FILE = "src/main/B.java";

    @Test
    void shouldCountFilesAndProviders() {
        var model = createModel(List.of(createWarningsProvider(), createForensicsProvider(), createUnusedProvider()));

        assertThat(model.getDisplayName()).isEqualTo(Messages.Overview_displayName());
        assertThat(model.getFileCounts())
                .extracting(FileFilter::getId, FileFilter::getCount)
                .containsExactly(tuple("all", 3L), tuple("source", 1L), tuple("warnings", 2L));
        assertThat(model.getProviderNames()).containsExactly("Warnings", "Forensics");
        assertThat(model.getProviderNamesText()).isEqualTo("Warnings, Forensics");
    }

    @Test
    void shouldShowCoverageOfProject() {
        var model = createModel(List.of());

        assertThat(model.getCoverageSummaries()).singleElement().satisfies(summary -> {
            assertThat(summary.getMetric()).isEqualTo(Metric.LINE);
            assertThat(summary.getPercentage()).isEqualTo("75.00");
            assertThat(summary.getText()).isEqualTo("75.00%");
            assertThat(summary.getCovered()).isEqualTo(3);
            assertThat(summary.getTotal()).isEqualTo(4);
            assertThat(summary.getMissed()).isEqualTo(1);
            assertThat(summary.hasItems()).isTrue();
        });
        assertThat(model.getCoverageSummaries())
                .extracting(CoverageSummary::getMetric)
                .doesNotContain(Metric.FILE);
    }

    @Test
    void shouldShowTotalAndWorstValueOfSoftwareMetrics() {
        var model = createModel(List.of());

        assertThat(model.getSoftwareMetrics())
                .extracting(
                        MetricSummary::getMetric,
                        MetricSummary::getTotal,
                        MetricSummary::getWorst,
                        MetricSummary::getAggregation)
                .containsExactly(
                        // LOC of the project is the sum of the stored LOC of the methods (the lines of the line
                        // coverage are used only if there are no stored LOC), the worst value is the LOC of the class
                        tuple(Metric.LOC, "24", "24", Messages.Aggregation_Maximum()),
                        tuple(Metric.CYCLOMATIC_COMPLEXITY, "12", "8", Messages.Aggregation_Maximum()));
    }

    @Test
    void shouldGroupFileMetricsByProvider() {
        var model = createModel(List.of(createWarningsProvider(), createForensicsProvider()));

        assertThat(model.getProviderSummaries())
                .extracting(ProviderSummary::getDisplayName)
                .containsExactly("Warnings", "Forensics");

        var warnings = model.getProviderSummaries().get(0).getMetrics();
        assertThat(warnings)
                .extracting(
                        FileMetricSummary::getMetric,
                        FileMetricSummary::getTotal,
                        FileMetricSummary::getFileCount,
                        FileMetricSummary::getWorstFile,
                        FileMetricSummary::getWorstValue,
                        FileMetricSummary::isNotSummable)
                .containsExactly(tuple(Metric.WARNINGS, "8", 2, "pom.xml", "5", false));
    }

    @Test
    void shouldShowAuthorsAndCommitsOfProjectInRepositoryCard() {
        var tree = createTree();
        tree.addValue(new Value(Metric.AUTHORS, 5));
        var model = new OverviewModel(
                new MetricsRunTab(mock(Run.class)),
                tree,
                List.of(createWarningsProvider(), createForensicsProvider()),
                Locale.ENGLISH);

        assertThat(model.getRepositoryCounts())
                .extracting(RepositoryCount::getLabel, RepositoryCount::getValue)
                .containsExactly(tuple(Messages.Repository_Authors(), "5"));

        var forensics = model.getProviderSummaries().get(1).getMetrics();
        assertThat(forensics)
                .extracting(FileMetricSummary::getMetric, FileMetricSummary::getTotal, FileMetricSummary::isNotSummable)
                .containsExactly(tuple(Metric.AUTHORS, "–", true), tuple(Metric.CODE_CHURN, "30", false));
    }

    @Test
    void shouldNotSumAuthorsAndCommits() {
        var model = createModel(List.of(createWarningsProvider(), createForensicsProvider()));

        var forensics = model.getProviderSummaries().get(1).getMetrics();
        assertThat(forensics)
                .extracting(
                        FileMetricSummary::getMetric,
                        FileMetricSummary::getTotal,
                        FileMetricSummary::getFileCount,
                        FileMetricSummary::getWorstFile,
                        FileMetricSummary::getWorstValue,
                        FileMetricSummary::isNotSummable)
                .containsExactly(
                        tuple(Metric.AUTHORS, "–", 2, SECOND_FILE, "4", true),
                        tuple(Metric.CODE_CHURN, "30", 2, FIRST_FILE, "20", false));
    }

    @Test
    void shouldHandleTreeWithoutFiles() {
        Run<?, ?> run = mock(Run.class);
        var model = new OverviewModel(new MetricsRunTab(run), new ModuleNode("empty"), List.of(), Locale.ENGLISH);

        assertThat(model.getObject()).isSameAs(run);
        assertThat(model.getCoverageSummaries()).isEmpty();
        assertThat(model.getSoftwareMetrics()).isEmpty();
        assertThat(model.getProviderSummaries()).isEmpty();
        assertThat(model.getProviderNames()).isEmpty();
        assertThat(model.getProviderNamesText()).isEmpty();
        assertThat(model.getRepositoryCounts()).isEmpty();
    }

    private OverviewModel createModel(final List<MetricsProvider> providers) {
        return new OverviewModel(new MetricsRunTab(mock(Run.class)), createTree(), providers, Locale.ENGLISH);
    }

    private MetricsProvider createWarningsProvider() {
        return createProvider("Warnings", EnumSet.of(Metric.WARNINGS, Metric.ERRORS));
    }

    private MetricsProvider createForensicsProvider() {
        return createProvider("Forensics", EnumSet.of(Metric.AUTHORS, Metric.COMMITS, Metric.CODE_CHURN));
    }

    private MetricsProvider createUnusedProvider() {
        return createProvider("Unused", EnumSet.of(Metric.BUGS));
    }

    private MetricsProvider createProvider(final String name, final EnumSet<Metric> metrics) {
        var provider = mock(MetricsProvider.class);
        when(provider.getId()).thenReturn(name.toLowerCase(Locale.ENGLISH));
        when(provider.getDisplayName()).thenReturn(name);
        when(provider.getProvidedMetrics()).thenReturn(metrics);
        return provider;
    }

    private ModuleNode createTree() {
        var root = new ModuleNode("project");

        var first = new FileNode("A.java", FIRST_FILE);
        first.addValue(
                new CoverageBuilder(Metric.LINE).withCovered(3).withMissed(1).build());
        first.addValue(new Value(Metric.WARNINGS, 3));
        first.addValue(new Value(Metric.AUTHORS, 2));
        first.addValue(new Value(Metric.CODE_CHURN, 20));
        var type = new ClassNode("A");
        first.addChild(type);
        addMethod(type, "a", 8);
        addMethod(type, "b", 4);
        root.findOrCreatePackageNode("src/main").addChild(first);

        var second = new FileNode("B.java", SECOND_FILE);
        second.addValue(new Value(Metric.AUTHORS, 4));
        second.addValue(new Value(Metric.CODE_CHURN, 10));
        root.findOrCreatePackageNode("src/main").addChild(second);

        var third = new FileNode("pom.xml", "pom.xml");
        third.addValue(new Value(Metric.WARNINGS, 5));
        root.findOrCreatePackageNode("").addChild(third);

        return root;
    }

    private void addMethod(final ClassNode type, final String name, final int complexity) {
        var method = new MethodNode(name, "()V");
        method.addValue(new Value(Metric.CYCLOMATIC_COMPLEXITY, complexity));
        method.addValue(new Value(Metric.LOC, complexity * 2));
        type.addChild(method);
    }
}
