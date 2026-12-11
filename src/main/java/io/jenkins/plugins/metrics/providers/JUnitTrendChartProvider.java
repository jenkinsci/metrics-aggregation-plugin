package io.jenkins.plugins.metrics.providers;

import hudson.model.Run;
import hudson.tasks.test.AbstractTestResultAction;
import hudson.tasks.test.TestResultActionIterable;
import hudson.tasks.test.TestResultTrendChart;
import io.jenkins.plugins.metrics.model.TrendChartDefinition;
import io.jenkins.plugins.metrics.model.TrendChartProvider;
import java.util.List;
import java.util.Optional;
import org.jenkinsci.plugins.variant.OptionalExtension;

/**
 * Provides the trend chart of the JUnit plugin: the number of passed, skipped, and failed tests. The chart is the same
 * chart as the test result trend of the JUnit plugin on the page of the job.
 *
 * @author Ullrich Hafner
 */
@OptionalExtension(requirePlugins = "junit", ordinal = 0)
public class JUnitTrendChartProvider extends TrendChartProvider {
    static final String CHART_ID = "tests";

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
        return Optional.ofNullable(run.getAction(AbstractTestResultAction.class)).map(this::createChart).stream()
                .toList();
    }

    private TrendChartDefinition createChart(final AbstractTestResultAction<?> action) {
        var chart = new TrendChartDefinition(
                CHART_ID,
                Messages.JUnit_testResults(),
                configuration ->
                        new TestResultTrendChart().create(new TestResultActionIterable(action), configuration));
        return Optional.ofNullable(action.getUrlName()).map(chart::withUrl).orElse(chart);
    }
}
