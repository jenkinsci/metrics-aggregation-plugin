package io.jenkins.plugins.metrics.view;

import edu.hm.hafner.coverage.Coverage;
import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.MethodNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Metric.MetricValueType;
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
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.TreeSet;
import org.apache.commons.lang3.Strings;

/**
 * Table model with the methods of a file and their metrics.
 *
 * <p>
 * The parsers of the software metrics and of the coverage reports use different names, signatures, and lines for the same
 * method, so a method might be part of the file twice. Therefore, the table shows the methods that have been reported
 * without coverage (i.e., the methods of the software metrics). Only if there are no such methods, then the methods of
 * the coverage reports are shown.
 * </p>
 *
 * @author Ullrich Hafner
 */
class MethodsTableModel extends TableModel {
    static final String ID = "insights-methods";
    static final String METHOD = "method";
    static final String CLASS = "class";
    static final String LINE = "line";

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
    List<MethodNode> getMethods() {
        var methods = file.getAllMethodNodes().stream()
                .filter(method -> !getMetrics(method).isEmpty())
                .sorted(Comparator.comparingInt(MethodNode::getLineNumber).thenComparing(MethodNode::getMethodName))
                .toList();
        var withoutCoverage =
                methods.stream().filter(method -> !hasCoverage(method)).toList();
        return withoutCoverage.isEmpty() ? methods : withoutCoverage;
    }

    private boolean hasCoverage(final MethodNode method) {
        return getMetrics(method).stream().anyMatch(metric -> metric.getType() == MetricValueType.COVERAGE);
    }

    private NavigableSet<Metric> getMetrics(final MethodNode method) {
        var metrics = new TreeSet<Metric>();
        for (Metric metric : method.getMetrics()) {
            if (!metric.isContainer() && getValue(method, metric).isPresent()) {
                metrics.add(metric);
            }
        }
        return metrics;
    }

    // A coverage without items has no meaningful value, e.g., the branch coverage of a method without branches
    private Optional<Value> getValue(final MethodNode method, final Metric metric) {
        return method.getValue(metric).filter(value -> !(value instanceof Coverage coverage) || coverage.isSet());
    }

    private NavigableSet<Metric> getMetrics(final List<MethodNode> methods) {
        var metrics = new TreeSet<Metric>(EnumSet.noneOf(Metric.class));
        methods.forEach(method -> metrics.addAll(getMetrics(method)));
        return metrics;
    }

    private boolean hasSeveralClasses(final List<MethodNode> methods) {
        return methods.stream().map(MethodNode::getParentName).distinct().count() > 1;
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

    private Map<String, Object> createRow(final MethodNode method, final NavigableSet<Metric> metrics) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put(METHOD, Util.escape(getName(method)));
        row.put(LINE, createLineCell(method));
        row.put(CLASS, Util.escape(getClassName(method)));
        for (Metric metric : metrics) {
            row.put(metric.name(), createCell(method, metric));
        }
        return row;
    }

    // The parser of the software metrics appends the line to the name, so that overloaded methods have unique names
    private String getName(final MethodNode method) {
        return Strings.CS.removeEnd(method.getMethodName(), "#" + method.getLineNumber());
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

    private DetailedCell<Double> createCell(final MethodNode method, final Metric metric) {
        return getValue(method, metric)
                .map(value -> new DetailedCell<>(value.asText(locale), value.asDouble()))
                .orElse(new DetailedCell<>(MetricsTableModel.NO_VALUE, NO_VALUE_SORT));
    }
}
