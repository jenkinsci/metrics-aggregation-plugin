package io.jenkins.plugins.metrics.steps;

import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.util.FilteredLog;
import hudson.Extension;
import hudson.model.Run;
import io.jenkins.plugins.metrics.model.MetricsProvider;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Provides the software metrics that have been recorded with the step {@code recordMetrics} (see
 * {@link MetricsRecorder}), e.g., the lines of code or the cyclomatic complexity.
 *
 * @author Ullrich Hafner
 */
@Extension
public class SoftwareMetricsProvider extends MetricsProvider {
    static final String ID = "metrics";
    static final Set<Metric> METRICS =
            Collections.unmodifiableSet(EnumSet.range(Metric.LOC, Metric.WEIGHED_METHOD_COUNT));

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public String getDisplayName() {
        return Messages.Provider_Name();
    }

    @Override
    public Set<Metric> getProvidedMetrics() {
        return EnumSet.copyOf(METRICS);
    }

    /**
     * Returns whether the software metrics recorded with {@code recordMetrics} contain values of the specified metric.
     * Other providers that report software metrics as well (e.g., the coverage plugin with the parser {@code METRICS})
     * use this method to skip these metrics.
     *
     * @param run
     *         the build to check
     * @param metric
     *         the metric to check
     * @return {@code true} if the recorded software metrics contain the metric, {@code false} otherwise
     */
    @Override
    public boolean reportsMetric(final Run<?, ?> run, final Metric metric) {
        return run.getActions(MetricsBuildAction.class).stream()
                .anyMatch(action -> action.getProjectValue(metric).isPresent());
    }

    @Override
    public Node createTree(final Run<?, ?> run, final FilteredLog log) {
        var root = new ModuleNode(getDisplayName());
        for (var action : run.getActions(MetricsBuildAction.class)) {
            for (var file : action.getResult().getAllFileNodes()) {
                root.findOrCreatePackageNode(file.getParentName()).addChild(file.copyTree());
            }
        }
        return root;
    }
}
