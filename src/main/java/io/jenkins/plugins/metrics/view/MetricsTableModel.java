package io.jenkins.plugins.metrics.view;

import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Metric.MetricValueType;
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
import java.util.function.Predicate;
import org.apache.commons.lang3.StringUtils;

/**
 * Table model that shows the aggregated metrics of all files: one row for each file and one column for each metric.
 * The user can select the visible columns in a dialog that shows the columns in groups (see
 * {@link #getColumnGroups()}). The selection is stored in the browser and shared by all builds.
 *
 * @author Ullrich Hafner
 */
public class MetricsTableModel extends TableModel {
    static final String FILE_NAME = "fileName";
    static final String FOLDER = "folder";
    static final String NO_VALUE = "-";

    /** Property of a row that marks source files, i.e. files with coverage or software metrics. */
    static final String SOURCE_FILE = "sourceFile";
    /** Property of a row that marks files with warnings of static analysis tools. */
    static final String WITH_WARNINGS = "withWarnings";

    static final String ALL_FILES_FILTER = "all";
    static final String SOURCE_FILES_FILTER = "source";
    static final String WARNINGS_FILTER = "warnings";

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

    private static final Set<MetricValueType> SOFTWARE_METRICS =
            EnumSet.of(MetricValueType.METRIC, MetricValueType.METHOD_METRIC, MetricValueType.CLASS_METRIC);
    private static final Set<Metric> WARNING_METRICS =
            EnumSet.of(Metric.WARNINGS, Metric.ERRORS, Metric.BUGS, Metric.DUPLICATIONS, Metric.VULNERABILITIES);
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
     * Returns the providers that report at least one of the metrics of this table.
     *
     * @return the providers of the metrics in this table
     */
    public List<MetricsProvider> getProviders() {
        var metrics = getMetrics();
        return providers.stream()
                .filter(provider -> provider.getProvidedMetrics().stream().anyMatch(metrics::contains))
                .toList();
    }

    /**
     * Returns the groups of columns that can be shown or hidden by the user. The file name is always visible, so it is
     * not part of these groups. Coverage metrics and software metrics are grouped by their type, the metrics of files
     * (e.g., warnings or commit statistics) are grouped by their provider.
     *
     * @return the groups of columns, empty groups are skipped
     */
    public List<ColumnGroup> getColumnGroups() {
        var metrics = getMetrics();

        List<ColumnGroup> groups = new ArrayList<>();
        addGroup(
                groups,
                "file",
                Messages.Group_File(),
                List.of(new ColumnOption(FOLDER, Messages.Column_Folder(), true)));
        addGroup(
                groups,
                "coverage",
                Messages.Group_Coverage(),
                createOptions(metrics, metric -> metric.getType() == MetricValueType.COVERAGE));
        addGroup(
                groups,
                "software-metrics",
                Messages.Group_SoftwareMetrics(),
                createOptions(metrics, metric -> SOFTWARE_METRICS.contains(metric.getType())));
        for (MetricsProvider provider : providers) {
            addGroup(
                    groups,
                    "provider-" + provider.getId(),
                    provider.getDisplayName(),
                    createOptions(
                            metrics,
                            metric -> isFileMetric(metric)
                                    && provider.getProvidedMetrics().contains(metric)));
        }
        addGroup(
                groups,
                "other",
                Messages.Group_Other(),
                createOptions(metrics, metric -> isFileMetric(metric) && hasNoProvider(metric)));
        return groups;
    }

    private void addGroup(
            final List<ColumnGroup> groups,
            final String groupId,
            final String displayName,
            final List<ColumnOption> options) {
        if (!options.isEmpty()) {
            groups.add(new ColumnGroup(groupId, displayName, options));
        }
    }

    private List<ColumnOption> createOptions(final NavigableSet<Metric> metrics, final Predicate<Metric> filter) {
        return metrics.stream()
                .filter(filter)
                .map(metric ->
                        new ColumnOption(metric.name(), metric.getDisplayName(), DEFAULT_METRICS.contains(metric)))
                .toList();
    }

    private boolean isFileMetric(final Metric metric) {
        return metric.getType() == MetricValueType.FILE_METRIC;
    }

    private boolean hasNoProvider(final Metric metric) {
        return providers.stream()
                .noneMatch(provider -> provider.getProvidedMetrics().contains(metric));
    }

    /**
     * Returns the filters for the files of this table: all files, the source files (files with coverage or software
     * metrics), and the files with warnings.
     *
     * @return the filters, including the number of matching files
     */
    public List<FileFilter> getFileFilters() {
        var files = tree.getAllFileNodes();
        return List.of(
                new FileFilter(ALL_FILES_FILTER, Messages.Filter_AllFiles(), files.size()),
                new FileFilter(
                        SOURCE_FILES_FILTER,
                        Messages.Filter_SourceFiles(),
                        files.stream().filter(this::isSourceFile).count()),
                new FileFilter(
                        WARNINGS_FILTER,
                        Messages.Filter_FilesWithWarnings(),
                        files.stream().filter(this::hasWarnings).count()));
    }

    /**
     * Returns the ID of the filter that is selected by default: the source files if there are any, otherwise all
     * files.
     *
     * @return the ID of the default filter
     */
    public String getDefaultFileFilter() {
        if (tree.getAllFileNodes().stream().anyMatch(this::isSourceFile)) {
            return SOURCE_FILES_FILTER;
        }
        return ALL_FILES_FILTER;
    }

    private boolean isSourceFile(final FileNode file) {
        return file.getMetrics().stream()
                .anyMatch(metric ->
                        metric.getType() == MetricValueType.COVERAGE || SOFTWARE_METRICS.contains(metric.getType()));
    }

    private boolean hasWarnings(final FileNode file) {
        return WARNING_METRICS.stream()
                .map(file::getValue)
                .flatMap(Optional::stream)
                .anyMatch(value -> value.asDouble() > 0);
    }

    @Override
    public TableConfiguration getTableConfiguration() {
        return new TableConfiguration().stateSave(STATE_KEY).optimalPageLength();
    }

    @Override
    public List<TableColumn> getColumns() {
        List<TableColumn> columns = new ArrayList<>();
        columns.add(new ColumnBuilder()
                .withHeaderLabel(Messages.Column_File())
                .withDataPropertyKey(FILE_NAME)
                .withName(FILE_NAME)
                .build());
        columns.add(new ColumnBuilder()
                .withHeaderLabel(Messages.Column_Folder())
                .withDataPropertyKey(FOLDER)
                .withName(FOLDER)
                .build());
        for (Metric metric : getMetrics()) {
            columns.add(new ColumnBuilder()
                    .withHeaderLabel(metric.getDisplayName())
                    .withDataPropertyKey(metric.name())
                    .withName(metric.name())
                    .withDetailedCell()
                    .withType(ColumnType.NUMBER)
                    .withHeaderClass(ColumnCss.NUMBER)
                    .withVisible(DEFAULT_METRICS.contains(metric))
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
        row.put(SOURCE_FILE, isSourceFile(file));
        row.put(WITH_WARNINGS, hasWarnings(file));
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
