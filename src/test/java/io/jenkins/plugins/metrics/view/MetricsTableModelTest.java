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
    void shouldNameColumnsAndHideMetricsThatAreNotVisibleByDefault() {
        var columns = createModel().getColumns();

        assertThat(columns)
                .extracting(column -> getDefinition(column).get(NAME).asString())
                .containsExactly(
                        MetricsTableModel.FILE_NAME, MetricsTableModel.FOLDER, "LINE", "LOC", "NCSS", "WARNINGS");
        assertThat(columns)
                .extracting(column -> getDefinition(column).has(VISIBLE))
                .containsExactly(false, false, false, false, true, false);
        assertThat(getDefinition(columns.get(4)).get(VISIBLE).asBoolean()).isFalse();
    }

    @Test
    void shouldGroupColumnsByTypeAndProvider() {
        var groups = createModel().getColumnGroups();

        assertThat(groups)
                .extracting(ColumnGroup::getId)
                .containsExactly("file", "coverage", "software-metrics", "provider-warnings");
        assertThat(groups)
                .extracting(ColumnGroup::getDisplayName)
                .containsExactly(
                        Messages.Group_File(), Messages.Group_Coverage(), Messages.Group_SoftwareMetrics(), "Warnings");

        assertThat(groups.get(0).getColumns()).singleElement().satisfies(column -> {
            assertThat(column.getName()).isEqualTo(MetricsTableModel.FOLDER);
            assertThat(column.getLabel()).isEqualTo(Messages.Column_Folder());
            assertThat(column.isVisibleByDefault()).isTrue();
        });
        assertThat(groups.get(1).getColumns()).extracting(ColumnOption::getName).containsExactly("LINE");
        assertThat(groups.get(2).getColumns()).extracting(ColumnOption::getName).containsExactly("LOC", "NCSS");
        assertThat(groups.get(2).getColumns())
                .extracting(ColumnOption::isVisibleByDefault)
                .containsExactly(true, false);
        assertThat(groups.get(2).getColumns())
                .extracting(ColumnOption::getLabel)
                .containsExactly(Metric.LOC.getDisplayName(), Metric.NCSS.getDisplayName());
        assertThat(groups.get(3).getColumns()).extracting(ColumnOption::getName).containsExactly("WARNINGS");
    }

    @Test
    void shouldShowPackageInsteadOfFolderIfFilesHavePackages() {
        var tree = createTree();
        var path = tree.getAllFileNodes().getFirst().getRelativePath();

        var model = new MetricsTableModel(ID, tree, Map.of(path, "edu.hm.hafner"), List.of(), Locale.ENGLISH);

        assertThat(model.hasPackages()).isTrue();
        assertThat(model.getColumns())
                .extracting(column -> getDefinition(column).get(NAME).asString())
                .startsWith(MetricsTableModel.FILE_NAME, MetricsTableModel.PACKAGE, MetricsTableModel.FOLDER);
        assertThat(getDefinition(model.getColumns().get(1)).has(VISIBLE)).isFalse();
        assertThat(getDefinition(model.getColumns().get(2)).get(VISIBLE).asBoolean())
                .isFalse();
        assertThat(model.getColumnGroups().getFirst().getColumns())
                .extracting(ColumnOption::getName, ColumnOption::isVisibleByDefault)
                .containsExactly(tuple(MetricsTableModel.PACKAGE, true), tuple(MetricsTableModel.FOLDER, false));
        assertThat(getRow(model, 0)).containsEntry(MetricsTableModel.PACKAGE, "edu.hm.hafner");
        assertThat(getRow(model, 1)).containsEntry(MetricsTableModel.PACKAGE, MetricsTableModel.NO_VALUE);
    }

    @Test
    void shouldShowSpecialCharactersInNames() {
        var tree = new ModuleNode("project");
        var path = "src/<folder>/<A> & B.java";
        var file = new FileNode("<A> & B.java", path);
        file.addValue(new Value(Metric.WARNINGS, 1));
        tree.addChild(file);

        var model = new MetricsTableModel(ID, tree, Map.of(path, "<package>"), List.of(), Locale.ENGLISH);

        assertThat(getRow(model, 0))
                .containsEntry(MetricsTableModel.FILE_NAME, "&lt;A&gt; &amp; B.java")
                .containsEntry(MetricsTableModel.FOLDER, "src/&lt;folder&gt;")
                .containsEntry(MetricsTableModel.PACKAGE, "&lt;package&gt;");
    }

    @Test
    void shouldShowFolderIfFilesHaveNoPackages() {
        var model = createModel();

        assertThat(model.hasPackages()).isFalse();
        assertThat(model.getColumns())
                .extracting(column -> getDefinition(column).get(NAME).asString())
                .doesNotContain(MetricsTableModel.PACKAGE);
    }

    @Test
    void shouldProvideOutlierThresholdsOfAbsoluteMetrics() {
        var tree = new ModuleNode("project");
        var values = List.of(1, 1, 1, 2, 2, 3, 4, 6, 8, 12, 15, 30, 45, 80, 200);
        for (int index = 0; index < values.size(); index++) {
            var file = new FileNode("F" + index + ".java", "F" + index + ".java");
            file.addValue(new Value(Metric.WARNINGS, values.get(index)));
            file.addValue(new Value(Metric.TESTS, values.get(index)));
            tree.addChild(file);
        }

        var model = new MetricsTableModel(ID, tree, List.of(), Locale.ENGLISH);

        assertThat(model.getOutlierThresholds()).isEqualTo("{\"WARNINGS\":200.0}");
        assertThat(createModel().getOutlierThresholds()).isEqualTo("{}");
    }

    @Test
    void shouldProvideCoverageColumns() {
        assertThat(createModel().getCoverageColumns()).isEqualTo("LINE");

        var withoutCoverage = new ModuleNode("project");
        var file = new FileNode("A.java", "A.java");
        file.addValue(new Value(Metric.WARNINGS, 1));
        withoutCoverage.addChild(file);
        assertThat(new MetricsTableModel(ID, withoutCoverage, List.of(), Locale.ENGLISH).getCoverageColumns())
                .isEmpty();
    }

    @Test
    void shouldGroupFileMetricsWithoutProviderInOtherGroup() {
        var model = new MetricsTableModel(ID, createTree(), List.of(), Locale.ENGLISH);

        assertThat(model.getProviders()).isEmpty();
        assertThat(model.getColumnGroups())
                .extracting(ColumnGroup::getId)
                .containsExactly("file", "coverage", "software-metrics", "other");
        assertThat(model.getColumnGroups()).last().satisfies(group -> {
            assertThat(group.getDisplayName()).isEqualTo(Messages.Group_Other());
            assertThat(group.getColumns()).extracting(ColumnOption::getName).containsExactly("WARNINGS");
        });
    }

    @Test
    void shouldProvideProvidersOfTheMetrics() {
        var coverage = createProvider("coverage", Metric.LINE, Metric.LOC, Metric.NCSS);
        var warnings = createProvider("warnings", Metric.WARNINGS);
        var forensics = createProvider("forensics", Metric.AUTHORS);

        var model = new MetricsTableModel(ID, createTree(), List.of(coverage, warnings, forensics), Locale.ENGLISH);

        assertThat(model.getProviders()).containsExactly(coverage, warnings);
        assertThat(model.getColumnGroups()).extracting(ColumnGroup::getId).doesNotContain("provider-forensics");
    }

    @Test
    void shouldSaveStateWithFixedKeyAndUseOptimalPageLength() {
        var configuration = createModel().getTableConfiguration();

        assertThat(configuration.isUseButtons()).isFalse();
        assertThat(configuration.isUseStateSave()).isTrue();
        assertThat(configuration.isUseOptimalPageLength()).isTrue();
        assertThat(configuration.getConfiguration()).contains("\"stateSaveKey\":\"metrics-aggregation-files\"");
    }

    @Test
    void shouldCountFilesOfFilters() {
        var tree = createTree();
        var withoutWarnings = new FileNode("C.java", "C.java");
        withoutWarnings.addValue(new Value(Metric.WARNINGS, 0));
        withoutWarnings.addValue(new Value(Metric.AUTHORS, 2));
        tree.getChildren().getLast().addChild(withoutWarnings);

        var model = new MetricsTableModel(ID, tree, List.of(), Locale.ENGLISH);

        assertThat(model.getFileFilters())
                .extracting(FileFilter::getId)
                .containsExactly(
                        MetricsTableModel.ALL_FILES_FILTER,
                        MetricsTableModel.SOURCE_FILES_FILTER,
                        MetricsTableModel.WARNINGS_FILTER);
        assertThat(model.getFileFilters())
                .extracting(FileFilter::getLabel)
                .containsExactly(
                        Messages.Filter_AllFiles(), Messages.Filter_SourceFiles(), Messages.Filter_FilesWithWarnings());
        assertThat(model.getFileFilters()).extracting(FileFilter::getCount).containsExactly(3L, 1L, 1L);
        assertThat(model.getDefaultFileFilter()).isEqualTo(MetricsTableModel.SOURCE_FILES_FILTER);
    }

    @Test
    void shouldShowAllFilesByDefaultIfThereAreNoSourceFiles() {
        var tree = new ModuleNode("project");
        var file = new FileNode("B.java", "B.java");
        file.addValue(new Value(Metric.ERRORS, 1));
        tree.addChild(file);

        var model = new MetricsTableModel(ID, tree, List.of(), Locale.ENGLISH);

        assertThat(model.getFileFilters()).extracting(FileFilter::getCount).containsExactly(1L, 0L, 1L);
        assertThat(model.getDefaultFileFilter()).isEqualTo(MetricsTableModel.ALL_FILES_FILTER);
    }

    @Test
    void shouldMarkSourceFilesAndFilesWithWarnings() {
        var model = createModel();

        assertThat(getRow(model, 0))
                .containsEntry(MetricsTableModel.SOURCE_FILE, true)
                .containsEntry(MetricsTableModel.WITH_WARNINGS, false);
        assertThat(getRow(model, 1))
                .containsEntry(MetricsTableModel.SOURCE_FILE, false)
                .containsEntry(MetricsTableModel.WITH_WARNINGS, true);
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
        when(provider.getDisplayName()).thenReturn(Character.toUpperCase(id.charAt(0)) + id.substring(1));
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
