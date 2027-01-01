package io.jenkins.plugins.metrics.view;

import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Metric.MetricValueType;
import io.jenkins.plugins.metrics.model.MetricsProvider;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * Groups the metrics of the aggregated tree for the views of the insights tab. Coverage metrics and software metrics
 * are grouped by their type, the metrics of files (e.g., warnings or commit statistics) are grouped by their provider.
 * The groups are used for the dialog to select the columns of the table and for the metric selection of the scatter
 * plot.
 *
 * @author Ullrich Hafner
 */
class MetricGroups {
    static final String COVERAGE_GROUP = "coverage";
    static final String SOFTWARE_METRICS_GROUP = "software-metrics";
    static final String PROVIDER_GROUP_PREFIX = "provider-";
    static final String OTHER_GROUP = "other";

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

    /** The metrics of methods that are visible by default. */
    static final Set<Metric> DEFAULT_METHOD_METRICS = EnumSet.of(
            Metric.LINE, Metric.BRANCH, Metric.MUTATION, Metric.LOC, Metric.CYCLOMATIC_COMPLEXITY, Metric.CRAP);

    static final Set<MetricValueType> SOFTWARE_METRICS =
            EnumSet.of(MetricValueType.METRIC, MetricValueType.METHOD_METRIC, MetricValueType.CLASS_METRIC);

    private final SortedSet<Metric> metrics;
    private final List<MetricsProvider> providers;
    private final Set<Metric> defaultMetrics;

    /**
     * Creates a new {@link MetricGroups} instance.
     *
     * @param metrics the metrics to group
     * @param providers the providers of the metrics
     */
    MetricGroups(final Set<Metric> metrics, final List<MetricsProvider> providers) {
        this(metrics, providers, DEFAULT_METRICS);
    }

    /**
     * Creates a new {@link MetricGroups} instance.
     *
     * @param metrics the metrics to group
     * @param providers the providers of the metrics
     * @param defaultMetrics the metrics that are visible by default
     */
    MetricGroups(final Set<Metric> metrics, final List<MetricsProvider> providers, final Set<Metric> defaultMetrics) {
        this.metrics = new TreeSet<>(metrics);
        this.providers = List.copyOf(providers);
        this.defaultMetrics = Set.copyOf(defaultMetrics);
    }

    /**
     * Returns the groups of the metrics. Empty groups are skipped.
     *
     * @return the groups of metrics
     */
    List<ColumnGroup> getGroups() {
        List<ColumnGroup> groups = new ArrayList<>();
        addGroup(
                groups,
                COVERAGE_GROUP,
                Messages.Group_Coverage(),
                metric -> metric.getType() == MetricValueType.COVERAGE);
        addGroup(
                groups,
                SOFTWARE_METRICS_GROUP,
                Messages.Group_SoftwareMetrics(),
                metric -> SOFTWARE_METRICS.contains(metric.getType()));
        for (MetricsProvider provider : providers) {
            addGroup(
                    groups,
                    PROVIDER_GROUP_PREFIX + provider.getId(),
                    provider.getDisplayName(),
                    metric -> isFileMetric(metric)
                            && provider.getProvidedMetrics().contains(metric));
        }
        addGroup(groups, OTHER_GROUP, Messages.Group_Other(), metric -> isFileMetric(metric) && hasNoProvider(metric));
        return groups;
    }

    private void addGroup(
            final List<ColumnGroup> groups,
            final String groupId,
            final String displayName,
            final Predicate<Metric> filter) {
        var options = metrics.stream()
                .filter(filter)
                .map(metric ->
                        new ColumnOption(metric.name(), metric.getDisplayName(), defaultMetrics.contains(metric)))
                .toList();
        if (!options.isEmpty()) {
            groups.add(new ColumnGroup(groupId, displayName, options));
        }
    }

    private boolean isFileMetric(final Metric metric) {
        return metric.getType() == MetricValueType.FILE_METRIC;
    }

    private boolean hasNoProvider(final Metric metric) {
        return providers.stream()
                .noneMatch(provider -> provider.getProvidedMetrics().contains(metric));
    }
}
