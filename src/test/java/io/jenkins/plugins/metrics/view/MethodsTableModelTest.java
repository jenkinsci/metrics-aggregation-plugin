package io.jenkins.plugins.metrics.view;

import static org.assertj.core.api.Assertions.*;

import edu.hm.hafner.coverage.Coverage.CoverageBuilder;
import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.MethodNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Value;
import io.jenkins.plugins.datatables.DetailedCell;
import io.jenkins.plugins.datatables.TableColumn;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Tests the class {@link MethodsTableModel}.
 *
 * @author Ullrich Hafner
 */
class MethodsTableModelTest {
    @Test
    void shouldShowMethodsOfSoftwareMetrics() {
        var file = createFile();
        addMethodsOfSoftwareMetrics(file);

        var model = createModel(file);

        assertThat(model.getColumns())
                .extracting(TableColumn::getHeaderLabel)
                .containsExactly(
                        Messages.Column_Method(),
                        Messages.Column_Line(),
                        Metric.NCSS.getLabel(),
                        Metric.CYCLOMATIC_COMPLEXITY.getLabel());
        assertThat(model.getRows()).hasSize(2);
        assertThat(getRow(model, 0)).containsEntry(MethodsTableModel.METHOD, "A");
        assertThat(getCell(model, 0, MethodsTableModel.LINE).getDisplay()).isEqualTo("<a href=\"#L10\">10</a>");
        assertThat(getCell(model, 0, "NCSS").getDisplay()).isEqualTo(MetricsTableModel.NO_VALUE);
        assertThat(getRow(model, 1)).containsEntry(MethodsTableModel.METHOD, "A");
        assertThat(getCell(model, 1, "CYCLOMATIC_COMPLEXITY").getDisplay()).isEqualTo("7");
        assertThat(getCell(model, 1, "NCSS").getSort()).isEqualTo(30.0);
    }

    @Test
    void shouldShowCoverageOfMethodsOfSoftwareMetrics() {
        var file = createFile();
        addMethodsOfSoftwareMetrics(file);
        addMethodOfCoverage(file);

        var model = createModel(file);

        assertThat(model.getColumns())
                .extracting(TableColumn::getHeaderLabel)
                .containsExactly(
                        Messages.Column_Method(),
                        Messages.Column_Line(),
                        Metric.LINE.getLabel(),
                        Metric.NCSS.getLabel(),
                        Metric.CYCLOMATIC_COMPLEXITY.getLabel(),
                        Metric.CRAP.getLabel());
        assertThat(model.getRows()).hasSize(2);
        assertThat(getCell(model, 0, "LINE").getDisplay()).isEqualTo("50.00%");
        assertThat(getCell(model, 0, "CYCLOMATIC_COMPLEXITY").getDisplay()).isEqualTo("2");
        assertThat(getCell(model, 0, "CRAP").getDisplay()).isEqualTo("1.12"); // uses the complexity of the coverage
        assertThat(getCell(model, 1, "LINE").getDisplay()).isEqualTo(MetricsTableModel.NO_VALUE);
        assertThat(getCell(model, 1, "CRAP").getDisplay()).isEqualTo(MetricsTableModel.NO_VALUE);
    }

    @Test
    void shouldHideLessImportantColumnsFirst() {
        var file = createFile();
        addMethodsOfSoftwareMetrics(file);
        addMethodOfCoverage(file);

        var model = createModel(file);

        assertThat(model.getTableConfiguration().getConfiguration()).contains("responsive");
        assertThat(model.getColumns())
                .extracting(TableColumn::getDefinition)
                .satisfiesExactly(
                        method -> assertThat(method).contains("\"responsivePriority\" : 1"),
                        line -> assertThat(line).contains("\"responsivePriority\" : 2"),
                        coverage -> assertThat(coverage).contains("\"responsivePriority\" : 10"),
                        ncss -> assertThat(ncss).contains("\"responsivePriority\" : 100"),
                        complexity -> assertThat(complexity).contains("\"responsivePriority\" : 10"),
                        crap -> assertThat(crap).contains("\"responsivePriority\" : 10"));
    }

    @Test
    void shouldShowDefaultColumnsOnly() {
        var file = createFile();
        addMethodsOfSoftwareMetrics(file);
        addMethodOfCoverage(file);

        var model = createModel(file);

        assertThat(model.getTableConfiguration().getConfiguration()).contains(MethodsTableModel.STATE_KEY);
        assertThat(model.getColumns())
                .filteredOn(column -> column.getDefinition().contains("\"visible\" : false"))
                .extracting(TableColumn::getHeaderLabel)
                .containsExactly(Metric.NCSS.getLabel());
    }

    @Test
    void shouldGroupSelectableColumns() {
        var file = createFile();
        addMethodsOfSoftwareMetrics(file);
        addMethodOfCoverage(file);

        var groups = createModel(file).getColumnGroups();

        assertThat(groups)
                .extracting(ColumnGroup::getDisplayName)
                .containsExactly(Messages.Group_Method(), Messages.Group_Coverage(), Messages.Group_SoftwareMetrics());
        assertThat(groups)
                .flatExtracting(ColumnGroup::getColumns)
                .extracting(ColumnOption::getName, ColumnOption::isVisibleByDefault)
                .containsExactly(
                        tuple(MethodsTableModel.LINE, true),
                        tuple("LINE", true),
                        tuple("NCSS", false),
                        tuple("CYCLOMATIC_COMPLEXITY", true),
                        tuple("CRAP", true));
    }

    @Test
    void shouldSelectClassOnlyIfThereAreSeveralClasses() {
        var file = createFile();
        addMethodsOfSoftwareMetrics(file);
        assertThat(getMethodColumns(file)).containsExactly(MethodsTableModel.LINE);

        var method = new MethodNode("run", "");
        method.addValue(new Value(Metric.NCSS, 1));
        file.createClassNode("edu.hm.Inner").addChild(method);

        assertThat(getMethodColumns(file)).containsExactly(MethodsTableModel.LINE, MethodsTableModel.CLASS);
    }

    private List<String> getMethodColumns(final FileNode file) {
        return createModel(file).getColumnGroups().get(0).getColumns().stream()
                .map(ColumnOption::getName)
                .toList();
    }

    @Test
    void shouldHighlightRiskyMethods() {
        var file = createFile();
        addUncoveredMethod(file, "accepted", 10, 5);
        addUncoveredMethod(file, "risky", 20, 6);

        var model = createModel(file);

        assertThat(getCell(model, 0, "CRAP").getDisplay()).isEqualTo("30.00");
        assertThat(getCell(model, 1, "CRAP").getDisplay())
                .isEqualTo("<span class=\"jenkins-!-error-color\">42.00</span>");
        assertThat(getCell(model, 1, "CRAP").getSort()).isEqualTo(42.0);
    }

    private void addUncoveredMethod(final FileNode file, final String name, final int line, final int complexity) {
        var method = new MethodNode(name, "()V", line);
        method.addValue(
                new CoverageBuilder(Metric.LINE).withCovered(0).withMissed(3).build());
        method.addValue(new Value(Metric.CYCLOMATIC_COMPLEXITY, complexity));
        file.findOrCreateClassNode("A").addChild(method);
    }

    @Test
    void shouldShowMethodsOfCoverageIfThereAreNoSoftwareMetrics() {
        var file = createFile();
        addMethodOfCoverage(file);

        var model = createModel(file);

        assertThat(model.getColumns())
                .extracting(TableColumn::getHeaderLabel)
                .containsExactly(
                        Messages.Column_Method(),
                        Messages.Column_Line(),
                        Metric.LINE.getLabel(),
                        Metric.INSTRUCTION.getLabel(),
                        Metric.LOC.getLabel(), // derived from the line coverage
                        Metric.CYCLOMATIC_COMPLEXITY.getLabel(),
                        Metric.CRAP.getLabel());
        assertThat(model.getRows()).hasSize(1);
        assertThat(getRow(model, 0)).containsEntry(MethodsTableModel.METHOD, "&lt;init&gt;");
        assertThat(getCell(model, 0, "LINE").getDisplay()).isEqualTo("50.00%");
    }

    @Test
    void shouldShowClassesIfThereAreSeveralClasses() {
        var file = createFile();
        addMethodsOfSoftwareMetrics(file);
        var method = new MethodNode("run", "");
        method.addValue(new Value(Metric.NCSS, 1));
        file.createClassNode("edu.hm.Inner").addChild(method);

        var model = createModel(file);

        assertThat(model.getColumns()).extracting(TableColumn::getHeaderLabel).contains(Messages.Column_Class());
        assertThat(getRow(model, 0)).containsEntry(MethodsTableModel.CLASS, "Inner");
        assertThat(getCell(model, 0, MethodsTableModel.LINE).getDisplay()).isEqualTo(MetricsTableModel.NO_VALUE);
        assertThat(getRow(model, 1)).containsEntry(MethodsTableModel.CLASS, "A");
    }

    @Test
    void shouldSkipMethodsWithoutMetrics() {
        var file = createFile();
        file.createClassNode("A").addChild(new MethodNode("empty", "", 1));

        assertThat(createModel(file).getRows()).isEmpty();
    }

    private MethodsTableModel createModel(final FileNode file) {
        return new MethodsTableModel(file, Locale.ENGLISH);
    }

    private FileNode createFile() {
        return new FileNode("A.java", "src/A.java");
    }

    private void addMethodsOfSoftwareMetrics(final FileNode file) {
        var first = new MethodNode("A", "", 10);
        first.addValue(new Value(Metric.CYCLOMATIC_COMPLEXITY, 2));
        var second = new MethodNode("A", "", 20);
        second.addValue(new Value(Metric.CYCLOMATIC_COMPLEXITY, 7));
        second.addValue(new Value(Metric.NCSS, 30));
        var classNode = file.findOrCreateClassNode("A");
        classNode.addChild(second);
        classNode.addChild(first);
    }

    private void addMethodOfCoverage(final FileNode file) {
        var method = new MethodNode("<init>", "()V", 11);
        method.addValue(
                new CoverageBuilder(Metric.LINE).withCovered(1).withMissed(1).build());
        method.addValue(
                new CoverageBuilder(Metric.BRANCH).withCovered(0).withMissed(0).build());
        method.addValue(new CoverageBuilder(Metric.INSTRUCTION)
                .withCovered(3)
                .withMissed(3)
                .build());
        method.addValue(new Value(Metric.CYCLOMATIC_COMPLEXITY, 1));
        file.findOrCreateClassNode("A").addChild(method);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> getRow(final MethodsTableModel model, final int index) {
        return (Map<String, Object>) model.getRows().get(index);
    }

    private DetailedCell<?> getCell(final MethodsTableModel model, final int row, final String column) {
        return (DetailedCell<?>) getRow(model, row).get(column);
    }
}
