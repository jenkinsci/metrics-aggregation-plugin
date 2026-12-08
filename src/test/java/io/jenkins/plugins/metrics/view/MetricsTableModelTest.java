package io.jenkins.plugins.metrics.view;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import edu.hm.hafner.coverage.Coverage.CoverageBuilder;
import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.coverage.Value;
import edu.hm.hafner.util.TreeString;
import io.jenkins.plugins.datatables.DetailedCell;
import io.jenkins.plugins.datatables.TableColumn;
import io.jenkins.plugins.metrics.model.MetricsProvider;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Tests the class {@link MetricsTableModel}.
 *
 * @author Ullrich Hafner
 */
class MetricsTableModelTest {
    private static final String ID = "metrics-files";
    private static final String CLASS_NAME = "className";
    private static final String VISIBLE = "visible";
    private static final String NAME = "name";

    @Test
    void shouldCreateColumnsForAllMetrics() {
        var model = createModel();

        assertThat(model.getId()).isEqualTo(ID);
        assertThat(model.getMetrics()).containsExactly(Metric.LINE, Metric.LOC, Metric.NCSS, Metric.WARNINGS);
        assertThat(model.getColumns())
                .extracting(TableColumn::getHeaderLabel)
                .containsExactly(
                        Messages.Column_File(),
                        Messages.Column_Folder(),
                        Metric.LINE.getDisplayName(),
                        Metric.LOC.getDisplayName(),
                        Metric.NCSS.getDisplayName(),
                        Metric.WARNINGS.getDisplayName());
    }

    @Test
    void shouldMarkFileAndFolderColumns() {
        var columns = createModel().getColumns();

        var file = getDefinition(columns.get(0));
        assertThat(file.get(NAME).asString()).isEqualTo(MetricsTableModel.FILE_NAME);
        assertThat(file.get(CLASS_NAME).asString()).isEqualTo(MetricsTableModel.ALWAYS_VISIBLE);
        assertThat(file.has(VISIBLE)).isFalse();

        var folder = getDefinition(columns.get(1));
        assertThat(folder.get(NAME).asString()).isEqualTo(MetricsTableModel.FOLDER);
        assertThat(folder.get(CLASS_NAME).asString()).isEqualTo(MetricsTableModel.COMMON_COLUMN);
        assertThat(folder.has(VISIBLE)).isFalse();
    }

    @Test
    void shouldShowDefaultMetricsAndHideOtherMetrics() {
        var columns = createModel().getColumns();

        var line = getDefinition(columns.get(2));
        assertThat(line.get(NAME).asString()).isEqualTo("LINE");
        assertThat(line.get(CLASS_NAME).asString()).isEqualTo("metrics-provider-coverage metrics-default text-end");
        assertThat(line.has(VISIBLE)).isFalse();

        var ncss = getDefinition(columns.get(4));
        assertThat(ncss.get(NAME).asString()).isEqualTo("NCSS");
        assertThat(ncss.get(CLASS_NAME).asString()).isEqualTo("metrics-provider-coverage text-end");
        assertThat(ncss.get(VISIBLE).asBoolean()).isFalse();

        var warnings = getDefinition(columns.get(5));
        assertThat(warnings.get(CLASS_NAME).asString()).isEqualTo("metrics-provider-warnings metrics-default text-end");
        assertThat(warnings.has(VISIBLE)).isFalse();
    }

    @Test
    void shouldMarkMetricsWithoutProvider() {
        var model = new MetricsTableModel(ID, createTree(), List.of(), Locale.ENGLISH);

        assertThat(model.getProviders()).isEmpty();
        assertThat(getDefinition(model.getColumns().get(2)).get(CLASS_NAME).asString())
                .isEqualTo("metrics-default text-end");
    }

    @Test
    void shouldProvideProvidersOfTheMetrics() {
        var coverage = createProvider("coverage", Metric.LINE, Metric.LOC, Metric.NCSS);
        var warnings = createProvider("warnings", Metric.WARNINGS);
        var forensics = createProvider("forensics", Metric.AUTHORS);

        var model = new MetricsTableModel(ID, createTree(), List.of(coverage, warnings, forensics), Locale.ENGLISH);

        assertThat(model.getProviders()).containsExactly(coverage, warnings);
    }

    @Test
    void shouldSelectColumnsAndSaveState() {
        var configuration = createModel().getTableConfiguration();

        assertThat(configuration.isUseButtons()).isTrue();
        assertThat(configuration.isUseStateSave()).isTrue();
        assertThat(configuration.getConfiguration())
                .contains("{\"extend\":\"colvis\",\"columns\":\":not(.always-visible)\"}")
                .contains("\"stateSaveKey\":\"metrics-aggregation-files\"");
    }

    @Test
    void shouldCreateRowForEachFile() {
        var model = createModel();

        assertThat(model.getRows()).hasSize(2);

        var covered = getRow(model, 0);
        assertThat(covered)
                .containsEntry(MetricsTableModel.FILE_NAME, "A.java")
                .containsEntry(MetricsTableModel.FOLDER, "src/main/java");
        assertThat(getCell(covered, Metric.LINE).getDisplay()).isEqualTo("80.00%");
        assertThat(getCell(covered, Metric.WARNINGS).getDisplay()).isEqualTo(MetricsTableModel.NO_VALUE);
        assertThat(getCell(covered, Metric.WARNINGS).getSort()).isEqualTo(-1.0);

        var warnings = getRow(model, 1);
        assertThat(warnings)
                .containsEntry(MetricsTableModel.FILE_NAME, "B.java")
                .containsEntry(MetricsTableModel.FOLDER, MetricsTableModel.NO_VALUE);
        assertThat(getCell(warnings, Metric.WARNINGS).getDisplay()).isEqualTo("3");
        assertThat(getCell(warnings, Metric.WARNINGS).getSort()).isEqualTo(3.0);
        assertThat(getCell(warnings, Metric.LINE).getDisplay()).isEqualTo(MetricsTableModel.NO_VALUE);
    }

    private MetricsTableModel createModel() {
        return new MetricsTableModel(
                ID,
                createTree(),
                List.of(
                        createProvider("coverage", Metric.LINE, Metric.LOC, Metric.NCSS),
                        createProvider("warnings", Metric.WARNINGS, Metric.ERRORS)),
                Locale.ENGLISH);
    }

    private MetricsProvider createProvider(final String id, final Metric first, final Metric... others) {
        var provider = mock(MetricsProvider.class);
        when(provider.getId()).thenReturn(id);
        when(provider.getProvidedMetrics()).thenReturn(EnumSet.of(first, others));
        return provider;
    }

    private JsonNode getDefinition(final TableColumn column) {
        return new ObjectMapper().readTree(column.getDefinition());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> getRow(final MetricsTableModel model, final int index) {
        return (Map<String, Object>) model.getRows().get(index);
    }

    @SuppressWarnings("unchecked")
    private DetailedCell<Double> getCell(final Map<String, Object> row, final Metric metric) {
        return (DetailedCell<Double>) row.get(metric.name());
    }

    private ModuleNode createTree() {
        var root = new ModuleNode("project");
        var fileWithCoverage = root.createPackageNode("src.main.java")
                .createFileNode("A.java", TreeString.valueOf("src/main/java/A.java"));
        var method = fileWithCoverage.createClassNode("A").createMethodNode("method", "()V");
        method.addValue(new CoverageBuilder()
                .withMetric(Metric.LINE)
                .withCovered(8)
                .withMissed(2)
                .build());
        method.addValue(new Value(Metric.NCSS, 10));

        var file = new FileNode("B.java", "B.java");
        file.addValue(new Value(Metric.WARNINGS, 3));
        root.createPackageNode("-").addChild(file);
        return root;
    }
}
