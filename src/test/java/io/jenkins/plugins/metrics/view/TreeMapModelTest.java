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
import java.util.Locale;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Tests the class {@link TreeMapModel}.
 *
 * @author Ullrich Hafner
 */
class TreeMapModelTest {
    private static final String NAME = "name";
    private static final String CHILDREN = "children";
    private static final String VALUE = "value";
    private static final String METRIC_VALUE = "metricValue";

    @Test
    void shouldProvideMetricsAndGroups() {
        var model = createModel();

        assertThat(model.getDisplayName()).isEqualTo(Messages.TreeMap_displayName());
        assertThat(model.getMetrics())
                .containsExactly(Metric.LINE, Metric.LOC, Metric.CYCLOMATIC_COMPLEXITY, Metric.WARNINGS);
        assertThat(model.getSizeMetrics()).containsExactly(Metric.LOC, Metric.CYCLOMATIC_COMPLEXITY, Metric.WARNINGS);
        assertThat(model.getMetricGroups())
                .extracting(ColumnGroup::getId)
                .containsExactly("coverage", "software-metrics", "other");
        assertThat(model.isLargerBetter("LINE")).isTrue();
        assertThat(model.isLargerBetter("WARNINGS")).isFalse();
        assertThat(model.isPercentage("LINE")).isTrue();
        assertThat(model.isPercentage("LOC")).isFalse();
    }

    @Test
    void shouldCreateHierarchyOfFolders() {
        var root = parse(createModel().getTreeMap("WARNINGS", "OVERALL", "LOC"));

        assertThat(root.get(METRIC_VALUE).asDouble()).isEqualTo(8.0);
        assertThat(root.get(VALUE).asDouble()).isEqualTo(5.0);

        var children = root.get(CHILDREN);
        assertThat(children).hasSize(2);

        var src = children.get(0);
        assertThat(src.get(NAME).asString()).isEqualTo("src/main");
        assertThat(src.get("path").asString()).isEqualTo("src/main");
        assertThat(src.get(METRIC_VALUE).asDouble()).isEqualTo(3.0);
        assertThat(src.get(VALUE).asDouble()).isEqualTo(4.0);

        var file = src.get(CHILDREN).get(0);
        assertThat(file.get(NAME).asString()).isEqualTo("A.java");
        assertThat(file.get("path").asString()).isEqualTo("src/main/A.java");
        assertThat(file.get("metricText").asString()).isEqualTo("3");
        assertThat(file.get("sizeText").asString()).isEqualTo("4");
        assertThat(file.get(CHILDREN)).isEmpty();

        var pom = children.get(1);
        assertThat(pom.get(NAME).asString()).isEqualTo("pom.xml");
        assertThat(pom.get(VALUE).asDouble()).as("minimum size without LOC").isEqualTo(1.0);
        assertThat(pom.get("sizeText").asString()).isEmpty();
    }

    @Test
    void shouldSkipFilesWithoutMetric() {
        var root = parse(createModel().getTreeMap("LINE", "OVERALL", ""));

        var children = root.get(CHILDREN);
        assertThat(children).hasSize(1);
        var file = children.get(0).get(CHILDREN).get(0);
        assertThat(file.get(NAME).asString()).isEqualTo("A.java");
        assertThat(file.get(METRIC_VALUE).asDouble()).isEqualTo(75.0);
        assertThat(file.get(VALUE).asDouble()).as("constant size").isEqualTo(1.0);
    }

    @Test
    void shouldAggregateValues() {
        var overall = parse(createModel().getTreeMap("CYCLOMATIC_COMPLEXITY", "OVERALL", ""));
        assertThat(overall.get(METRIC_VALUE).asDouble()).isEqualTo(12.0);

        var maximum = parse(createModel().getTreeMap("CYCLOMATIC_COMPLEXITY", "MAXIMUM", ""));
        assertThat(maximum.get(METRIC_VALUE).asDouble()).isEqualTo(8.0);
    }

    private TreeMapModel createModel() {
        Run<?, ?> run = mock(Run.class);
        when(run.getFullDisplayName()).thenReturn("job #1");
        return new TreeMapModel(new MetricsRunTab(run), createTree(), List.<MetricsProvider>of(), Locale.ENGLISH);
    }

    private ModuleNode createTree() {
        var root = new ModuleNode("project");

        var first = new FileNode("A.java", "src/main/A.java");
        first.addValue(
                new CoverageBuilder(Metric.LINE).withCovered(3).withMissed(1).build());
        first.addValue(new Value(Metric.WARNINGS, 3));
        var type = new ClassNode("A");
        first.addChild(type);
        addMethod(type, "a", 8);
        addMethod(type, "b", 4);
        root.findOrCreatePackageNode("src/main").addChild(first);

        var second = new FileNode("pom.xml", "pom.xml");
        second.addValue(new Value(Metric.WARNINGS, 5));
        root.findOrCreatePackageNode("").addChild(second);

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
}
