package io.jenkins.plugins.metrics.providers;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import edu.hm.hafner.echarts.Build;
import edu.hm.hafner.echarts.BuildResult;
import edu.hm.hafner.echarts.ChartModelConfiguration;
import edu.hm.hafner.echarts.line.LineSeries;
import hudson.tasks.test.AbstractTestResultAction;
import hudson.tasks.test.TestResult;
import io.jenkins.plugins.echarts.JenkinsPalette;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests the class {@link JUnitTrendChart}.
 *
 * @author Ullrich Hafner
 */
class JUnitTrendChartTest {
    private static final ChartModelConfiguration PER_DAY =
            ChartModelConfiguration.fromJson("{\"buildAsDomain\": \"false\"}");

    @Test
    void shouldCreateTrendOfTestResults() {
        var model = new JUnitTrendChart()
                .createTestResults(
                        List.of(createResult(2, createAction(10, 0, 1)), createResult(1, createAction(6, 2, 3))),
                        new ChartModelConfiguration());

        assertThat(model.getDomainAxisLabels()).containsExactly("#1", "#2");
        assertThat(model.getBuildNumbers()).containsExactly(1, 2);
        assertThat(model.getSeries()).hasSize(3);
        assertSeries(model.getSeries().get(0), "Passed", JenkinsPalette.GREEN, 1.0, 9.0);
        assertSeries(model.getSeries().get(1), "Skipped", JenkinsPalette.GREY, 3.0, 1.0);
        assertSeries(model.getSeries().get(2), "Failed", JenkinsPalette.RED, 2.0, 0.0);
    }

    @Test
    void shouldShowWholeNumbersForAveragePerDay() {
        var model = new JUnitTrendChart()
                .createTestResults(
                        List.of(createResult(2, createAction(10, 1, 0)), createResult(1, createAction(11, 2, 0))),
                        PER_DAY);

        assertThat(model.getDomainAxisLabels()).hasSize(1);
        assertSeries(model.getSeries().get(0), "Passed", JenkinsPalette.GREEN, 9.0);
        assertSeries(model.getSeries().get(1), "Skipped", JenkinsPalette.GREY, 0.0);
        assertSeries(model.getSeries().get(2), "Failed", JenkinsPalette.RED, 2.0);
    }

    @Test
    void shouldCreateTrendOfDuration() {
        var model = new JUnitTrendChart()
                .createDuration(
                        List.of(createResult(2, createAction(3f)), createResult(1, createAction(12.7f))),
                        new ChartModelConfiguration());

        assertThat(model.getDomainAxisLabels()).containsExactly("#1", "#2");
        assertThat(model.getSeries()).hasSize(1);
        assertSeries(model.getSeries().get(0), "Seconds", JenkinsPalette.GREEN, 12.0, 3.0);
    }

    @Test
    void shouldSkipBuildsWithoutDuration() {
        var model = new JUnitTrendChart()
                .createDuration(
                        List.of(createResult(2, createAction(3f)), createResult(1, createAction(10, 1, 0))),
                        new ChartModelConfiguration());

        assertThat(model.getDomainAxisLabels()).containsExactly("#2");
        assertSeries(model.getSeries().get(0), "Seconds", JenkinsPalette.GREEN, 3.0);
    }

    @Test
    void shouldCreateEmptyChartsForEmptyHistory() {
        var chart = new JUnitTrendChart();

        assertThat(chart.createTestResults(List.of(), new ChartModelConfiguration())
                        .getSeries())
                .isEmpty();
        assertThat(chart.createDuration(List.of(), new ChartModelConfiguration())
                        .getSeries())
                .isEmpty();
    }

    private void assertSeries(
            final LineSeries series, final String name, final JenkinsPalette color, final Double... values) {
        assertThat(series.getName()).isEqualTo(name);
        assertThat(series.getItemStyle().getColor()).isEqualTo(color.normal());
        assertThat(series.getStack()).isEqualTo("stacked");
        assertThat(series.getAreaStyle()).isNotNull();
        assertThat(series.getData()).containsExactly(values);
    }

    private BuildResult<AbstractTestResultAction<?>> createResult(
            final int buildNumber, final AbstractTestResultAction<?> action) {
        return new BuildResult<>(new Build(buildNumber, "#" + buildNumber, 1_000_000), action);
    }

    private AbstractTestResultAction<?> createAction(final int total, final int failed, final int skipped) {
        AbstractTestResultAction<?> action = mock(AbstractTestResultAction.class);
        when(action.getTotalCount()).thenReturn(total);
        when(action.getFailCount()).thenReturn(failed);
        when(action.getSkipCount()).thenReturn(skipped);
        return action;
    }

    private AbstractTestResultAction<?> createAction(final float duration) {
        var testResult = mock(TestResult.class);
        when(testResult.getDuration()).thenReturn(duration);
        AbstractTestResultAction<?> action = mock(AbstractTestResultAction.class);
        doReturn(testResult).when(action).getResult();
        return action;
    }
}
