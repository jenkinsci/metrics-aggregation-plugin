package io.jenkins.plugins.metrics.view;

import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.util.FilteredLog;
import edu.hm.hafner.util.VisibleForTesting;
import edu.umd.cs.findbugs.annotations.CheckForNull;
import hudson.Functions;
import hudson.model.Run;
import io.jenkins.plugins.datatables.AsyncTableContentProvider;
import io.jenkins.plugins.datatables.TableModel;
import io.jenkins.plugins.metrics.model.MetricsAggregator;
import java.lang.ref.SoftReference;
import java.util.Collections;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import jenkins.model.Tab;
import org.kohsuke.stapler.bind.JavaScriptMethod;
import tools.jackson.databind.ObjectMapper;

/**
 * Defines the insights tab for a run (URL {@code insights}). The tab shows the metrics of all providers that have been aggregated by the
 * {@link MetricsAggregator}. The aggregated tree is computed on demand and cached for completed builds.
 *
 * @author Ullrich Hafner
 */
public class MetricsRunTab extends Tab implements AsyncTableContentProvider {
    static final String URL = "insights";
    static final String FILES_TABLE_ID = "metrics-files";

    private static final Logger LOGGER = Logger.getLogger(MetricsRunTab.class.getName());
    private static final Map<Run<?, ?>, SoftReference<ModuleNode>> CACHE =
            Collections.synchronizedMap(new WeakHashMap<>());

    private final Run<?, ?> run;
    private final MetricsAggregator aggregator;

    /**
     * Creates a new {@link MetricsRunTab}.
     *
     * @param run the run to create the tab for
     */
    public MetricsRunTab(final Run<?, ?> run) {
        this(run, new MetricsAggregator());
    }

    @VisibleForTesting
    MetricsRunTab(final Run<?, ?> run, final MetricsAggregator aggregator) {
        super(run);

        this.run = run;
        this.aggregator = aggregator;
    }

    @Override
    @CheckForNull
    public String getIconFileName() {
        if (getTree().getAllFileNodes().isEmpty()) {
            return null;
        }
        return "symbol-analytics-outline plugin-ionicons-api";
    }

    @Override
    public String getDisplayName() {
        return Messages.RunTab_displayName();
    }

    @Override
    public String getUrlName() {
        return URL;
    }

    /**
     * Returns the aggregated metrics of the run. The tree of a completed build is cached.
     *
     * @return the aggregated tree
     */
    public ModuleNode getTree() {
        if (run.isBuilding()) {
            return aggregate();
        }

        var cached = Optional.ofNullable(CACHE.get(run)).map(SoftReference::get);
        if (cached.isPresent()) {
            return cached.get();
        }
        var tree = aggregate();
        CACHE.put(run, new SoftReference<>(tree));
        return tree;
    }

    private ModuleNode aggregate() {
        var log = new FilteredLog("Errors while aggregating the metrics of " + run.getFullDisplayName() + ":");
        var tree = aggregator.aggregate(run, log);
        if (LOGGER.isLoggable(Level.FINE)) {
            log.getInfoMessages().forEach(LOGGER::fine);
        }
        log.getErrorMessages().forEach(LOGGER::warning);
        return tree;
    }

    /**
     * Returns the run of this tab.
     *
     * @return the run
     */
    public Run<?, ?> getRun() {
        return run;
    }

    /**
     * Returns the model of the overview, the start page of the tab (URL {@code insights/}).
     *
     * @return the model of the overview
     */
    public OverviewModel getOverview() {
        return new OverviewModel(this, getTree(), aggregator.getProviders());
    }

    /**
     * Returns the model of the scatter plot (URL {@code insights/scatter}).
     *
     * @return the model of the scatter plot
     */
    public ScatterModel getScatter() {
        return new ScatterModel(this, getTree(), aggregator.getProviders());
    }

    /**
     * Returns the model of the tree map (URL {@code insights/treemap}).
     *
     * @return the model of the tree map
     */
    public TreeMapModel getTreemap() {
        return new TreeMapModel(this, getTree(), aggregator.getProviders());
    }

    @Override
    public TableModel getTableModel(final String id) {
        if (FILES_TABLE_ID.equals(id)) {
            return new MetricsTableModel(id, getTree(), aggregator.getProviders(), Functions.getCurrentLocale());
        }
        throw new NoSuchElementException("No such table with id " + id);
    }

    @Override
    @JavaScriptMethod
    public String getTableRows(final String id) {
        return new ObjectMapper().writeValueAsString(getTableModel(id).getRows());
    }
}
