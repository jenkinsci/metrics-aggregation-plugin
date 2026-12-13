package io.jenkins.plugins.metrics.view;

import static org.assertj.core.api.Assertions.*;

import edu.hm.hafner.coverage.Coverage.CoverageBuilder;
import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Value;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Tests the class {@link MetricDistribution}.
 *
 * @author Ullrich Hafner
 */
class MetricDistributionTest {
    private static final List<Integer> SKEWED = List.of(1, 1, 1, 2, 2, 3, 4, 6, 8, 12, 15, 30, 45, 80, 200);

    @Test
    void shouldUseLastBucketOfSkewedDistributionAsOutliers() {
        var distribution = new MetricDistribution(createFiles(Metric.WARNINGS, SKEWED), Metric.WARNINGS);

        assertThat(distribution.getMetric()).isEqualTo(Metric.WARNINGS);
        assertThat(distribution.getValues()).hasSize(SKEWED.size());
        assertThat(distribution.getBuckets().getLabels()).last().isEqualTo("≥ 200");
        assertThat(distribution.getOutlierThreshold()).contains(200.0);
    }

    @Test
    void shouldIgnoreFilesWithoutValue() {
        var files = createFiles(Metric.WARNINGS, SKEWED);
        files.add(new FileNode("Other.java", "Other.java"));

        assertThat(new MetricDistribution(files, Metric.WARNINGS).getValues()).hasSize(SKEWED.size());
    }

    @Test
    void shouldHaveNoOutliersIfLargerValuesAreBetter() {
        var distribution = new MetricDistribution(createFiles(Metric.TESTS, SKEWED), Metric.TESTS);

        assertThat(distribution.getOutlierThreshold()).isEmpty();
    }

    @Test
    void shouldHaveNoOutliersForPercentages() {
        var files = new ArrayList<FileNode>();
        for (int covered = 0; covered < 10; covered++) {
            var file = new FileNode("F" + covered + ".java", "F" + covered + ".java");
            file.addValue(new CoverageBuilder(Metric.LINE)
                    .withCovered(covered)
                    .withMissed(10 - covered)
                    .build());
            files.add(file);
        }

        assertThat(new MetricDistribution(files, Metric.LINE).getOutlierThreshold())
                .isEmpty();
    }

    @Test
    void shouldHaveNoOutliersIfLastBucketContainsTooManyFiles() {
        var evenlyDistributed = IntStream.range(0, 100).boxed().toList();

        var distribution = new MetricDistribution(createFiles(Metric.LOC, evenlyDistributed), Metric.LOC);

        assertThat(distribution.getBuckets().getCounts()).last().isEqualTo(10);
        assertThat(distribution.getOutlierThreshold())
                .as("10%% of the files are not outliers")
                .contains(90.0);

        var withMoreFilesInLastBucket = new ArrayList<>(evenlyDistributed);
        withMoreFilesInLastBucket.add(95);
        assertThat(new MetricDistribution(createFiles(Metric.LOC, withMoreFilesInLastBucket), Metric.LOC)
                        .getOutlierThreshold())
                .isEmpty();
    }

    @Test
    void shouldHaveNoOutliersWithTooFewBuckets() {
        assertThat(new MetricDistribution(createFiles(Metric.LOC, List.of(5, 5, 5)), Metric.LOC).getOutlierThreshold())
                .isEmpty();
        assertThat(new MetricDistribution(createFiles(Metric.LOC, List.of(1, 2)), Metric.LOC).getOutlierThreshold())
                .isEmpty();
        assertThat(new MetricDistribution(List.of(), Metric.LOC).getOutlierThreshold())
                .isEmpty();
    }

    @Test
    void shouldHaveNoOutliersWithNonPositiveThreshold() {
        var values = new ArrayList<>(
                IntStream.range(0, 20).map(index -> -20 + index).boxed().toList());
        values.add(-1);

        var distribution = new MetricDistribution(createFiles(Metric.LOC, values), Metric.LOC);

        assertThat(distribution.getBuckets().getLowerBounds().getLast()).isNotPositive();
        assertThat(distribution.getOutlierThreshold()).isEmpty();
    }

    private List<FileNode> createFiles(final Metric metric, final List<Integer> values) {
        var files = new ArrayList<FileNode>();
        for (int index = 0; index < values.size(); index++) {
            var file = new FileNode("F" + index + ".java", "src/F" + index + ".java");
            file.addValue(new Value(metric, values.get(index)));
            files.add(file);
        }
        return files;
    }
}
