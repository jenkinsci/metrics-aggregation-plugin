package io.jenkins.plugins.metrics.view;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import edu.hm.hafner.echarts.line.LinesChartModel;
import hudson.model.Run;
import io.jenkins.plugins.metrics.model.TileSize;
import io.jenkins.plugins.metrics.model.TrendChartDefinition;
import io.jenkins.plugins.metrics.model.TrendChartProvider;
import io.jenkins.plugins.util.JenkinsFacade;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests the class {@link TrendsRunTab}.
 *
 * @author Ullrich Hafner
 */
class TrendsRunTabTest {
    private static final String EMPTY_CONFIGURATION = "{}";

    @Test
    void shouldUseTrendsAsUrl() {
        var tab = new TrendsRunTab(mock(Run.class), createJenkins());

        assertThat(tab.getUrlName()).isEqualTo("trends");
        assertThat(tab.getDisplayName()).isEqualTo(Messages.Trends_displayName());
    }

    @Test
    void shouldHideTabWithoutCharts() {
        var tab = new TrendsRunTab(mock(Run.class), createJenkins(createProvider("empty")));

        assertThat(tab.getIconFileName()).isNull();
        assertThat(tab.getTiles()).isEmpty();
    }

    @Test
    void shouldCollectChartsOfAllProviders() {
        Run<?, ?> run = mock(Run.class);
        var tab = new TrendsRunTab(
                run,
                createJenkins(
                        createProvider("warnings", createChart("all", "All"), createChart("spotbugs", "SpotBugs")),
                        createProvider("coverage", createChart("all", "Coverage"))));

        assertThat(tab.getRun()).isSameAs(run);
        assertThat(tab.getIconFileName()).isEqualTo("symbol-trending-up-outline plugin-ionicons-api");
        assertThat(tab.getTiles())
                .extracting(TrendsRunTab.Tile::getId)
                .containsExactly("warnings.all", "warnings.spotbugs", "coverage.all");
    }

    @Test
    void shouldCreateDashboardModel() {
        var tab = new TrendsRunTab(
                mock(Run.class),
                createJenkins(createProvider(
                        "coverage",
                        createChart("line", "Line").withSize(TileSize.WIDE).withUrl("coverage"),
                        createChart("loc", "LOC").hiddenByDefault())));

        assertThat(tab.getDashboardModel())
                .contains(
                        "{\"id\":\"coverage.line\",\"group\":\"Provider coverage\",\"title\":\"Line\","
                                + "\"size\":\"WIDE\",\"visible\":true,\"url\":\"coverage\"}",
                        "{\"id\":\"coverage.loc\",\"group\":\"Provider coverage\",\"title\":\"LOC\","
                                + "\"size\":\"SMALL\",\"visible\":false,\"url\":\"\"}",
                        "{\"name\":\"SMALL\",\"columns\":1,\"rows\":1}",
                        "{\"name\":\"WIDE\",\"columns\":2,\"rows\":1}",
                        "{\"name\":\"LARGE\",\"columns\":2,\"rows\":2}");
    }

    @Test
    void shouldCreateModelOfSelectedChart() {
        var tab = new TrendsRunTab(
                mock(Run.class),
                createJenkins(createProvider("coverage", createChart("line", "Line"), createChart("loc", "LOC"))));

        assertThat(tab.getTrendModel("coverage.loc", EMPTY_CONFIGURATION)).contains("\"domainAxisLabels\":[\"LOC\"]");
        assertThat(tab.getTrendModel("coverage.line", EMPTY_CONFIGURATION)).contains("\"domainAxisLabels\":[\"Line\"]");
        assertThat(tab.getTrendModel("coverage.unknown", EMPTY_CONFIGURATION)).contains("\"domainAxisLabels\":[]");
    }

    private JenkinsFacade createJenkins(final TrendChartProvider... providers) {
        var jenkins = mock(JenkinsFacade.class);
        when(jenkins.getExtensionsFor(TrendChartProvider.class)).thenReturn(List.of(providers));
        return jenkins;
    }

    private TrendChartProvider createProvider(final String id, final TrendChartDefinition... charts) {
        var provider = mock(TrendChartProvider.class);
        when(provider.getId()).thenReturn(id);
        when(provider.getDisplayName()).thenReturn("Provider " + id);
        when(provider.createCharts(any())).thenReturn(List.of(charts));
        return provider;
    }

    private TrendChartDefinition createChart(final String id, final String name) {
        return new TrendChartDefinition(id, name, configuration -> {
            var model = new LinesChartModel();
            model.setDomainAxisLabels(List.of(name));
            return model;
        });
    }
}
