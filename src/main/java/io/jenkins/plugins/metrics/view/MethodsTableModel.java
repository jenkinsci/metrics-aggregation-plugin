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
import io.jenkins.plugins.datatables.TableModel;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Table model with the methods of a file and their metrics.
 *
 * <p>
 * If software metrics have been recorded for the methods, then the table shows these methods together with the coverage
 * of the corresponding methods of the coverage reports, see {@link MethodMatcher}. The CRAP score (change risk
 * anti-patterns) combines the cyclomatic complexity of the software metrics with the line coverage. If there are no
 * software metrics, then the methods of the coverage reports are shown.
 * </p>
 *
 * @author Ullrich Hafner
 */
class MethodsTableModel extends TableModel {
    static final String ID = "insights-methods";
    static final String METHOD = "method";
    static final String CLASS = "class";
    static final String LINE = "line";
    static final String CRAP = "crap";
    /** Methods with a higher CRAP score are highlighted, this is the threshold proposed by the authors of the metric. */
    static final double CRAP_THRESHOLD = 30;

    /** Coverage metrics that are not shown for the methods of the software metrics, they are similar to other metrics. */
    private static final Set<Metric> SKIPPED_COVERAGE = EnumSet.of(Metric.INSTRUCTION, Metric.TEST_STRENGTH);

    private static final double NO_VALUE_SORT = -1.0;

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
                    .map(method -> new MethodRow(method, getValues(method), OptionalDouble.empty()))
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
        return new MethodRow(method, values, computeCrap(values));
    }

    // CRAP = complexity^2 * (1 - coverage)^3 + complexity
    private OptionalDouble computeCrap(final Map<Metric, Value> values) {
        if (values.containsKey(Metric.CYCLOMATIC_COMPLEXITY)
                && values.get(Metric.LINE) instanceof Coverage lineCoverage) {
            var complexity = values.get(Metric.CYCLOMATIC_COMPLEXITY).asDouble();
            var missed = (double) lineCoverage.getMissed() / lineCoverage.getTotal();
            return OptionalDouble.of(complexity * complexity * Math.pow(missed, 3) + complexity);
        }
        return OptionalDouble.empty();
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

    private NavigableSet<Metric> getMetrics(final List<MethodRow> methods) {
        return methods.stream()
                .flatMap(method -> method.values().keySet().stream())
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private boolean hasCrap(final List<MethodRow> methods) {
        return methods.stream().anyMatch(method -> method.crap().isPresent());
    }

    private boolean hasSeveralClasses(final List<MethodRow> methods) {
        return methods.stream()
                        .map(row -> row.method().getParentName())
                        .distinct()
                        .count()
                > 1;
    }

    @Override
    public List<TableColumn> getColumns() {
        var methods = getMethods();
        List<TableColumn> columns = new ArrayList<>();
        columns.add(createTextColumn(Messages.Column_Method(), METHOD));
        columns.add(createNumberColumn(Messages.Column_Line(), LINE));
        if (hasSeveralClasses(methods)) {
            columns.add(createTextColumn(Messages.Column_Class(), CLASS));
        }
        for (Metric metric : getMetrics(methods)) {
            columns.add(createNumberColumn(metric.getLabel(), metric.name()));
        }
        if (hasCrap(methods)) {
            columns.add(createNumberColumn(Messages.Column_Crap(), CRAP));
        }
        return columns;
    }

    private TableColumn createTextColumn(final String label, final String key) {
        return new ColumnBuilder()
                .withHeaderLabel(label)
                .withDataPropertyKey(key)
                .build();
    }

    private TableColumn createNumberColumn(final String label, final String key) {
        return new ColumnBuilder()
                .withHeaderLabel(label)
                .withDataPropertyKey(key)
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

    private Map<String, Object> createRow(final MethodRow methodRow, final NavigableSet<Metric> metrics) {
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
        row.put(CRAP, createCrapCell(methodRow.crap()));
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

    private DetailedCell<Double> createCell(final Optional<Value> cellValue) {
        return cellValue
                .map(value -> new DetailedCell<>(value.asText(locale), value.asDouble()))
                .orElse(new DetailedCell<>(MetricsTableModel.NO_VALUE, NO_VALUE_SORT));
    }

    private DetailedCell<Double> createCrapCell(final OptionalDouble crap) {
        if (crap.isEmpty()) {
            return new DetailedCell<>(MetricsTableModel.NO_VALUE, NO_VALUE_SORT);
        }
        var score = crap.getAsDouble();
        var text = String.format(locale, "%.1f", score);
        if (score > CRAP_THRESHOLD) {
            text = "<span class=\"jenkins-!-error-color\">%s</span>".formatted(text);
        }
        return new DetailedCell<>(text, score);
    }

    /**
     * A method with the values of its metrics.
     *
     * @param method the method
     * @param values the values of the metrics, including the coverage of the corresponding methods of the coverage
     *         reports
     * @param crap the CRAP score, empty if the method has no cyclomatic complexity or no line coverage
     */
    record MethodRow(MethodNode method, Map<Metric, Value> values, OptionalDouble crap) {}
}
