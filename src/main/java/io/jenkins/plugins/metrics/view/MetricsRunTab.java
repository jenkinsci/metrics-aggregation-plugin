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
import java.util.NoSuchElementException;
import jenkins.management.Badge;
import jenkins.model.Tab;
import org.kohsuke.stapler.HttpResponses;
import org.kohsuke.stapler.bind.JavaScriptMethod;
import tools.jackson.databind.ObjectMapper;

/**
 * Defines the insights tab for a run (URL {@code insights}). The tab shows the metrics of all providers that have been aggregated by the
 * {@link MetricsAggregator}. The aggregated tree is computed on demand and cached for completed builds (see {@link AggregationCache}).
 *
 * @author Ullrich Hafner
 */
@SuppressWarnings("checkstyle:ClassDataAbstractionCoupling") // the tab creates the models of all views
public class MetricsRunTab extends Tab implements AsyncTableContentProvider {
    static final String URL = "insights";
    static final String FILES_TABLE_ID = "metrics-files";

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
        return getResult().tree();
    }

    /**
     * Returns the messages and errors that have been recorded while aggregating the metrics of the run.
     *
     * @return the log of the aggregation
     */
    FilteredLog getAggregationLog() {
        return getResult().log();
    }

    private AggregationCache.AggregationResult getResult() {
        return AggregationCache.get(run, aggregator);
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
     * Returns the number of errors that have been recorded while aggregating the metrics of the run.
     *
     * @return the number of errors
     */
    public int getErrorCount() {
        return getAggregationLog().size();
    }

    /**
     * Returns a badge for the log messages entry of the side panel that shows the number of errors. The badge should
     * only be shown if there are errors (see {@link #getErrorCount()}).
     *
     * @return the badge with the number of errors
     */
    public Badge getErrorBadge() {
        var count = getErrorCount();
        return new Badge(String.valueOf(count), Messages.Log_errors(count), Badge.Severity.DANGER);
    }

    /**
     * Returns the model of the log messages of the aggregation (URL {@code insights/log}).
     *
     * @return the model of the log messages
     */
    public LogModel getLog() {
        return new LogModel(this, getAggregationLog());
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
     * Returns the model of the histogram (URL {@code insights/histogram}).
     *
     * @return the model of the histogram
     */
    public HistogramModel getHistogram() {
        return new HistogramModel(this, getTree(), aggregator.getProviders());
    }

    /**
     * Returns the model of the tree map (URL {@code insights/treemap}).
     *
     * @return the model of the tree map
     */
    public TreeMapModel getTreemap() {
        var result = getResult();
        return new TreeMapModel(this, result.tree(), result.folderValues(), aggregator.getProviders());
    }

    /**
     * Returns the details of the file with the specified ID, see {@link FileModel#createId(String)}.
     *
     * @param id the ID of the file
     * @return the details of the file
     */
    @SuppressWarnings("unused") // Called by Stapler: insights/file/<id>
    public FileModel getFile(final String id) {
        return getTree().getAllFileNodes().stream()
                .filter(file -> FileModel.createId(file.getRelativePath()).equals(id))
                .findFirst()
                .map(file -> new FileModel(this, file, aggregator.getProviders()))
                .orElseThrow(HttpResponses::notFound);
    }

    @Override
    public TableModel getTableModel(final String id) {
        if (FILES_TABLE_ID.equals(id)) {
            var result = getResult();
            return new MetricsTableModel(
                    id, result.tree(), result.packages(), aggregator.getProviders(), Functions.getCurrentLocale());
        }
        throw new NoSuchElementException("No such table with id " + id);
    }

    @Override
    @JavaScriptMethod
    public String getTableRows(final String id) {
        return new ObjectMapper().writeValueAsString(getTableModel(id).getRows());
    }
}
