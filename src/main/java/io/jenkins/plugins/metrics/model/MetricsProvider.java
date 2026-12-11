package io.jenkins.plugins.metrics.model;

import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.util.FilteredLog;
import hudson.ExtensionPoint;
import hudson.model.Run;
import java.util.Map;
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
     * Returns whether this provider reports values of the specified metric for the specified build. Providers that
     * share a metric with another provider use this method to skip values that are already reported: e.g., the
     * JUnit provider skips the tests if the coverage plugin has recorded the JUnit reports as well. Only providers that
     * report a metric of another provider need to override this method; by default, a provider reports no metric.
     *
     * @param run the build to check
     * @param metric the metric to check
     * @return {@code true} if this provider reports values of the metric for the build, {@code false} otherwise
     */
    public boolean reportsMetric(final Run<?, ?> run, final Metric metric) {
        return false;
    }

    /**
     * Creates a tree with the metrics of the specified build. The relative paths of the files in this tree must be
     * relative to the workspace of the build so that the files of the different providers can be matched (see
     * {@link PathNormalizer}). The name of each file must be the file name of its relative path. Values of the project
     * and of the folders that are not the aggregation of the values of the files are provided by
     * {@link #createFolderValues(Run, Map, FilteredLog)}.
     *
     * @param run the build to get the metrics for
     * @param log the logger for messages and errors
     * @return the root of the tree, or an empty {@link ModuleNode} if the build has no results for this provider
     */
    public abstract Node createTree(Run<?, ?> run, FilteredLog log);

    /**
     * Creates the values of the project and of its folders for metrics where the value of a folder is not the
     * aggregation of the values of its files, e.g., the number of distinct authors. This method is called after the
     * files of all providers have been aggregated, so the folders are those of the aggregated tree. By default, a
     * provider has no such values.
     *
     * @param run the build to get the metrics for
     * @param paths the relative paths of the files of the tree of {@link #createTree(Run, FilteredLog)}
     *         (normalized by {@link PathNormalizer}) mapped to their paths in the aggregated tree
     * @param log the logger for messages and errors
     * @return the values of the folders, the project is the folder {@link FolderValues#ROOT}
     */
    public FolderValues createFolderValues(
            final Run<?, ?> run, final Map<String, String> paths, final FilteredLog log) {
        return new FolderValues();
    }
}
