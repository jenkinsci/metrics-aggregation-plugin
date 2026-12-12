package io.jenkins.plugins.metrics.view;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import edu.hm.hafner.coverage.Coverage.CoverageBuilder;
import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.coverage.Value;
import hudson.model.Run;
import io.jenkins.plugins.metrics.model.MetricsProvider;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Tests the class {@link HistogramModel}.
 *
 * @author Ullrich Hafner
 */
class HistogramModelTest {
    @Test
    void shouldProvideMetricsOfFiles() {
        var model = createModel(List.of());

        assertThat(model.getDisplayName()).isEqualTo(Messages.Histogram_displayName());
        assertThat(model.getMetrics()).containsExactly(Metric.LINE, Metric.LOC, Metric.COHESION, Metric.WARNINGS);
    }

    @Test
    void shouldDistributeAbsoluteValues() {
        var data = parse(createModel(List.of()).getHistogramData());

        var warnings = getMetric(data, "WARNINGS");
        assertThat(warnings.get("name").asString()).isEqualTo(Metric.WARNINGS.getDisplayName());
        assertThat(warnings.get("unit").asString()).isEmpty();
        assertThat(warnings.get("labels").toString()).isEqualTo("[\"1\",\"2\",\"3\",\"4\",\"5\"]");
        assertThat(warnings.get("counts").toString()).isEqualTo("[1,0,1,0,1]");
        assertThat(warnings.get("bounds").toString()).isEqualTo("[1.0,2.0,3.0,4.0,5.0]");
    }

    @Test
    void shouldUseSameValuesAsTableOfFiles() {
        var data = parse(createModel(List.of()).getHistogramData());

        // the lines of code of B are derived from the line coverage (like in the table), C has no value
        var loc = getMetric(data, "LOC");
        assertThat(loc.get("labels").get(0).asString()).isEqualTo("0–19");
        assertThat(loc.get("counts").toString()).isEqualTo("[1,0,0,0,0,1]");
        assertThat(loc.get("bounds").toString()).isEqualTo("[0.0,20.0,40.0,60.0,80.0,100.0]");
    }

    @Test
    void shouldUseFixedBucketsForPercentages() {
        var data = parse(createModel(List.of()).getHistogramData());

        var line = getMetric(data, "LINE");
        assertThat(line.get("unit").asString()).isEqualTo("%");
        assertThat(line.get("labels")).hasSize(11);
        assertThat(line.get("labels").get(0).asString()).isEqualTo("0–9%");
        assertThat(line.get("labels").get(9).asString()).isEqualTo("90–99%");
        assertThat(line.get("labels").get(10).asString()).isEqualTo("100%");
        assertThat(line.get("counts").toString()).isEqualTo("[0,0,0,0,0,0,0,1,0,0,1]");
        assertThat(line.get("bounds").toString()).isEqualTo("[0.0,10.0,20.0,30.0,40.0,50.0,60.0,70.0,80.0,90.0,100.0]");
    }

    @Test
    void shouldUseScaleOfTableForFractions() {
        var data = parse(createModel(List.of()).getHistogramData());

        var cohesion = getMetric(data, "COHESION");
        assertThat(cohesion.get("counts").toString()).isEqualTo("[0,0,1,0,0,0,0,0,0,0,0]");
        assertThat(cohesion.get("bounds").toString()).isEqualTo("[0.0,0.1,0.2,0.3,0.4,0.5,0.6,0.7,0.8,0.9,1.0]");
    }

    @Test
    void shouldGroupMetricsByTypeAndProvider() {
        var provider = mock(MetricsProvider.class);
        when(provider.getId()).thenReturn("warnings");
        when(provider.getDisplayName()).thenReturn("Warnings");
        when(provider.getProvidedMetrics()).thenReturn(Set.of(Metric.WARNINGS));

        var groups = parse(createModel(List.of(provider)).getHistogramData()).get("groups");

        assertThat(groups.toString())
                .isEqualTo("[{\"id\":\"coverage\",\"name\":\"" + Messages.Group_Coverage()
                        + "\",\"metrics\":[\"LINE\"]},"
                        + "{\"id\":\"software-metrics\",\"name\":\"" + Messages.Group_SoftwareMetrics()
                        + "\",\"metrics\":[\"LOC\",\"COHESION\"]},"
                        + "{\"id\":\"provider-warnings\",\"name\":\"Warnings\",\"metrics\":[\"WARNINGS\"]}]");
    }

    @Test
    void shouldProvideNoHistogramsWithoutFiles() {
        var model = new HistogramModel(new MetricsRunTab(mock(Run.class)), new ModuleNode("empty"), List.of());

        assertThat(model.getMetrics()).isEmpty();
        assertThat(model.getHistogramData()).isEqualTo("{\"groups\":[],\"metrics\":[]}");
    }

    /**
     * Verifies the bucket of a percentage.
     *
     * @param percentage the percentage
     * @param expectedBucket the expected bucket
     */
    @ParameterizedTest(name = "{0}% -> bucket {1}")
    @CsvSource({"0, 0", "9.99, 0", "10, 1", "75, 7", "99.99, 9", "100, 10", "-1, 0"})
    void shouldComputePercentageBucket(final double percentage, final int expectedBucket) {
        assertThat(HistogramModel.getPercentageBucket(percentage)).isEqualTo(expectedBucket);
    }

    private HistogramModel createModel(final List<MetricsProvider> providers) {
        return new HistogramModel(new MetricsRunTab(mock(Run.class)), createTree(), providers);
    }

    private ModuleNode createTree() {
        var root = new ModuleNode("project");
        var folder = root.createPackageNode("src");

        var first = new FileNode("A.java", "src/A.java");
        first.addValue(
                new CoverageBuilder(Metric.LINE).withCovered(3).withMissed(1).build());
        first.addValue(new Value(Metric.WARNINGS, 1));
        first.addValue(new Value(Metric.COHESION, 1, 4));
        first.addValue(new Value(Metric.LOC, 100));
        folder.addChild(first);

        var second = new FileNode("B.java", "src/B.java");
        second.addValue(
                new CoverageBuilder(Metric.LINE).withCovered(4).withMissed(0).build());
        second.addValue(new Value(Metric.WARNINGS, 3));
        folder.addChild(second);

        var third = new FileNode("C.java", "src/C.java");
        third.addValue(new Value(Metric.WARNINGS, 5));
        folder.addChild(third);

        return root;
    }

    private JsonNode parse(final String json) {
        return new ObjectMapper().readTree(json);
    }

    private JsonNode getMetric(final JsonNode data, final String id) {
        for (JsonNode metric : data.get("metrics")) {
            if (metric.get("id").asString().equals(id)) {
                return metric;
            }
        }
        throw new AssertionError("No such metric: " + id);
    }
}
