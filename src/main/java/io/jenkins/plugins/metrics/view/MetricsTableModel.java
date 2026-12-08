package io.jenkins.plugins.metrics.view;

import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Node;
import io.jenkins.plugins.datatables.DetailedCell;
import io.jenkins.plugins.datatables.TableColumn;
import io.jenkins.plugins.datatables.TableColumn.ColumnBuilder;
import io.jenkins.plugins.datatables.TableColumn.ColumnCss;
import io.jenkins.plugins.datatables.TableColumn.ColumnType;
import io.jenkins.plugins.datatables.TableConfiguration;
import io.jenkins.plugins.datatables.TableModel;
import io.jenkins.plugins.metrics.model.MetricsProvider;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;

/**
 * Table model that shows the aggregated metrics of all files: one row for each file and one column for each metric.
 * The user can select the visible columns: either by selecting a group of columns (the default metrics, the metrics
 * of a provider, or all metrics) or by toggling individual columns. The selection is stored in the browser and shared
 * by all builds.
 *
 * @author Ullrich Hafner
 */
public class MetricsTableModel extends TableModel {
    static final String FILE_NAME = "fileName";
    static final String FOLDER = "folder";
    static final String NO_VALUE = "-";

    /** CSS class of the columns that are always visible. */
    static final String ALWAYS_VISIBLE = "always-visible";
    /** CSS class of the columns that are visible in all groups of columns, but can be hidden by the user. */
    static final String COMMON_COLUMN = "metrics-common";
    /** CSS class of the columns that are visible by default. */
    static final String DEFAULT_COLUMN = "metrics-default";
    /** Prefix of the CSS class that marks the columns of a provider, followed by the ID of the provider. */
    static final String PROVIDER_PREFIX = "metrics-provider-";
    /** The key to store the state of the table in the browser. */
    static final String STATE_KEY = "metrics-aggregation-files";

    /** The metrics that are visible by default, all other metrics need to be selected by the user. */
    static final Set<Metric> DEFAULT_METRICS = EnumSet.of(
            Metric.LINE,
            Metric.BRANCH,
            Metric.MUTATION,
            Metric.LOC,
            Metric.CYCLOMATIC_COMPLEXITY,
            Metric.WARNINGS,
            Metric.ERRORS,
            Metric.AUTHORS,
            Metric.COMMITS,
            Metric.CODE_CHURN);

    private static final String SLASH = "/";
    private static final double NO_VALUE_SORT = -1.0;

    private final String id;
    private final Node tree;
    private final List<MetricsProvider> providers;
    private final Locale locale;

    /**
     * Creates a new {@link MetricsTableModel}.
     *
     * @param id the ID of the table
     * @param tree the aggregated tree of metrics
     * @param providers the providers of the metrics
     * @param locale the locale to format the values
     */
    public MetricsTableModel(
            final String id, final Node tree, final List<MetricsProvider> providers, final Locale locale) {
        super();

        this.id = id;
        this.tree = tree;
        this.providers = List.copyOf(providers);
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

    /**
     * Returns the providers that report at least one of the metrics of this table. Each of these providers defines a
     * group of columns that can be selected by the user.
     *
     * @return the providers of the metrics in this table
     */
    public List<MetricsProvider> getProviders() {
        var metrics = getMetrics();
        return providers.stream()
                .filter(provider -> provider.getProvidedMetrics().stream().anyMatch(metrics::contains))
                .toList();
    }

    @Override
    public TableConfiguration getTableConfiguration() {
        return new TableConfiguration()
                .columnVisibility(":not(." + ALWAYS_VISIBLE + ")")
                .stateSave(STATE_KEY);
    }

    @Override
    public List<TableColumn> getColumns() {
        List<TableColumn> columns = new ArrayList<>();
        columns.add(new ColumnBuilder()
                .withHeaderLabel(Messages.Column_File())
                .withDataPropertyKey(FILE_NAME)
                .withName(FILE_NAME)
                .withClassName(ALWAYS_VISIBLE)
                .build());
        columns.add(new ColumnBuilder()
                .withHeaderLabel(Messages.Column_Folder())
                .withDataPropertyKey(FOLDER)
                .withName(FOLDER)
                .withClassName(COMMON_COLUMN)
                .build());
        for (Metric metric : getMetrics()) {
            columns.add(createMetricColumn(metric));
        }
        return columns;
    }

    private TableColumn createMetricColumn(final Metric metric) {
        var builder = new ColumnBuilder()
                .withHeaderLabel(metric.getDisplayName())
                .withDataPropertyKey(metric.name())
                .withName(metric.name())
                .withDetailedCell()
                .withType(ColumnType.NUMBER)
                .withHeaderClass(ColumnCss.NUMBER)
                .withVisible(DEFAULT_METRICS.contains(metric));
        findProvider(metric).ifPresent(provider -> builder.withClassName(PROVIDER_PREFIX + provider.getId()));
        if (DEFAULT_METRICS.contains(metric)) {
            builder.withClassName(DEFAULT_COLUMN);
        }
        return builder.build();
    }

    private Optional<MetricsProvider> findProvider(final Metric metric) {
        return providers.stream()
                .filter(provider -> provider.getProvidedMetrics().contains(metric))
                .findFirst();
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
