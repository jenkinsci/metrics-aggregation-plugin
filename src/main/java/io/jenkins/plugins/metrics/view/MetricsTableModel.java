package io.jenkins.plugins.metrics.view;

import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Node;
import io.jenkins.plugins.datatables.DetailedCell;
import io.jenkins.plugins.datatables.TableColumn;
import io.jenkins.plugins.datatables.TableColumn.ColumnBuilder;
import io.jenkins.plugins.datatables.TableColumn.ColumnCss;
import io.jenkins.plugins.datatables.TableColumn.ColumnType;
import io.jenkins.plugins.datatables.TableModel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableSet;
import org.apache.commons.lang3.StringUtils;

/**
 * Table model that shows the aggregated metrics of all files: one row for each file and one column for each metric.
 *
 * @author Ullrich Hafner
 */
public class MetricsTableModel extends TableModel {
    static final String FILE_NAME = "fileName";
    static final String FOLDER = "folder";
    static final String NO_VALUE = "-";

    private static final String SLASH = "/";
    private static final double NO_VALUE_SORT = -1.0;

    private final String id;
    private final Node tree;
    private final Locale locale;

    /**
     * Creates a new {@link MetricsTableModel}.
     *
     * @param id the ID of the table
     * @param tree the aggregated tree of metrics
     * @param locale the locale to format the values
     */
    public MetricsTableModel(final String id, final Node tree, final Locale locale) {
        super();

        this.id = id;
        this.tree = tree;
        this.locale = locale;
    }

    @Override
    public String getId() {
        return id;
    }

    /**
     * Returns the metrics that are shown as columns in this table.
     *
     * @return the metrics of the files in the tree
     */
    public NavigableSet<Metric> getMetrics() {
        var metrics = tree.getMetrics();
        metrics.removeIf(Metric::isContainer);
        return metrics;
    }

    @Override
    public List<TableColumn> getColumns() {
        List<TableColumn> columns = new ArrayList<>();
        columns.add(new ColumnBuilder()
                .withHeaderLabel(Messages.Column_File())
                .withDataPropertyKey(FILE_NAME)
                .withResponsivePriority(1)
                .build());
        columns.add(new ColumnBuilder()
                .withHeaderLabel(Messages.Column_Folder())
                .withDataPropertyKey(FOLDER)
                .withResponsivePriority(10)
                .build());
        for (Metric metric : getMetrics()) {
            columns.add(new ColumnBuilder()
                    .withHeaderLabel(metric.getDisplayName())
                    .withDataPropertyKey(metric.name())
                    .withDetailedCell()
                    .withType(ColumnType.NUMBER)
                    .withHeaderClass(ColumnCss.NUMBER)
                    .build());
        }
        return columns;
    }

    @Override
    public List<Object> getRows() {
        var metrics = getMetrics();
        return tree.getAllFileNodes().stream()
                .map(file -> createRow(file, metrics))
                .map(Object.class::cast)
                .toList();
    }

    private Map<String, Object> createRow(final FileNode file, final NavigableSet<Metric> metrics) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put(FILE_NAME, file.getName());
        row.put(FOLDER, getFolder(file.getRelativePath()));
        for (Metric metric : metrics) {
            row.put(metric.name(), createCell(file, metric));
        }
        return row;
    }

    private DetailedCell<Double> createCell(final FileNode file, final Metric metric) {
        return file.getValue(metric)
                .map(value -> new DetailedCell<>(value.asText(locale), value.asDouble()))
                .orElse(new DetailedCell<>(NO_VALUE, NO_VALUE_SORT));
    }

    private String getFolder(final String path) {
        if (path.contains(SLASH)) {
            return StringUtils.substringBeforeLast(path, SLASH);
        }
        return NO_VALUE;
    }
}
