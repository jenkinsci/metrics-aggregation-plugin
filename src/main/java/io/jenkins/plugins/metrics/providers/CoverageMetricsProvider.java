package io.jenkins.plugins.metrics.providers;

import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Metric.MetricValueType;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.util.FilteredLog;
import hudson.model.Run;
import io.jenkins.plugins.coverage.metrics.steps.CoverageBuildAction;
import io.jenkins.plugins.metrics.model.MetricsProvider;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;
import org.jenkinsci.plugins.variant.OptionalExtension;

/**
 * Provides the metrics of the coverage plugin: the code coverage, mutation coverage, tests, and the software metrics
 * (e.g., lines of code or complexity). The trees of all coverage results of a build are merged into a single tree.
 *
 * @author Ullrich Hafner
 */
@OptionalExtension(requirePlugins = "coverage")
public class CoverageMetricsProvider extends MetricsProvider {
    static final String ID = "coverage";

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public String getDisplayName() {
        return Messages.Coverage_displayName();
    }

    @Override
    public Set<Metric> getProvidedMetrics() {
        return Arrays.stream(Metric.values())
                .filter(metric -> !metric.isContainer())
                .filter(metric -> metric.getType() != MetricValueType.FILE_METRIC)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(Metric.class)));
    }

    @Override
    public Node createTree(final Run<?, ?> run, final FilteredLog log) {
        var results = run.getActions(CoverageBuildAction.class).stream()
                .map(CoverageBuildAction::getResult)
                .toList();
        return Node.merge(results);
    }
}
