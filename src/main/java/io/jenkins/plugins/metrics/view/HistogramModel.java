package io.jenkins.plugins.metrics.view;

import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.coverage.Value;
import edu.hm.hafner.echarts.HistogramBuckets;
import hudson.model.ModelObject;
import hudson.model.Run;
import io.jenkins.plugins.metrics.model.MetricsProvider;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.kohsuke.stapler.bind.JavaScriptMethod;
import tools.jackson.databind.ObjectMapper;

/**
 * Server side model that provides the data for the histogram of the insights tab (URL {@code insights/histogram}).
 * The histogram shows the distribution of the values of a metric over all files: each bar counts the files whose
 * value is in the range of the bar. The metric can be selected on the client side (see {@code histogram-model.js}).
 * Percentages are distributed into the fixed buckets 0–9%, 10–19%, ..., 90–99%, and 100%. The absolute values of all
 * other metrics are distributed into the buckets that are computed by {@link HistogramBuckets}: at most 10 buckets
 * with nice widths, using logarithmic buckets for skewed distributions. Files that do not provide a metric are
 * ignored.
 *
 * <p>
 * For each bucket, the lower bound is provided in the same scale as the values of the table of the files. This makes it
 * possible to show the files of a bucket in the table when a bar is clicked (using an expression filter).
 * </p>
 *
 * @author Ullrich Hafner
 */
public class HistogramModel implements ModelObject {
    static final String URL = "histogram";

    private static final int PERCENTAGE_BUCKET_WIDTH = 10;
    private static final int PERCENTAGE_BUCKETS = 11;
    private static final int PERCENT = 100;

    private final MetricsRunTab tab;
    private final Node tree;
    private final List<MetricsProvider> providers;

    /**
     * Creates a new {@link HistogramModel}.
     *
     * @param tab the insights tab that owns this model
     * @param tree the aggregated tree of metrics
     * @param providers the providers of the metrics
     */
    HistogramModel(final MetricsRunTab tab, final Node tree, final List<MetricsProvider> providers) {
        this.tab = tab;
        this.tree = tree;
        this.providers = List.copyOf(providers);
    }

    @Override
    public String getDisplayName() {
        return Messages.Histogram_displayName();
    }

    public Run<?, ?> getObject() {
        return tab.getRun();
    }

    public MetricsRunTab getTab() {
        return tab;
    }

    /**
     * Returns all metrics that can be selected for the histogram: all non-container metrics that have a value for at
     * least one file.
     *
     * @return the available metrics
     */
    public List<Metric> getMetrics() {
        var metrics = EnumSet.noneOf(Metric.class);
        tree.getAllFileNodes().forEach(file -> metrics.addAll(file.getMetrics()));
        metrics.removeIf(Metric::isContainer);
        return List.copyOf(metrics);
    }

    /**
     * Returns the distribution of the values of all metrics over all files, as JSON.
     *
     * @return the histograms of all metrics (converted to a JSON string)
     */
    @JavaScriptMethod
    public String getHistogramData() {
        var files = tree.getAllFileNodes();
        var metrics = getMetrics();
        var available = EnumSet.noneOf(Metric.class);
        available.addAll(metrics);
        var groups = new MetricGroups(available, providers)
                .getGroups().stream()
                        .map(group -> new HistogramGroup(
                                group.getId(),
                                group.getDisplayName(),
                                group.getColumns().stream()
                                        .map(ColumnOption::getName)
                                        .toList()))
                        .toList();
        var histograms = metrics.stream()
                .map(metric -> createHistogram(files, metric))
                .filter(histogram -> !histogram.counts().isEmpty())
                .toList();
        return new ObjectMapper().writeValueAsString(new HistogramData(groups, histograms));
    }

    private HistogramMetric createHistogram(final List<FileNode> files, final Metric metric) {
        var values = files.stream()
                .map(file -> file.getValue(metric))
                .flatMap(Optional::stream)
                .filter(value -> Double.isFinite(value.asDouble()))
                .toList();
        if (metric.getUnit().isPercentage()) {
            return createPercentageHistogram(metric, values);
        }
        var buckets = HistogramBuckets.distribute(values.stream()
                .map(value -> (long) Math.floor(value.asDouble()))
                .toList());
        return new HistogramMetric(
                metric.name(),
                metric.getDisplayName(),
                "",
                buckets.getLabels(),
                buckets.getCounts(),
                buckets.getLowerBounds().stream().map(Long::doubleValue).toList());
    }

    private HistogramMetric createPercentageHistogram(final Metric metric, final List<Value> values) {
        var counts = new int[PERCENTAGE_BUCKETS];
        values.forEach(value -> counts[getPercentageBucket(ScatterModel.asDisplayValue(value))]++);

        // the values of fractions are shown as percentages, but the table uses the fraction as value
        var isFraction = values.stream().anyMatch(ScatterModel::isFraction);
        var bounds = IntStream.range(0, PERCENTAGE_BUCKETS)
                .mapToObj(bucket -> toTableScale(bucket * PERCENTAGE_BUCKET_WIDTH, isFraction))
                .toList();
        return new HistogramMetric(
                metric.name(),
                metric.getDisplayName(),
                "%",
                createPercentageLabels(),
                IntStream.of(counts).boxed().toList(),
                bounds);
    }

    private static double toTableScale(final int percentage, final boolean isFraction) {
        if (isFraction) {
            return BigDecimal.valueOf(percentage).movePointLeft(2).doubleValue();
        }
        return percentage;
    }

    /**
     * Returns the bucket of the specified percentage: the buckets 0 to 9 contain the values of 0–9%, ..., 90–99%, the
     * last bucket contains the value 100%.
     *
     * @param percentage the percentage in the interval [0, 100]
     * @return the bucket
     */
    static int getPercentageBucket(final double percentage) {
        if (percentage >= PERCENT) {
            return PERCENTAGE_BUCKETS - 1;
        }
        return Math.max(0, Math.min(PERCENTAGE_BUCKETS - 2, (int) Math.floor(percentage) / PERCENTAGE_BUCKET_WIDTH));
    }

    private static List<String> createPercentageLabels() {
        var labels = new ArrayList<String>();
        for (int bucket = 0; bucket < PERCENTAGE_BUCKETS - 1; bucket++) {
            var lower = bucket * PERCENTAGE_BUCKET_WIDTH;
            labels.add(lower + "–" + (lower + PERCENTAGE_BUCKET_WIDTH - 1) + "%");
        }
        labels.add(PERCENT + "%");
        return labels;
    }

    /**
     * The histograms of all metrics.
     *
     * @param groups the groups of the metrics, used to structure the selection of the metrics
     * @param metrics the histograms of the metrics
     */
    public record HistogramData(List<HistogramGroup> groups, List<HistogramMetric> metrics) {}

    /**
     * A group of metrics.
     *
     * @param id the ID of the group
     * @param name the display name of the group
     * @param metrics the IDs of the metrics of the group
     */
    public record HistogramGroup(String id, String name, List<String> metrics) {}

    /**
     * The histogram of one metric.
     *
     * @param id the ID of the metric
     * @param name the display name of the metric
     * @param unit the unit of the values
     * @param labels the labels of the buckets
     * @param counts the number of files in each bucket
     * @param bounds the inclusive lower bound of each bucket, in the scale of the values of the table of the files: a
     *         file belongs to bucket {@code i} if {@code bounds[i] <= value < bounds[i + 1]}
     */
    public record HistogramMetric(
            String id, String name, String unit, List<String> labels, List<Integer> counts, List<Double> bounds) {}
}
