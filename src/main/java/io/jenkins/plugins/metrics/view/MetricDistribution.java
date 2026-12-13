package io.jenkins.plugins.metrics.view;

import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Metric.MetricTendency;
import edu.hm.hafner.coverage.Value;
import edu.hm.hafner.echarts.HistogramBuckets;
import java.util.List;
import java.util.Optional;

/**
 * The distribution of the values of a metric over all files. The histogram of the insights tab shows this distribution
 * as bars, the table of the files uses it to highlight the outliers: the files in the last bucket of the histogram.
 *
 * @author Ullrich Hafner
 */
final class MetricDistribution {
    /** The last bucket contains outliers only if it contains at most this share of the files. */
    static final double MAX_OUTLIER_SHARE = 0.1;
    /** The minimum number of buckets so that the last bucket contains outliers. */
    static final int MIN_OUTLIER_BUCKETS = 3;

    private final Metric metric;
    private final List<Value> values;

    /**
     * Creates the distribution of the values of the specified metric. Files that do not provide the metric are
     * ignored.
     *
     * @param files the files
     * @param metric the metric
     */
    MetricDistribution(final List<FileNode> files, final Metric metric) {
        this.metric = metric;
        this.values = files.stream()
                .map(file -> file.getValue(metric))
                .flatMap(Optional::stream)
                .filter(value -> Double.isFinite(value.asDouble()))
                .toList();
    }

    Metric getMetric() {
        return metric;
    }

    List<Value> getValues() {
        return values;
    }

    /**
     * Distributes the absolute values of the metric into the buckets of a histogram. The values are rounded down, so a
     * value {@code v} belongs to bucket {@code i} if {@code bounds[i] <= v < bounds[i + 1]}.
     *
     * @return the buckets
     */
    HistogramBuckets getBuckets() {
        return HistogramBuckets.distribute(values.stream()
                .map(value -> (long) Math.floor(value.asDouble()))
                .toList());
    }

    /**
     * Returns the threshold of the outliers of the metric: the lower bound of the last bucket of the histogram. Only
     * absolute metrics where smaller values are better have outliers. Additionally, the histogram needs at least
     * {@link #MIN_OUTLIER_BUCKETS} buckets, the last bucket must contain at most {@link #MAX_OUTLIER_SHARE} of the
     * files, and its lower bound must be positive.
     *
     * @return the threshold of the outliers, empty if the metric has no outliers
     */
    Optional<Double> getOutlierThreshold() {
        if (metric.getUnit().isPercentage() || metric.getTendency() != MetricTendency.SMALLER_IS_BETTER) {
            return Optional.empty();
        }
        var buckets = getBuckets();
        var counts = buckets.getCounts();
        if (counts.size() < MIN_OUTLIER_BUCKETS || counts.getLast() > values.size() * MAX_OUTLIER_SHARE) {
            return Optional.empty();
        }
        return Optional.of(buckets.getLowerBounds().getLast())
                .filter(bound -> bound > 0)
                .map(Long::doubleValue);
    }
}
