package io.jenkins.plugins.metrics.view;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import edu.hm.hafner.coverage.Coverage.CoverageBuilder;
import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.MethodNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Value;
import hudson.model.Run;
import io.jenkins.plugins.metrics.model.MetricsProvider;
import io.jenkins.plugins.metrics.view.FileModel.MetricValue;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests the class {@link FileModel}.
 *
 * @author Ullrich Hafner
 */
class FileModelTest {
    private static final String PATH = "src/main/java/A.java";

    @Test
    void shouldCreateStableIdFromPath() {
        assertThat(FileModel.createId(PATH))
                .isEqualTo(FileModel.createId(PATH))
                .matches("[0-9a-f]{64}")
                .isNotEqualTo(FileModel.createId("src/main/java/B.java"));
        // Strings with the same hash code
        assertThat("Aa".hashCode()).isEqualTo("BB".hashCode());
        assertThat(FileModel.createId("Aa")).isNotEqualTo(FileModel.createId("BB"));
    }

    @Test
    void shouldGroupMetricsOfFile() {
        var provider = mock(MetricsProvider.class);
        when(provider.getId()).thenReturn("warnings");
        when(provider.getDisplayName()).thenReturn("Warnings");
        when(provider.getProvidedMetrics()).thenReturn(Set.of(Metric.WARNINGS));

        var model = createModel(createFile(), mock(Run.class), provider);

        assertThat(model.getDisplayName()).isEqualTo("A.java");
        assertThat(model.getPath()).isEqualTo(PATH);
        assertThat(model.getMetricGroups())
                .extracting(FileModel.MetricGroup::name)
                .containsExactly(Messages.Group_Coverage(), Messages.Group_SoftwareMetrics(), "Warnings");
        assertThat(model.getMetricGroups())
                .flatExtracting(FileModel.MetricGroup::values)
                .containsExactly(
                        new MetricValue(Metric.LINE.getDisplayName(), "75.00%"),
                        new MetricValue(Metric.LOC.getDisplayName(), "120"),
                        new MetricValue(Metric.WARNINGS.getDisplayName(), "3"));
    }

    @Test
    void shouldProvideTableOfMethods() {
        var file = createFile();
        assertThat(createModel(file, mock(Run.class)).hasMethods()).isFalse();

        var method = new MethodNode("run", "", 12);
        method.addValue(new Value(Metric.CYCLOMATIC_COMPLEXITY, 5));
        file.createClassNode("A").addChild(method);
        var model = createModel(file, mock(Run.class));

        assertThat(model.hasMethods()).isTrue();
        assertThat(model.getTableModel(MethodsTableModel.ID).getRows()).hasSize(1);
        assertThatExceptionOfType(NoSuchElementException.class)
                .isThrownBy(() -> model.getTableModel("unknown"))
                .withMessageContaining("unknown");
    }

    @Test
    void shouldHandleMissingSourceCode(@TempDir final Path buildFolder) {
        Run<?, ?> run = mock(Run.class);
        when(run.getRootDir()).thenReturn(buildFolder.toFile());

        assertThat(createModel(createFile(), run).isSourceCodeAvailable()).isFalse();
    }

    private FileModel createModel(final FileNode file, final Run<?, ?> run, final MetricsProvider... providers) {
        var tab = mock(MetricsRunTab.class);
        doReturn(run).when(tab).getRun();
        return new FileModel(tab, file, List.of(providers), Locale.ENGLISH);
    }

    private FileNode createFile() {
        var file = new FileNode("A.java", PATH);
        file.addValue(
                new CoverageBuilder(Metric.LINE).withCovered(3).withMissed(1).build());
        file.addValue(new Value(Metric.LOC, 120));
        file.addValue(new Value(Metric.WARNINGS, 3));
        return file;
    }
}
