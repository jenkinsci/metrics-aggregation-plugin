package io.jenkins.plugins.metrics.view;

import edu.hm.hafner.coverage.Coverage;
import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.MetricAggregation;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.coverage.Rate;
import edu.hm.hafner.coverage.Value;
import hudson.model.ModelObject;
import hudson.model.Run;
import io.jenkins.plugins.metrics.model.MetricsProvider;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.kohsuke.stapler.bind.JavaScriptMethod;
import tools.jackson.databind.ObjectMapper;

/**
 * Server side model that provides the data for the scatter plot of the insights tab (URL {@code insights/scatter}).
 * The plot shows one point per file: the X and Y coordinates are the values of two metrics that can be freely selected
 * on the client side (see {@code scatter-model.js}). This makes it easy to spot outliers, e.g., files with a high
 * complexity and many warnings or commits. The chart itself is created in the browser, this model only delivers the
 * values of all metrics for all files. The values of the files can be aggregated in different ways, e.g., the maximum
 * cyclomatic complexity of all methods of a file rather than the total complexity of the file.
 *
 * @author Ullrich Hafner
 */
public class ScatterModel implements ModelObject {
    static final String URL = "scatter";

    private final MetricsRunTab tab;
    private final Node tree;
    private final List<MetricsProvider> providers;

    /**
     * Creates a new {@link ScatterModel}.
     *
     * @param tab the insights tab that owns this model
     * @param tree the aggregated tree of metrics
     * @param providers the providers of the metrics
     */
    ScatterModel(final MetricsRunTab tab, final Node tree, final List<MetricsProvider> providers) {
        this.tab = tab;
        this.tree = tree;
        this.providers = List.copyOf(providers);
    }

    @Override
    public String getDisplayName() {
        return Messages.Scatter_displayName();
    }

    public Run<?, ?> getObject() {
        return tab.getRun();
    }

    public MetricsRunTab getTab() {
        return tab;
    }

    /**
     * Returns the aggregations that can be used to compute the value of a file for the axes, mapped to their
     * localized names.
     *
     * @return the aggregations
     */
    public Map<String, String> getAggregations() {
        var aggregations = new LinkedHashMap<String, String>();
        aggregations.put(MetricAggregation.OVERALL.name(), Messages.Aggregation_Overall());
        aggregations.put(MetricAggregation.MAXIMUM.name(), Messages.Aggregation_Maximum());
        aggregations.put(MetricAggregation.MINIMUM.name(), Messages.Aggregation_Minimum());
        return aggregations;
    }

    /**
     * Returns all metrics that can be selected for the axes of the scatter plot: all non-container metrics that have a
     * value for at least one file.
     *
     * @return the available metrics
     */
    public List<Metric> getMetrics() {
        var files = tree.getAllFileNodes();
        var metrics = EnumSet.noneOf(Metric.class);
        files.forEach(file -> metrics.addAll(file.getMetrics()));
        metrics.removeIf(Metric::isContainer);
        return List.copyOf(metrics);
    }

    /**
     * Returns the values of all selectable metrics for all files, as JSON. The data is column-oriented: for every
     * metric, the values are stored by the index of the file. Files that do not provide the metric have no entry. The
     * value of each file is computed using the specified aggregation: e.g., the maximum of a method metric is the
     * largest value of all methods of the file. Metrics that are stored for files (e.g., coverage or warnings) provide
     * the same values for all aggregations.
     *
     * @param aggregation the aggregation that is used to compute the value of each file (OVERALL, MAXIMUM, MINIMUM)
     * @return the values of all metrics (converted to a JSON string)
     */
    @JavaScriptMethod
    public String getScatterData(final String aggregation) {
        var files = tree.getAllFileNodes();
        var metricAggregation = MetricAggregation.fromString(aggregation);
        var metrics = getMetrics();
        var groups = new MetricGroups(EnumSet.copyOf(metrics), providers)
                .getGroups().stream()
                        .map(group -> new ScatterGroup(
                                group.getId(),
                                group.getDisplayName(),
                                group.getColumns().stream()
                                        .map(ColumnOption::getName)
                                        .toList()))
                        .toList();
        var values = metrics.stream()
                .map(metric -> new ScatterMetric(
                        metric.name(),
                        getDisplayName(metric, metricAggregation),
                        isPercentage(metric) ? "%" : "",
                        getValues(files, metric, metricAggregation)))
                .toList();
        var data = new ScatterData(
                files.stream().map(FileNode::getName).toList(),
                files.stream().map(FileNode::getRelativePath).toList(),
                files.stream()
                        .map(FileNode::getRelativePath)
                        .map(FileModel::createId)
                        .toList(),
                groups,
                values);
        return new ObjectMapper().writeValueAsString(data);
    }

    private String getDisplayName(final Metric metric, final MetricAggregation aggregation) {
        if (aggregation == MetricAggregation.OVERALL || !isAggregated(metric)) {
            return metric.getDisplayName();
        }
        return "%s (%s)".formatted(metric.getDisplayName(), getAggregations().get(aggregation.name()));
    }

    private boolean isAggregated(final Metric metric) {
        return MetricGroups.SOFTWARE_METRICS.contains(metric.getType());
    }

    private static boolean isPercentage(final Metric metric) {
        return metric.getUnit().isPercentage();
    }

    private Map<Integer, Double> getValues(
            final List<FileNode> files, final Metric metric, final MetricAggregation aggregation) {
        var values = new LinkedHashMap<Integer, Double>();
        for (int index = 0; index < files.size(); index++) {
            var fileIndex = index;
            getValue(files.get(index), metric, aggregation).ifPresent(value -> values.put(fileIndex, value));
        }
        return values;
    }

    private Optional<Double> getValue(final FileNode file, final Metric metric, final MetricAggregation aggregation) {
        return file.getValue(metric, aggregation)
                .map(ScatterModel::asDisplayValue)
                .filter(Double::isFinite)
                .map(number -> BigDecimal.valueOf(number)
                        .setScale(2, RoundingMode.HALF_UP)
                        .doubleValue());
    }

    /**
     * Returns the value as a plain number. Percentages that are stored as a fraction in the interval [0, 1] (e.g.,
     * class cohesion) are scaled to [0, 100], coverage and {@link Rate} values are already provided in that interval.
     *
     * @param value the value to convert
     * @return the value as a number
     */
    static double asDisplayValue(final Value value) {
        if (isFraction(value)) {
            return value.asDouble() * 100;
        }
        return value.asDouble();
    }

    /**
     * Returns whether the specified value is a percentage that is stored as a fraction in the interval [0, 1].
     *
     * @param value the value to check
     * @return {@code true} if the value is a fraction, {@code false} otherwise
     */
    static boolean isFraction(final Value value) {
        return isPercentage(value.getMetric()) && !(value instanceof Coverage || value instanceof Rate);
    }

    /**
     * The values of all metrics for all files.
     *
     * @param names the file names
     * @param paths the relative paths of the files
     * @param ids the IDs of the files, see {@link FileModel#createId(String)}
     * @param groups the groups of the metrics, used to structure the selection of the metrics
     * @param metrics the metric values
     */
    public record ScatterData(
            List<String> names,
            List<String> paths,
            List<String> ids,
            List<ScatterGroup> groups,
            List<ScatterMetric> metrics) {}

    /**
     * A group of metrics.
     *
     * @param id the ID of the group
     * @param name the display name of the group
     * @param metrics the IDs of the metrics of the group
     */
    public record ScatterGroup(String id, String name, List<String> metrics) {}

    /**
     * The values of one metric: one value per file.
     *
     * @param id the ID of the metric
     * @param name the display name of the metric
     * @param unit the unit that is appended to each value
     * @param values the values by the index of the file, files that do not provide the metric have no entry
     */
    public record ScatterMetric(String id, String name, String unit, Map<Integer, Double> values) {}
}
