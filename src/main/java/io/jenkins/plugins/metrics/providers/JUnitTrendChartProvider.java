package io.jenkins.plugins.metrics.providers;

import hudson.model.Run;
import hudson.tasks.test.AbstractTestResultAction;
import hudson.tasks.test.TestResultActionIterable;
import io.jenkins.plugins.metrics.model.TrendChartDefinition;
import io.jenkins.plugins.metrics.model.TrendChartProvider;
import java.util.List;
import java.util.Optional;
import org.jenkinsci.plugins.variant.OptionalExtension;

/**
 * Provides the trend charts of the JUnit plugin: the number of passed, skipped, and failed tests (the same chart as the
 * test result trend of the JUnit plugin on the page of the job) and the duration of the tests (the same chart as in the
 * history of the test results). Only the chart of the test results is shown by default.
 *
 * @author Ullrich Hafner
 */
@OptionalExtension(requirePlugins = "junit", ordinal = 0)
public class JUnitTrendChartProvider extends TrendChartProvider {
    static final String CHART_ID = "tests";
    static final String DURATION_ID = "duration";

    @Override
    public String getId() {
        return JUnitMetricsProvider.ID;
    }

    @Override
    public String getDisplayName() {
        return Messages.JUnit_displayName();
    }

    @Override
    public List<TrendChartDefinition> createCharts(final Run<?, ?> run) {
        return Optional.ofNullable(run.getAction(AbstractTestResultAction.class))
                .filter(action -> hasMultipleResults(new TestResultActionIterable(action)))
                .map(this::createCharts)
                .orElse(List.of());
    }

    private List<TrendChartDefinition> createCharts(final AbstractTestResultAction<?> action) {
        var history = new TestResultActionIterable(action);
        var chart = new JUnitTrendChart();
        var results = new TrendChartDefinition(
                CHART_ID,
                Messages.JUnit_testResults(),
                configuration -> chart.createTestResults(history, configuration));
        var duration = new TrendChartDefinition(
                        DURATION_ID,
                        Messages.JUnit_testDuration(),
                        configuration -> chart.createDuration(history, configuration))
                .hiddenByDefault();
        return List.of(withUrl(results, action), withUrl(duration, action));
    }

    private TrendChartDefinition withUrl(final TrendChartDefinition chart, final AbstractTestResultAction<?> action) {
        return Optional.ofNullable(action.getUrlName()).map(chart::withUrl).orElse(chart);
    }
}
