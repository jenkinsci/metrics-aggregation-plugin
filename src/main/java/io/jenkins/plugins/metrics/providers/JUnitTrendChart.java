package io.jenkins.plugins.metrics.providers;

import edu.hm.hafner.echarts.BuildResult;
import edu.hm.hafner.echarts.ChartModelConfiguration;
import edu.hm.hafner.echarts.line.LineSeries;
import edu.hm.hafner.echarts.line.LineSeries.FilledMode;
import edu.hm.hafner.echarts.line.LineSeries.StackedMode;
import edu.hm.hafner.echarts.line.LinesChartModel;
import edu.hm.hafner.echarts.line.LinesDataSet;
import edu.hm.hafner.echarts.line.SeriesBuilder;
import hudson.tasks.test.AbstractTestResultAction;
import hudson.tasks.test.TestObject;
import io.jenkins.plugins.echarts.JenkinsPalette;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Creates the trend charts for the results of the JUnit plugin. The charts look the same as the charts of the JUnit
 * plugin, but they do not use the chart classes of that plugin: the types of these classes depend on the version of the
 * JUnit plugin.
 *
 * @author Ullrich Hafner
 */
class JUnitTrendChart {
    private static final String PASSED = "Passed";
    private static final String SKIPPED = "Skipped";
    private static final String FAILED = "Failed";
    private static final String SECONDS = "Seconds";

    /**
     * Creates the chart with the number of passed, skipped, and failed tests.
     *
     * @param results
     *         the test results of the builds, the newest build first
     * @param configuration
     *         the chart configuration to be used
     * @return the chart model, ready to be serialized to JSON
     */
    LinesChartModel createTestResults(
            final Iterable<? extends BuildResult<AbstractTestResultAction<?>>> results,
            final ChartModelConfiguration configuration) {
        var dataSet = createDataSet(results, configuration, this::countTests);

        var model = new LinesChartModel(dataSet);
        addSeries(model, dataSet, PASSED, JenkinsPalette.GREEN);
        addSeries(model, dataSet, SKIPPED, JenkinsPalette.GREY);
        addSeries(model, dataSet, FAILED, JenkinsPalette.RED);
        return model;
    }

    /**
     * Creates the chart with the duration of the tests in seconds. Results without a duration are skipped.
     *
     * @param results
     *         the test results of the builds, the newest build first
     * @param configuration
     *         the chart configuration to be used
     * @return the chart model, ready to be serialized to JSON
     */
    LinesChartModel createDuration(
            final Iterable<? extends BuildResult<AbstractTestResultAction<?>>> results,
            final ChartModelConfiguration configuration) {
        var dataSet = createDataSet(results, configuration, this::getDuration);

        var model = new LinesChartModel(dataSet);
        addSeries(model, dataSet, SECONDS, JenkinsPalette.GREEN);
        return model;
    }

    private LinesDataSet createDataSet(
            final Iterable<? extends BuildResult<AbstractTestResultAction<?>>> results,
            final ChartModelConfiguration configuration,
            final Function<AbstractTestResultAction<?>, Map<String, Double>> values) {
        var dataSet = new TestResultSeriesBuilder(values).createDataSet(configuration, results);
        dataSet.setDecimals(0); // show whole numbers only, even if the values are averaged per day
        return dataSet;
    }

    private void addSeries(
            final LinesChartModel model, final LinesDataSet dataSet, final String name, final JenkinsPalette color) {
        if (dataSet.containsSeries(name)) { // there are no series if the history is empty
            model.addSeries(new LineSeries(
                    name, color.normal(), StackedMode.STACKED, FilledMode.FILLED, dataSet.getSeries(name)));
        }
    }

    private Map<String, Double> countTests(final AbstractTestResultAction<?> action) {
        double failed = action.getFailCount();
        double skipped = action.getSkipCount();
        return Map.of(PASSED, action.getTotalCount() - failed - skipped, SKIPPED, skipped, FAILED, failed);
    }

    private Map<String, Double> getDuration(final AbstractTestResultAction<?> action) {
        if (action.getResult() instanceof TestObject testObject) {
            return Map.of(SECONDS, Math.floor(testObject.getDuration()));
        }
        return Map.of();
    }

    /**
     * Extracts the values of a chart from the test results of a build.
     */
    private static final class TestResultSeriesBuilder extends SeriesBuilder<AbstractTestResultAction<?>> {
        private final Function<AbstractTestResultAction<?>, Map<String, Double>> values;

        TestResultSeriesBuilder(final Function<AbstractTestResultAction<?>, Map<String, Double>> values) {
            super();

            this.values = values;
        }

        @Override
        protected Map<String, Double> computeSeries(final AbstractTestResultAction<?> current) {
            return new HashMap<>(values.apply(current)); // must be mutable, see SeriesBuilder
        }
    }
}
