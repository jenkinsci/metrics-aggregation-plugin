package io.jenkins.plugins.metrics.view;

import static org.assertj.core.api.Assertions.*;

import edu.hm.hafner.coverage.Coverage.CoverageBuilder;
import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.coverage.Value;
import edu.hm.hafner.util.TreeString;
import io.jenkins.plugins.datatables.DetailedCell;
import io.jenkins.plugins.datatables.TableColumn;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Tests the class {@link MetricsTableModel}.
 *
 * @author Ullrich Hafner
 */
class MetricsTableModelTest {
    private static final String ID = "metrics-files";

    @Test
    void shouldCreateColumnsForAllMetrics() {
        var model = new MetricsTableModel(ID, createTree(), Locale.ENGLISH);

        assertThat(model.getId()).isEqualTo(ID);
        assertThat(model.getMetrics()).containsExactly(Metric.LINE, Metric.LOC, Metric.WARNINGS);
        assertThat(model.getColumns())
                .extracting(TableColumn::getHeaderLabel)
                .containsExactly(
                        Messages.Column_File(),
                        Messages.Column_Folder(),
                        Metric.LINE.getDisplayName(),
                        Metric.LOC.getDisplayName(),
                        Metric.WARNINGS.getDisplayName());
    }

    @Test
    void shouldCreateRowForEachFile() {
        var model = new MetricsTableModel(ID, createTree(), Locale.ENGLISH);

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
        var method = root.createPackageNode("src.main.java")
                .createFileNode("A.java", TreeString.valueOf("src/main/java/A.java"))
                .createClassNode("A")
                .createMethodNode("method", "()V");
        method.addValue(new CoverageBuilder()
                .withMetric(Metric.LINE)
                .withCovered(8)
                .withMissed(2)
                .build());

        var file = new FileNode("B.java", "B.java");
        file.addValue(new Value(Metric.WARNINGS, 3));
        root.createPackageNode("-").addChild(file);
        return root;
    }
}
