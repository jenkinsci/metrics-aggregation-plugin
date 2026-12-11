package io.jenkins.plugins.metrics.providers;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import hudson.model.Run;
import hudson.tasks.test.AbstractTestResultAction;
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
    void shouldCreateChartOfTestResults() {
        AbstractTestResultAction<?> action = mock(AbstractTestResultAction.class);
        when(action.getUrlName()).thenReturn("testReport");
        Run<?, ?> run = mock(Run.class);
        when(run.getAction(AbstractTestResultAction.class)).thenReturn(action);

        assertThat(new JUnitTrendChartProvider().createCharts(run))
                .singleElement()
                .satisfies(chart -> {
                    assertThat(chart.getId()).isEqualTo("tests");
                    assertThat(chart.getDisplayName()).isEqualTo(Messages.JUnit_testResults());
                    assertThat(chart.getDefaultSize()).isEqualTo(TileSize.SMALL);
                    assertThat(chart.isVisibleByDefault()).isTrue();
                    assertThat(chart.getUrl()).contains("testReport");
                });
    }
}
