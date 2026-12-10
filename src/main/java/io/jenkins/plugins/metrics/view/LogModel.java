package io.jenkins.plugins.metrics.view;

import edu.hm.hafner.util.FilteredLog;
import hudson.model.ModelObject;
import hudson.model.Run;
import java.util.List;

/**
 * Server side model that provides the messages and errors that have been recorded while aggregating the metrics of the
 * providers (URL {@code insights/log}). The information messages summarize the files of each provider and the paths
 * that have been mapped to the paths of other providers. The errors show conflicts, e.g., paths that match several
 * files or metrics that are reported by several providers.
 *
 * @author Ullrich Hafner
 */
public class LogModel implements ModelObject {
    static final String URL = "log";

    private final MetricsRunTab tab;
    private final FilteredLog log;

    /**
     * Creates a new {@link LogModel}.
     *
     * @param tab the insights tab that owns this model
     * @param log the log of the aggregation
     */
    LogModel(final MetricsRunTab tab, final FilteredLog log) {
        this.tab = tab;
        this.log = log;
    }

    @Override
    public String getDisplayName() {
        return Messages.Log_displayName();
    }

    public Run<?, ?> getObject() {
        return tab.getRun();
    }

    public MetricsRunTab getTab() {
        return tab;
    }

    /**
     * Returns the information messages that have been recorded while aggregating the metrics.
     *
     * @return the information messages
     */
    public List<String> getInfoMessages() {
        return log.getInfoMessages();
    }

    /**
     * Returns the error messages that have been recorded while aggregating the metrics. The first message is the title
     * of the log.
     *
     * @return the error messages
     */
    public List<String> getErrorMessages() {
        return log.getErrorMessages();
    }

    /**
     * Returns whether errors have been recorded while aggregating the metrics.
     *
     * @return {@code true} if there is at least one error, {@code false} otherwise
     */
    public boolean hasErrors() {
        return log.hasErrors();
    }
}
