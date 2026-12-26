package io.jenkins.plugins.metrics.steps;

import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Value;
import edu.hm.hafner.echarts.BuildResult;
import hudson.Extension;
import hudson.model.Run;
import io.jenkins.plugins.echarts.BuildActionIterator;
import io.jenkins.plugins.metrics.model.TrendChartDefinition;
import io.jenkins.plugins.metrics.model.TrendChartProvider;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Provides the trend charts of the software metrics that have been recorded with the step {@code recordMetrics}: for
 * each metric of the project, a chart shows the value of the whole project for each build. The lines of code and the
 * cyclomatic complexity are shown by default, the other charts can be added to the dashboard by the user.
 *
 * @author Ullrich Hafner
 */
@Extension
public class SoftwareMetricsTrendChartProvider extends TrendChartProvider {
    private static final Set<Metric> VISIBLE_METRICS = EnumSet.of(Metric.LOC, Metric.CYCLOMATIC_COMPLEXITY);
    private static final String INSIGHTS_URL = "insights";

    @Override
    public String getId() {
        return SoftwareMetricsProvider.ID;
    }

    @Override
    public String getDisplayName() {
        return Messages.Provider_Name();
    }

    @Override
    public List<TrendChartDefinition> createCharts(final Run<?, ?> run) {
        var action = run.getAction(MetricsBuildAction.class);
        if (action == null) {
            return List.of();
        }

        var history = createHistory(action);
        if (!hasMultipleResults(history)) {
            return List.of();
        }

        return action.getProjectValues().stream()
                .map(Value::getMetric)
                .filter(SoftwareMetricsProvider.METRICS::contains)
                .sorted()
                .map(metric -> createChart(metric, history))
                .toList();
    }

    private TrendChartDefinition createChart(
            final Metric metric, final Iterable<? extends BuildResult<MetricsBuildAction>> history) {
        var chart = new TrendChartDefinition(
                        metric.name(),
                        metric.getDisplayName(),
                        configuration -> new SoftwareMetricsTrendChart(metric).create(history, configuration))
                .withUrl(INSIGHTS_URL);
        if (VISIBLE_METRICS.contains(metric)) {
            return chart;
        }
        return chart.hiddenByDefault();
    }

    private Iterable<? extends BuildResult<MetricsBuildAction>> createHistory(final MetricsBuildAction action) {
        return () -> new BuildActionIterator<>(MetricsBuildAction.class, Optional.of(action));
    }
}
