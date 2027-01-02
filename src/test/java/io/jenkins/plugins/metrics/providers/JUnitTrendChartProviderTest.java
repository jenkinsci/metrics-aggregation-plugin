package io.jenkins.plugins.metrics.providers;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import edu.hm.hafner.echarts.ChartModelConfiguration;
import hudson.model.Run;
import hudson.tasks.test.AbstractTestResultAction;
import hudson.tasks.test.TestResult;
import io.jenkins.plugins.metrics.model.TileSize;
import org.junit.jupiter.api.Test;

/**
 * Tests the class {@link JUnitTrendChartProvider}.
 *
 * @author Ullrich Hafner
 */
class JUnitTrendChartProviderTest {
    @Test
    void shouldUseIdAndNameOfTests() {
        var provider = new JUnitTrendChartProvider();

        assertThat(provider.getId()).isEqualTo(JUnitMetricsProvider.ID);
        assertThat(provider.getDisplayName()).isEqualTo(Messages.JUnit_displayName());
    }

    @Test
    void shouldHaveNoChartsWithoutResults() {
        assertThat(new JUnitTrendChartProvider().createCharts(mock(Run.class))).isEmpty();
    }

    @Test
    void shouldHaveNoChartsForResultsOfSingleBuild() {
        var action = createAction();
        var run = createRun(action);
        doReturn(null).when(action).getPreviousResult(any(), anyBoolean());

        assertThat(new JUnitTrendChartProvider().createCharts(run)).isEmpty();
    }

    @Test
    void shouldCreateChartsOfTestResultsAndDuration() {
        var charts = new JUnitTrendChartProvider().createCharts(createRun(createAction()));

        assertThat(charts).hasSize(2);
        assertThat(charts.get(0)).satisfies(chart -> {
            assertThat(chart.getId()).isEqualTo("tests");
            assertThat(chart.getDisplayName()).isEqualTo(Messages.JUnit_testResults());
            assertThat(chart.getDefaultSize()).isEqualTo(TileSize.SMALL);
            assertThat(chart.isVisibleByDefault()).isTrue();
            assertThat(chart.getUrl()).contains("testReport");
        });
        assertThat(charts.get(1)).satisfies(chart -> {
            assertThat(chart.getId()).isEqualTo("duration");
            assertThat(chart.getDisplayName()).isEqualTo(Messages.JUnit_testDuration());
            assertThat(chart.getDefaultSize()).isEqualTo(TileSize.SMALL);
            assertThat(chart.isVisibleByDefault()).isFalse();
            assertThat(chart.getUrl()).contains("testReport");
        });
    }

    @Test
    void shouldCreateModelOfDuration() {
        var action = createAction();
        var testResult = mock(TestResult.class);
        when(testResult.getDuration()).thenReturn(42.5f);
        when(testResult.getPassCount()).thenReturn(3);
        doReturn(testResult).when(action).getResult();
        var run = createRun(action);
        when(run.getNumber()).thenReturn(7);
        when(run.getDisplayName()).thenReturn("#7");

        var duration = new JUnitTrendChartProvider().createCharts(run).get(1);

        assertThat(duration.createModel(new ChartModelConfiguration()))
                .contains("\"Seconds\"")
                .contains("[42.0]")
                .contains("\"#7\"");
    }

    @Test
    void shouldSkipResultsThatAreNoTestObjects() {
        var action = createAction();
        doReturn("no test object").when(action).getResult();
        var run = createRun(action);

        var duration = new JUnitTrendChartProvider().createCharts(run).get(1);

        assertThat(duration.createModel(new ChartModelConfiguration())).doesNotContain("Seconds");
    }

    private AbstractTestResultAction<?> createAction() {
        AbstractTestResultAction<?> action = mock(AbstractTestResultAction.class);
        when(action.getUrlName()).thenReturn("testReport");
        return action;
    }

    private void addPreviousResult(final AbstractTestResultAction<?> action) {
        AbstractTestResultAction<?> previous = mock(AbstractTestResultAction.class);
        previous.run = mock(Run.class);
        doReturn(previous).when(action).getPreviousResult(any(), anyBoolean());
    }

    private Run<?, ?> createRun(final AbstractTestResultAction<?> action) {
        Run<?, ?> run = mock(Run.class);
        when(run.getAction(AbstractTestResultAction.class)).thenReturn(action);
        action.run = run;
        addPreviousResult(action);
        return run;
    }
}
