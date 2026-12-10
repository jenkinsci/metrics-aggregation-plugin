package io.jenkins.plugins.metrics.model;

import static edu.hm.hafner.coverage.assertions.Assertions.*;

import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Value;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Tests the class {@link FolderValues}.
 *
 * @author Ullrich Hafner
 */
class FolderValuesTest {
    @Test
    void shouldCreateEmptyValues() {
        var values = new FolderValues();

        assertThat(values.isEmpty()).isTrue();
        assertThat(values.getValues(FolderValues.ROOT)).isEmpty();
        assertThat(values.getValue(FolderValues.ROOT, Metric.AUTHORS)).isEmpty();
    }

    @Test
    void shouldReturnValuesOfFolder() {
        var values = new FolderValues(Map.of("src", List.of(new Value(Metric.AUTHORS, 2))));

        assertThat(values.isEmpty()).isFalse();
        assertThat(values.getValues("src")).containsExactly(new Value(Metric.AUTHORS, 2));
        assertThat(values.getValue("src", Metric.AUTHORS)).contains(new Value(Metric.AUTHORS, 2));
        assertThat(values.getValue("src", Metric.COMMITS)).isEmpty();
        assertThat(values.getValues("other")).isEmpty();
    }

    @Test
    void shouldMergeValuesOfSeveralProviders() {
        var first = new FolderValues(Map.of(
                "src", List.of(new Value(Metric.AUTHORS, 2), new Value(Metric.COMMITS, 5)),
                "test", List.of(new Value(Metric.AUTHORS, 1))));
        var second = new FolderValues(Map.of("src", List.of(new Value(Metric.AUTHORS, 3))));

        var merged = first.merge(second);

        assertThat(merged.getValues("src"))
                .containsExactlyInAnyOrder(new Value(Metric.AUTHORS, 3), new Value(Metric.COMMITS, 5));
        assertThat(merged.getValues("test")).containsExactly(new Value(Metric.AUTHORS, 1));
        assertThat(first.getValues("src")).contains(new Value(Metric.AUTHORS, 2));
    }
}
