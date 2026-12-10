package io.jenkins.plugins.metrics.view;

import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.util.FilteredLog;
import hudson.model.Run;
import io.jenkins.plugins.metrics.model.FolderValues;
import io.jenkins.plugins.metrics.model.MetricsAggregator;
import java.lang.ref.SoftReference;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Aggregates the metrics of a run and caches the result of completed builds. The aggregated tree and the log of the
 * aggregation are cached together so that both belong to the same aggregation. Running builds are not cached, since
 * their results still change.
 *
 * @author Ullrich Hafner
 */
final class AggregationCache {
    private static final Logger LOGGER = Logger.getLogger(AggregationCache.class.getName());
    private static final Map<Run<?, ?>, SoftReference<AggregationResult>> CACHE =
            Collections.synchronizedMap(new WeakHashMap<>());

    private AggregationCache() {
        // prevents instantiation
    }

    /**
     * Returns the aggregated metrics of the specified run.
     *
     * @param run the run to get the metrics for
     * @param aggregator the aggregator that computes the metrics if they are not cached
     * @return the aggregated tree and the log of the aggregation
     */
    static AggregationResult get(final Run<?, ?> run, final MetricsAggregator aggregator) {
        if (run.isBuilding()) {
            return aggregate(run, aggregator);
        }

        var cached = Optional.ofNullable(CACHE.get(run)).map(SoftReference::get);
        if (cached.isPresent()) {
            return cached.get();
        }
        var result = aggregate(run, aggregator);
        CACHE.put(run, new SoftReference<>(result));
        return result;
    }

    private static AggregationResult aggregate(final Run<?, ?> run, final MetricsAggregator aggregator) {
        var log = new FilteredLog("Errors while aggregating the metrics of " + run.getFullDisplayName() + ":");
        var aggregation = aggregator.aggregate(run, log);
        if (LOGGER.isLoggable(Level.FINE)) {
            log.getInfoMessages().forEach(LOGGER::fine);
        }
        log.getErrorMessages().forEach(LOGGER::warning);
        return new AggregationResult(aggregation.tree(), aggregation.folderValues(), log);
    }

    /**
     * The aggregated tree and the log of the aggregation.
     *
     * @param tree the aggregated tree
     * @param folderValues the values of the folders that are not the aggregation of the values of their files
     * @param log the log of the aggregation
     */
    record AggregationResult(ModuleNode tree, FolderValues folderValues, FilteredLog log) {}
}
