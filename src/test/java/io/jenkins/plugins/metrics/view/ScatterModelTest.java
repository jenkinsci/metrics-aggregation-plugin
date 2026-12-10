package io.jenkins.plugins.metrics.view;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import edu.hm.hafner.coverage.ClassNode;
import edu.hm.hafner.coverage.Coverage.CoverageBuilder;
import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.MethodNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.coverage.Value;
import hudson.model.Run;
import io.jenkins.plugins.metrics.model.MetricsProvider;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Tests the class {@link ScatterModel}.
 *
 * @author Ullrich Hafner
 */
class ScatterModelTest {
    @Test
    void shouldProvideMetricsOfFiles() {
        var model = createModel(List.of());

        assertThat(model.getDisplayName()).isEqualTo(Messages.Scatter_displayName());
        assertThat(model.getMetrics())
                .containsExactly(Metric.LINE, Metric.LOC, Metric.CYCLOMATIC_COMPLEXITY, Metric.WARNINGS);
        assertThat(model.getAggregations())
                .containsOnlyKeys("OVERALL", "MAXIMUM", "MINIMUM")
                .containsEntry("MAXIMUM", Messages.Aggregation_Maximum());
    }

    @Test
    void shouldProvideValuesByFileIndex() {
        var data = parse(createModel(List.of()).getScatterData("OVERALL"));

        assertThat(data.get("names").toString()).isEqualTo("[\"A.java\",\"B.java\"]");
        assertThat(data.get("paths").toString()).isEqualTo("[\"src/A.java\",\"src/B.java\"]");

        var line = getMetric(data, "LINE");
        assertThat(line.get("name").asString()).isEqualTo(Metric.LINE.getDisplayName());
        assertThat(line.get("unit").asString()).isEqualTo("%");
        assertThat(line.get("values").toString()).isEqualTo("{\"0\":75.0}");

        var warnings = getMetric(data, "WARNINGS");
        assertThat(warnings.get("unit").asString()).isEmpty();
        assertThat(warnings.get("values").toString()).isEqualTo("{\"0\":3.0,\"1\":5.0}");

        assertThat(getMetric(data, "CYCLOMATIC_COMPLEXITY").get("values").toString())
                .isEqualTo("{\"0\":12.0}");
    }

    @Test
    void shouldAggregateValuesOfMethods() {
        var data = parse(createModel(List.of()).getScatterData("MAXIMUM"));

        var complexity = getMetric(data, "CYCLOMATIC_COMPLEXITY");
        assertThat(complexity.get("values").toString()).isEqualTo("{\"0\":8.0}");
        assertThat(complexity.get("name").asString())
                .isEqualTo(Metric.CYCLOMATIC_COMPLEXITY.getDisplayName() + " (" + Messages.Aggregation_Maximum() + ")");
        assertThat(getMetric(data, "WARNINGS").get("name").asString()).isEqualTo(Metric.WARNINGS.getDisplayName());
    }

    @Test
    void shouldGroupMetricsByTypeAndProvider() {
        var provider = mock(MetricsProvider.class);
        when(provider.getId()).thenReturn("warnings");
        when(provider.getDisplayName()).thenReturn("Warnings");
        when(provider.getProvidedMetrics()).thenReturn(Set.of(Metric.WARNINGS));

        var groups =
                parse(createModel(List.of(provider)).getScatterData("OVERALL")).get("groups");

        assertThat(groups.toString())
                .isEqualTo("[{\"id\":\"coverage\",\"name\":\"" + Messages.Group_Coverage()
                        + "\",\"metrics\":[\"LINE\"]},"
                        + "{\"id\":\"software-metrics\",\"name\":\"" + Messages.Group_SoftwareMetrics()
                        + "\",\"metrics\":[\"LOC\",\"CYCLOMATIC_COMPLEXITY\"]},"
                        + "{\"id\":\"provider-warnings\",\"name\":\"Warnings\",\"metrics\":[\"WARNINGS\"]}]");
    }

    @Test
    void shouldScaleFractionsToPercentages() {
        assertThat(ScatterModel.asDisplayValue(new Value(Metric.COHESION, 1, 4)))
                .isEqualTo(25.0);
        assertThat(ScatterModel.asDisplayValue(new CoverageBuilder(Metric.LINE)
                        .withCovered(1)
                        .withMissed(3)
                        .build()))
                .isEqualTo(25.0);
        assertThat(ScatterModel.asDisplayValue(new Value(Metric.LOC, 42))).isEqualTo(42.0);
    }

    private ScatterModel createModel(final List<MetricsProvider> providers) {
        return new ScatterModel(new MetricsRunTab(mock(Run.class)), createTree(), providers);
    }

    private ModuleNode createTree() {
        var root = new ModuleNode("project");
        var folder = root.createPackageNode("src");

        var first = new FileNode("A.java", "src/A.java");
        first.addValue(
                new CoverageBuilder(Metric.LINE).withCovered(3).withMissed(1).build());
        first.addValue(new Value(Metric.WARNINGS, 3));
        var type = new ClassNode("A");
        first.addChild(type);
        addMethod(type, "a", 8);
        addMethod(type, "b", 4);
        folder.addChild(first);

        var second = new FileNode("B.java", "src/B.java");
        second.addValue(new Value(Metric.WARNINGS, 5));
        folder.addChild(second);

        return root;
    }

    private void addMethod(final ClassNode type, final String name, final int complexity) {
        var method = new MethodNode(name, "()V");
        method.addValue(new Value(Metric.CYCLOMATIC_COMPLEXITY, complexity));
        method.addValue(new Value(Metric.LOC, complexity * 2));
        type.addChild(method);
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
