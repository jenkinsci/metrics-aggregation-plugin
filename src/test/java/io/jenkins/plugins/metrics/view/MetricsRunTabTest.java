package io.jenkins.plugins.metrics.view;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.coverage.Value;
import edu.hm.hafner.util.FilteredLog;
import hudson.model.Run;
import io.jenkins.plugins.metrics.model.Aggregation;
import io.jenkins.plugins.metrics.model.FolderValues;
import io.jenkins.plugins.metrics.model.MetricsAggregator;
import io.jenkins.plugins.metrics.model.MetricsProvider;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.kohsuke.stapler.HttpResponses.HttpResponseException;

/**
 * Tests the class {@link MetricsRunTab}.
 *
 * @author Ullrich Hafner
 */
class MetricsRunTabTest {
    @Test
    void shouldUseMetricsAsUrl() {
        var tab = new MetricsRunTab(mock(Run.class), createAggregator(new ModuleNode("empty")));

        assertThat(tab.getUrlName()).isEqualTo("insights");
        assertThat(tab.getDisplayName()).isEqualTo(Messages.RunTab_displayName());
    }

    @Test
    void shouldHideTabWithoutFiles() {
        var tab = new MetricsRunTab(mock(Run.class), createAggregator(new ModuleNode("empty")));

        assertThat(tab.getIconFileName()).isNull();
    }

    @Test
    void shouldShowTableOfFiles() {
        var tab = new MetricsRunTab(mock(Run.class), createAggregator(createTree()));

        assertThat(tab.getIconFileName()).isEqualTo("symbol-analytics-outline plugin-ionicons-api");
        assertThat(tab.getTableModel(MetricsRunTab.FILES_TABLE_ID).getRows()).hasSize(1);
        assertThat(tab.getTableRows(MetricsRunTab.FILES_TABLE_ID))
                .contains("\"fileName\":\"A.java\"", "\"WARNINGS\":{\"display\":\"3\",\"sort\":3.0}");
    }

    @Test
    void shouldProvideOverviewAsStartPage() {
        var tab = new MetricsRunTab(mock(Run.class), createAggregator(createTree()));

        assertThat(tab.getOverview().getTab()).isSameAs(tab);
        assertThat(tab.getOverview().getFileCounts())
                .first()
                .extracting(FileFilter::getCount)
                .isEqualTo(1L);
    }

    @Test
    void shouldProvideLogOfAggregation() {
        var aggregator = createAggregator(createTree());
        when(aggregator.aggregate(any(Run.class), any())).thenAnswer(invocation -> {
            FilteredLog log = invocation.getArgument(1);
            log.logInfo("-> Warnings: 1 files");
            log.logError("Path conflict");
            return new Aggregation(createTree(), new FolderValues());
        });
        var tab = new MetricsRunTab(mock(Run.class), aggregator);

        var log = tab.getLog();

        assertThat(log.getDisplayName()).isEqualTo(Messages.Log_displayName());
        assertThat(log.getTab()).isSameAs(tab);
        assertThat(log.hasErrors()).isTrue();
        assertThat(log.getInfoMessages()).containsExactly("-> Warnings: 1 files");
        assertThat(log.getErrorMessages()).hasSize(2).endsWith("Path conflict");
        assertThat(tab.getErrorCount()).isEqualTo(1);
        assertThat(tab.getErrorBadge().getText()).isEqualTo("1");
        assertThat(tab.getErrorBadge().getSeverity()).isEqualTo("danger");
        verify(aggregator).aggregate(any(Run.class), any());
    }

    @Test
    void shouldUseProvidersForColumnGroups() {
        var provider = mock(MetricsProvider.class);
        when(provider.getProvidedMetrics()).thenReturn(Set.of(Metric.WARNINGS));
        var aggregator = createAggregator(createTree());
        when(aggregator.getProviders()).thenReturn(List.of(provider));

        var tab = new MetricsRunTab(mock(Run.class), aggregator);

        assertThat(tab.getTableModel(MetricsRunTab.FILES_TABLE_ID))
                .isInstanceOfSatisfying(
                        MetricsTableModel.class,
                        model -> assertThat(model.getProviders()).containsExactly(provider));
    }

    @Test
    void shouldCacheTreeOfCompletedBuild() {
        var aggregator = createAggregator(createTree());
        Run<?, ?> run = mock(Run.class);

        new MetricsRunTab(run, aggregator).getTree();
        new MetricsRunTab(run, aggregator).getTree();

        verify(aggregator).aggregate(eq(run), any());
    }

    @Test
    void shouldNotCacheTreeOfRunningBuild() {
        var aggregator = createAggregator(createTree());
        Run<?, ?> run = mock(Run.class);
        when(run.isBuilding()).thenReturn(true);

        new MetricsRunTab(run, aggregator).getTree();
        new MetricsRunTab(run, aggregator).getTree();

        verify(aggregator, times(2)).aggregate(eq(run), any());
    }

    @Test
    void shouldFindFileById() {
        var tab = new MetricsRunTab(mock(Run.class), createAggregator(createTree()));

        var file = tab.getFile(FileModel.createId("src/A.java"));

        assertThat(file.getTab()).isSameAs(tab);
        assertThat(file.getPath()).isEqualTo("src/A.java");
        assertThat(tab.getTableRows(MetricsRunTab.FILES_TABLE_ID))
                .contains("\"fileId\":\"" + FileModel.createId("src/A.java") + "\"");
        assertThatExceptionOfType(HttpResponseException.class).isThrownBy(() -> tab.getFile("unknown"));
    }

    @Test
    void shouldThrowExceptionForUnknownTable() {
        var tab = new MetricsRunTab(mock(Run.class), createAggregator(createTree()));

        assertThatExceptionOfType(NoSuchElementException.class)
                .isThrownBy(() -> tab.getTableModel("unknown"))
                .withMessageContaining("unknown");
    }

    private MetricsAggregator createAggregator(final ModuleNode tree) {
        var aggregator = mock(MetricsAggregator.class);
        when(aggregator.aggregate(any(Run.class), any())).thenReturn(new Aggregation(tree, new FolderValues()));
        return aggregator;
    }

    private ModuleNode createTree() {
        var root = new ModuleNode("project");
        var file = new FileNode("A.java", "src/A.java");
        file.addValue(new Value(Metric.WARNINGS, 3));
        root.createPackageNode("src").addChild(file);
        return root;
    }
}
