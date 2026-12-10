package io.jenkins.plugins.metrics.model;

import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.util.FilteredLog;
import hudson.ExtensionPoint;
import hudson.model.Run;
import java.util.Set;

/**
 * Provides the metrics of a build for a specific source, e.g., the warnings of the static analysis tools or the commit
 * statistics of the source control system. Each metric is provided by exactly one provider: the trees of all providers
 * are merged by the {@link MetricsAggregator} into a single tree.
 *
 * @author Ullrich Hafner
 */
public abstract class MetricsProvider implements ExtensionPoint {
    /**
     * Returns the ID of this provider, e.g., "warnings" or "forensics".
     *
     * @return the ID
     */
    public abstract String getId();

    /**
     * Returns the human-readable name of this provider.
     *
     * @return the display name
     */
    public abstract String getDisplayName();

    /**
     * Returns the metrics that are reported by this provider.
     *
     * @return the provided metrics
     */
    public abstract Set<Metric> getProvidedMetrics();

    /**
     * Creates a tree with the metrics of the specified build. The relative paths of the files in this tree must be
     * relative to the workspace of the build so that the files of the different providers can be matched (see
     * {@link PathNormalizer}). The name of each file must be the file name of its relative path. Values that are
     * stored in the root of the tree are the values of the whole project: use them for metrics where the value of the
     * project is not the aggregation of the values of the files (e.g., the number of distinct authors).
     *
     * @param run the build to get the metrics for
     * @param log the logger for messages and errors
     * @return the root of the tree, or an empty {@link ModuleNode} if the build has no results for this provider
     */
    public abstract Node createTree(Run<?, ?> run, FilteredLog log);
}
