package io.jenkins.plugins.metrics.model;

import hudson.ExtensionPoint;
import hudson.model.Run;
import java.util.List;

/**
 * Provides the trend charts of a specific source, e.g., the warnings of the static analysis tools or the code
 * coverage. The charts of all providers are shown as tiles in the trend dashboard of a build. The user can select the
 * charts that should be shown and the size of each tile.
 *
 * <p>
 * The providers are ordered by the ordinal of their {@link hudson.Extension} annotation, the charts of a provider are
 * shown in the order of {@link #createCharts(Run)}.
 * </p>
 *
 * @author Ullrich Hafner
 */
public abstract class TrendChartProvider implements ExtensionPoint {
    /**
     * Returns the ID of this provider, e.g., "warnings" or "coverage". The ID is used as prefix of the IDs of the
     * charts.
     *
     * @return the ID
     */
    public abstract String getId();

    /**
     * Returns the human-readable name of this provider. The name is used to group the charts when the user selects
     * the charts of the dashboard.
     *
     * @return the display name
     */
    public abstract String getDisplayName();

    /**
     * Creates the trend charts for the specified build. The charts show the history of the results up to this build.
     * This method is called for each request of the dashboard, so it should not compute the models of the charts: the
     * models are created on demand by {@link TrendChartDefinition#createModel}.
     *
     * <p>
     * A trend needs at least two builds: a provider should create a chart only if there are at least two results in the
     * history of the chart, see {@link #hasMultipleResults(Iterable)}.
     * </p>
     *
     * @param run
     *         the build to create the charts for
     *
     * @return the charts, or an empty list if there are no charts for this build
     */
    public abstract List<TrendChartDefinition> createCharts(Run<?, ?> run);

    /**
     * Returns whether the specified history contains at least two results. Older results are not evaluated, so only the
     * builds up to the second result are loaded.
     *
     * @param history
     *         the history of the results, evaluated lazily
     *
     * @return {@code true} if there are at least two results, {@code false} otherwise
     */
    protected static boolean hasMultipleResults(final Iterable<?> history) {
        var results = history.iterator();
        if (results.hasNext()) {
            results.next();
            return results.hasNext();
        }
        return false;
    }
}
