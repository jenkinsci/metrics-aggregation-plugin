package io.jenkins.plugins.metrics.view;

import edu.hm.hafner.coverage.Coverage;
import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.MethodNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Value;
import hudson.Util;
import io.jenkins.plugins.datatables.DetailedCell;
import io.jenkins.plugins.datatables.TableColumn;
import io.jenkins.plugins.datatables.TableColumn.ColumnBuilder;
import io.jenkins.plugins.datatables.TableColumn.ColumnCss;
import io.jenkins.plugins.datatables.TableColumn.ColumnType;
import io.jenkins.plugins.datatables.TableConfiguration;
import io.jenkins.plugins.datatables.TableModel;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Table model with the methods of a file and their metrics.
 *
 * <p>
 * If software metrics have been recorded for the methods, then the table shows these methods together with the coverage
 * of the corresponding methods of the coverage reports, see {@link MethodMatcher}. If there are no software metrics, then
 * the methods of the coverage reports are shown.
 * </p>
 *
 * <p>
 * The user can select the visible columns in the same dialog as in the table of files. The selection is stored in the
 * browser and shared by all files and builds.
 * </p>
 *
 * @author Ullrich Hafner
 */
public class MethodsTableModel extends TableModel {
    static final String ID = "insights-methods";
    static final String METHOD = "method";
    static final String CLASS = "class";
    static final String LINE = "line";

    /** The key to store the state of the table in the browser. */
    static final String STATE_KEY = "metrics-aggregation-methods";

    /** Coverage metrics that are not shown for the methods of the software metrics, they are similar to other metrics. */
    private static final Set<Metric> SKIPPED_COVERAGE = Set.of(Metric.INSTRUCTION, Metric.TEST_STRENGTH);

    /** If there is not enough space, then the columns with the largest numbers are hidden first. */
    private static final int CRAP_PRIORITY = 5;

    private static final int DEFAULT_METRIC_PRIORITY = 10;

    private static final int CLASS_PRIORITY = 50;
    private static final int METRIC_PRIORITY = 100;

    private static final double NO_VALUE_SORT = -1.0;
    /** Methods with a higher CRAP score are considered as risky by the authors of this metric. */
    private static final double CRAP_THRESHOLD = 30;

    private final FileNode file;
    private final Locale locale;

    /**
     * Creates a new {@link MethodsTableModel}.
     *
     * @param file the file with the methods
     * @param locale the locale to format the values
     */
    MethodsTableModel(final FileNode file, final Locale locale) {
        super();

        this.file = file;
        this.locale = locale;
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public TableConfiguration getTableConfiguration() {
        return new TableConfiguration().responsive().stateSave(STATE_KEY);
    }

    /**
     * Returns the methods to show, sorted by their line.
     *
     * @return the methods
     */
    List<MethodRow> getMethods() {
        var methods = file.getAllMethodNodes().stream()
                .filter(method -> !getValues(method).isEmpty())
                .sorted(Comparator.comparingInt(MethodNode::getLineNumber).thenComparing(MethodNode::getMethodName))
                .collect(Collectors.partitioningBy(this::hasCoverage));
        var coverageMethods = methods.get(true);
        var softwareMethods = methods.get(false);
        if (softwareMethods.isEmpty()) {
            return coverageMethods.stream()
                    .map(method -> new MethodRow(method, getValues(method)))
                    .toList();
        }

        var matcher = new MethodMatcher(softwareMethods, coverageMethods);
        return softwareMethods.stream()
                .map(method -> createMethodWithCoverage(method, matcher))
                .toList();
    }

    private MethodRow createMethodWithCoverage(final MethodNode method, final MethodMatcher matcher) {
        var values = getValues(method);
        for (Metric metric : matcher.getCoverageMetrics(method)) {
            if (!SKIPPED_COVERAGE.contains(metric)) {
                matcher.getCoverage(method, metric).ifPresent(coverage -> values.put(metric, coverage));
            }
        }
        matcher.getCrap(method).ifPresent(crap -> values.put(Metric.CRAP, crap));
        return new MethodRow(method, values);
    }

    private boolean hasCoverage(final MethodNode method) {
        return getValues(method).keySet().stream().anyMatch(Metric::isCoverage);
    }

    // A coverage without items has no meaningful value, e.g., the branch coverage of a method without branches
    private Map<Metric, Value> getValues(final MethodNode method) {
        Map<Metric, Value> values = new EnumMap<>(Metric.class);
        for (Metric metric : method.getMetrics()) {
            if (!metric.isContainer()) {
                method.getValue(metric)
                        .filter(value -> !(value instanceof Coverage coverage) || coverage.isSet())
                        .ifPresent(value -> values.put(metric, value));
            }
        }
        return values;
    }

    private Set<Metric> getMetrics(final List<MethodRow> methods) {
        return methods.stream()
                .flatMap(method -> method.values().keySet().stream())
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private boolean hasSeveralClasses(final List<MethodRow> methods) {
        return methods.stream()
                        .map(row -> row.method().getParentName())
                        .distinct()
                        .count()
                > 1;
    }

    /**
     * Returns the groups of columns that can be shown or hidden by the user. The method name is always visible, so it
     * is not part of these groups.
     *
     * @return the groups of columns, empty groups are skipped
     */
    public List<ColumnGroup> getColumnGroups() {
        var methods = getMethods();
        List<ColumnOption> methodColumns = new ArrayList<>();
        methodColumns.add(new ColumnOption(LINE, Messages.Column_Line(), true));
        if (hasSeveralClasses(methods)) {
            methodColumns.add(new ColumnOption(CLASS, Messages.Column_Class(), true));
        }
        List<ColumnGroup> groups = new ArrayList<>();
        groups.add(new ColumnGroup("method", Messages.Group_Method(), methodColumns));
        groups.addAll(
                new MetricGroups(getMetrics(methods), List.of(), MetricGroups.DEFAULT_METHOD_METRICS).getGroups());
        return groups;
    }

    @Override
    public List<TableColumn> getColumns() {
        var methods = getMethods();
        List<TableColumn> columns = new ArrayList<>();
        columns.add(createTextColumn(Messages.Column_Method(), METHOD, 1));
        columns.add(createNumberColumn(Messages.Column_Line(), LINE, 2, true));
        if (hasSeveralClasses(methods)) {
            columns.add(createTextColumn(Messages.Column_Class(), CLASS, CLASS_PRIORITY));
        }
        for (Metric metric : getMetrics(methods)) {
            columns.add(createNumberColumn(
                    metric.getLabel(),
                    metric.name(),
                    getPriority(metric),
                    MetricGroups.DEFAULT_METHOD_METRICS.contains(metric)));
        }
        return columns;
    }

    private int getPriority(final Metric metric) {
        if (metric == Metric.CRAP) {
            return CRAP_PRIORITY;
        }
        return MetricGroups.DEFAULT_METHOD_METRICS.contains(metric) ? DEFAULT_METRIC_PRIORITY : METRIC_PRIORITY;
    }

    private TableColumn createTextColumn(final String label, final String key, final int priority) {
        return new ColumnBuilder()
                .withHeaderLabel(label)
                .withDataPropertyKey(key)
                .withName(key)
                .withResponsivePriority(priority)
                .build();
    }

    private TableColumn createNumberColumn(
            final String label, final String key, final int priority, final boolean isVisible) {
        return new ColumnBuilder()
                .withHeaderLabel(label)
                .withDataPropertyKey(key)
                .withName(key)
                .withResponsivePriority(priority)
                .withVisible(isVisible)
                .withDetailedCell()
                .withType(ColumnType.NUMBER)
                .withHeaderClass(ColumnCss.NUMBER)
                .build();
    }

    @Override
    public List<Object> getRows() {
        var methods = getMethods();
        var metrics = getMetrics(methods);
        return methods.stream()
                .map(method -> createRow(method, metrics))
                .map(Object.class::cast)
                .toList();
    }

    private Map<String, Object> createRow(final MethodRow methodRow, final Set<Metric> metrics) {
        var method = methodRow.method();
        Map<String, Object> row = new LinkedHashMap<>();
        row.put(METHOD, Util.escape(method.getMethodName()));
        row.put(LINE, createLineCell(method));
        row.put(CLASS, Util.escape(getClassName(method)));
        for (Metric metric : metrics) {
            row.put(
                    metric.name(),
                    createCell(Optional.ofNullable(methodRow.values().get(metric))));
        }
        return row;
    }

    // All classes of a file are in the same package
    private String getClassName(final MethodNode method) {
        var name = method.getParentName();
        return name.substring(name.lastIndexOf('.') + 1);
    }

    private DetailedCell<Integer> createLineCell(final MethodNode method) {
        int line = method.getLineNumber();
        if (method.hasValidLineNumber()) {
            return new DetailedCell<>("<a href=\"#L%d\">%d</a>".formatted(line, line), line);
        }
        return new DetailedCell<>(MetricsTableModel.NO_VALUE, 0);
    }

    private String formatValue(final Value value) {
        var text = value.asText(locale);
        if (value.getMetric() == Metric.CRAP && value.asDouble() > CRAP_THRESHOLD) {
            return "<span class=\"jenkins-!-error-color\">%s</span>".formatted(text);
        }
        return text;
    }

    private DetailedCell<Double> createCell(final Optional<Value> cellValue) {
        return cellValue
                .map(value -> new DetailedCell<>(formatValue(value), value.asDouble()))
                .orElse(new DetailedCell<>(MetricsTableModel.NO_VALUE, NO_VALUE_SORT));
    }

    /**
     * A method with the values of its metrics.
     *
     * @param method the method
     * @param values the values of the metrics, including the coverage of the corresponding methods of the coverage
     *         reports
     */
    record MethodRow(MethodNode method, Map<Metric, Value> values) {}
}
