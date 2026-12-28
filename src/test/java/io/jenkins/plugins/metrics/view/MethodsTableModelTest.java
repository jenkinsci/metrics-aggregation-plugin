package io.jenkins.plugins.metrics.view;

import static org.assertj.core.api.Assertions.*;

import edu.hm.hafner.coverage.Coverage.CoverageBuilder;
import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.MethodNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Value;
import io.jenkins.plugins.datatables.DetailedCell;
import io.jenkins.plugins.datatables.TableColumn;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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
    void shouldShowCoverageAndCrapOfMethodsOfSoftwareMetrics() {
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
                        Messages.Column_Crap());
        assertThat(model.getRows()).hasSize(2);
        assertThat(getCell(model, 0, "LINE").getDisplay()).isEqualTo("50.00%");
        assertThat(getCell(model, 0, "CYCLOMATIC_COMPLEXITY").getDisplay()).isEqualTo("2");
        assertThat(getCell(model, 0, MethodsTableModel.CRAP).getDisplay()).isEqualTo("2.5"); // 2^2 * 0.5^3 + 2
        assertThat(getCell(model, 0, MethodsTableModel.CRAP).getSort()).isEqualTo(2.5);
        assertThat(getCell(model, 1, "LINE").getDisplay()).isEqualTo(MetricsTableModel.NO_VALUE);
        assertThat(getCell(model, 1, MethodsTableModel.CRAP).getDisplay()).isEqualTo(MetricsTableModel.NO_VALUE);
        assertThat(getCell(model, 1, MethodsTableModel.CRAP).getSort()).isEqualTo(-1.0);
    }

    @ParameterizedTest(name = "complexity {0} -> CRAP {1}")
    @CsvSource({"5, 30.0", "6, '<span class=\"jenkins-!-error-color\">42.0</span>'"})
    void shouldHighlightRiskyMethods(final int complexity, final String expectedCrap) {
        var file = createFile();
        var method = new MethodNode("run", "", 10);
        method.addValue(new Value(Metric.CYCLOMATIC_COMPLEXITY, complexity));
        var coverage = new MethodNode("run", "()V", 11);
        coverage.addValue(
                new CoverageBuilder(Metric.LINE).withCovered(0).withMissed(3).build());
        var classNode = file.findOrCreateClassNode("A");
        classNode.addChild(method);
        classNode.addChild(coverage);

        assertThat(getCell(createModel(file), 0, MethodsTableModel.CRAP).getDisplay())
                .isEqualTo(expectedCrap);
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
                        Metric.CYCLOMATIC_COMPLEXITY.getLabel());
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
