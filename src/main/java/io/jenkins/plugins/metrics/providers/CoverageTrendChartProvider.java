package io.jenkins.plugins.metrics.providers;

import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.MetricAggregation;
import edu.hm.hafner.coverage.Value;
import hudson.model.Run;
import io.jenkins.plugins.coverage.metrics.charts.CoverageTrendChart;
import io.jenkins.plugins.coverage.metrics.charts.MetricsTrendChart;
import io.jenkins.plugins.coverage.metrics.model.Baseline;
import io.jenkins.plugins.coverage.metrics.model.CoverageStatistics;
import io.jenkins.plugins.coverage.metrics.steps.CoverageBuildAction;
import io.jenkins.plugins.echarts.GenericBuildActionIterator.BuildActionIterable;
import io.jenkins.plugins.metrics.model.TileSize;
import io.jenkins.plugins.metrics.model.TrendChartDefinition;
import io.jenkins.plugins.metrics.model.TrendChartProvider;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.jenkinsci.plugins.variant.OptionalExtension;

/**
 * Provides the trend charts of the coverage plugin. For each coverage result of a build, there is a chart with all
 * coverage metrics (and other percentages, e.g., the test success rate) and a small chart for each absolute metric
 * (e.g., the lines of code or the complexity).
 *
 * @author Ullrich Hafner
 */
@OptionalExtension(requirePlugins = "coverage", ordinal = -10)
public class CoverageTrendChartProvider extends TrendChartProvider {
    /** Absolute metrics that are not shown, same as in the trend charts of the coverage plugin. */
    private static final Set<Metric> IGNORED_METRICS = EnumSet.of(
            Metric.ACCESS_TO_FOREIGN_DATA,
            Metric.WEIGHED_METHOD_COUNT,
            Metric.NUMBER_OF_ACCESSORS,
            Metric.WEIGHT_OF_CLASS,
            Metric.FAN_OUT);
    /** Absolute metrics that are shown by default. */
    private static final Set<Metric> VISIBLE_METRICS =
            EnumSet.of(Metric.LOC, Metric.CYCLOMATIC_COMPLEXITY, Metric.TESTS);

    @Override
    public String getId() {
        return CoverageMetricsProvider.ID;
    }

    @Override
    public String getDisplayName() {
        return Messages.Coverage_displayName();
    }

    @Override
    public List<TrendChartDefinition> createCharts(final Run<?, ?> run) {
        List<TrendChartDefinition> charts = new ArrayList<>();
        for (CoverageBuildAction action : run.getActions(CoverageBuildAction.class)) {
            charts.addAll(createCharts(action));
        }
        return charts;
    }

    private List<TrendChartDefinition> createCharts(final CoverageBuildAction action) {
        var metrics = action.getAllValues(Baseline.PROJECT).stream()
                .map(Value::getMetric)
                .filter(metric -> !metric.isContainer())
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(Metric.class)));
        var urlName = action.getUrlName();
        var history = createHistory(action);

        List<TrendChartDefinition> charts = new ArrayList<>();
        var percentages = metrics.stream()
                .filter(CoverageTrendChartProvider::isPercentage)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(Metric.class)));
        if (percentages.stream().anyMatch(Metric::isCoverage)) {
            charts.add(new TrendChartDefinition(
                            urlName,
                            action.getDisplayName(),
                            configuration -> new CoverageTrendChart(
                                            percentages, false, true, MetricAggregation.getDefault())
                                    .create(history, configuration))
                    .withSize(TileSize.WIDE)
                    .withUrl(urlName));
        }
        metrics.stream()
                .filter(metric -> !isPercentage(metric))
                .filter(metric -> !IGNORED_METRICS.contains(metric))
                .map(metric -> createMetricChart(action, metric, history))
                .forEach(charts::add);
        return charts;
    }

    private TrendChartDefinition createMetricChart(
            final CoverageBuildAction action,
            final Metric metric,
            final BuildActionIterable<CoverageBuildAction, CoverageStatistics> history) {
        var chart = new TrendChartDefinition(
                        action.getUrlName() + "." + metric.name(),
                        metric.getDisplayName(),
                        configuration -> new MetricsTrendChart(
                                        Set.of(metric), true, true, MetricAggregation.getDefault())
                                .create(history, configuration))
                .withUrl(action.getUrlName());
        if (VISIBLE_METRICS.contains(metric)) {
            return chart;
        }
        return chart.hiddenByDefault();
    }

    private static boolean isPercentage(final Metric metric) {
        return metric.getUnit().isPercentage();
    }

    private BuildActionIterable<CoverageBuildAction, CoverageStatistics> createHistory(
            final CoverageBuildAction action) {
        return new BuildActionIterable<>(
                CoverageBuildAction.class,
                Optional.of(action),
                other -> action.getUrlName().equals(other.getUrlName()),
                CoverageBuildAction::getStatistics);
    }
}
