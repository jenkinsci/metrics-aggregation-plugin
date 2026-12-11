package io.jenkins.plugins.metrics.model;

import static org.assertj.core.api.Assertions.*;

import edu.hm.hafner.echarts.ChartModelConfiguration;
import edu.hm.hafner.echarts.line.LinesChartModel;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests the class {@link TrendChartDefinition}.
 *
 * @author Ullrich Hafner
 */
class TrendChartDefinitionTest {
    private static final String ID = "line";
    private static final String NAME = "Line Coverage";

    @Test
    void shouldUseDefaults() {
        var chart = new TrendChartDefinition(ID, NAME, configuration -> new LinesChartModel());

        assertThat(chart.getId()).isEqualTo(ID);
        assertThat(chart.getDisplayName()).isEqualTo(NAME);
        assertThat(chart.getDefaultSize()).isEqualTo(TileSize.SMALL);
        assertThat(chart.isVisibleByDefault()).isTrue();
        assertThat(chart.getUrl()).isEmpty();
        assertThat(chart).hasToString(ID);
    }

    @Test
    void shouldCreateModifiedCopies() {
        var chart = new TrendChartDefinition(ID, NAME, configuration -> new LinesChartModel());

        var modified = chart.withSize(TileSize.LARGE).withUrl("coverage").hiddenByDefault();

        assertThat(modified.getId()).isEqualTo(ID);
        assertThat(modified.getDisplayName()).isEqualTo(NAME);
        assertThat(modified.getDefaultSize()).isEqualTo(TileSize.LARGE);
        assertThat(modified.isVisibleByDefault()).isFalse();
        assertThat(modified.getUrl()).contains("coverage");

        assertThat(chart.getDefaultSize()).isEqualTo(TileSize.SMALL);
        assertThat(chart.isVisibleByDefault()).isTrue();
        assertThat(chart.getUrl()).isEmpty();
    }

    @Test
    void shouldCreateModelAsJson() {
        var chart = new TrendChartDefinition(ID, NAME, configuration -> {
            var model = new LinesChartModel();
            model.setDomainAxisLabels(List.of("#" + configuration.getBuildCount()));
            model.setBuildNumbers(List.of(1));
            return model;
        });

        assertThat(chart.createModel(new ChartModelConfiguration()))
                .contains("\"domainAxisLabels\":[\"#50\"]", "\"buildNumbers\":[1]");
    }

    @Test
    void shouldProvideColumnsAndRowsOfSizes() {
        assertThat(TileSize.SMALL.getColumns()).isEqualTo(1);
        assertThat(TileSize.SMALL.getRows()).isEqualTo(1);
        assertThat(TileSize.WIDE.getColumns()).isEqualTo(2);
        assertThat(TileSize.WIDE.getRows()).isEqualTo(1);
        assertThat(TileSize.LARGE.getColumns()).isEqualTo(2);
        assertThat(TileSize.LARGE.getRows()).isEqualTo(2);
    }
}
