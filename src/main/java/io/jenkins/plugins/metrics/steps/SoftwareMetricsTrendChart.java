package io.jenkins.plugins.metrics.steps;

import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Value;
import edu.hm.hafner.echarts.BuildResult;
import edu.hm.hafner.echarts.ChartModelConfiguration;
import edu.hm.hafner.echarts.line.LineSeries;
import edu.hm.hafner.echarts.line.LineSeries.FilledMode;
import edu.hm.hafner.echarts.line.LineSeries.StackedMode;
import edu.hm.hafner.echarts.line.LinesChartModel;
import edu.hm.hafner.echarts.line.SeriesBuilder;
import io.jenkins.plugins.echarts.JenkinsPalette;
import java.util.HashMap;
import java.util.Map;

/**
 * Creates a trend chart for a software metric: the chart shows the value of the whole project for each build.
 *
 * @author Ullrich Hafner
 */
class SoftwareMetricsTrendChart {
    private final Metric metric;

    SoftwareMetricsTrendChart(final Metric metric) {
        this.metric = metric;
    }

    /**
     * Creates the chart for the specified results.
     *
     * @param results
     *         the software metrics of the builds, the newest build first
     * @param configuration
     *         the chart configuration to be used
     * @return the chart model, ready to be serialized to JSON
     */
    LinesChartModel create(
            final Iterable<? extends BuildResult<MetricsBuildAction>> results,
            final ChartModelConfiguration configuration) {
        var dataSet = new ProjectValueSeriesBuilder(metric).createDataSet(configuration, results);

        var model = new LinesChartModel(dataSet);
        var series = new LineSeries(
                metric.getDisplayName(),
                JenkinsPalette.BLUE.normal(),
                StackedMode.SEPARATE_LINES,
                FilledMode.LINES,
                dataSet.getSeries(metric.name()));
        model.addSeries(series);
        return model;
    }

    /**
     * Extracts the value of the project for the metric of the chart.
     */
    private static final class ProjectValueSeriesBuilder extends SeriesBuilder<MetricsBuildAction> {
        private final Metric metric;

        ProjectValueSeriesBuilder(final Metric metric) {
            super();

            this.metric = metric;
        }

        @Override
        protected Map<String, Double> computeSeries(final MetricsBuildAction current) {
            Map<String, Double> series = new HashMap<>(); // must be mutable, see SeriesBuilder
            current.getProjectValue(metric).map(Value::asDouble).ifPresent(value -> series.put(metric.name(), value));
            return series;
        }
    }
}
