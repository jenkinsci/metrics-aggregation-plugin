package io.jenkins.plugins.metrics.steps;

import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.coverage.Value;
import edu.umd.cs.findbugs.annotations.CheckForNull;
import hudson.model.Job;
import hudson.model.Run;
import io.jenkins.plugins.coverage.api.NodeXmlStream;
import io.jenkins.plugins.util.AbstractXmlStream;
import io.jenkins.plugins.util.BuildAction;
import io.jenkins.plugins.util.JobAction;
import java.io.Serial;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Stores the software metrics of a build that have been recorded by the {@link MetricsRecorder}. The tree with the
 * metrics is persisted in the file {@value #RESULT_FILE} of the build folder. This action has no UI of its own: the
 * metrics are shown in the views of the metrics aggregation (see {@link SoftwareMetricsProvider}). The values of the
 * project are stored in this action (i.e., in the {@code build.xml} file) so that the trend charts do not need to read
 * the trees of all builds.
 *
 * @author Ullrich Hafner
 */
public class MetricsBuildAction extends BuildAction<Node> {
    @Serial
    private static final long serialVersionUID = -3497397125006357428L;

    static final String RESULT_FILE = "metrics-result.xml";

    // stored as text (see Value#serialize) so that no converters need to be registered for the build.xml files
    private final String[] projectValues;

    /**
     * Creates a new instance of {@link MetricsBuildAction}.
     *
     * @param owner
     *         the build that recorded the metrics
     * @param result
     *         the tree with the metrics
     */
    public MetricsBuildAction(final Run<?, ?> owner, final Node result) {
        super(owner, result);

        projectValues = result.aggregateValues().stream().map(Value::serialize).toArray(String[]::new);
    }

    /**
     * Returns the values of the whole project, i.e., the aggregated values of all files.
     *
     * @return the values of the project
     */
    public List<Value> getProjectValues() {
        return Arrays.stream(projectValues).map(Value::valueOf).toList();
    }

    /**
     * Returns the value of the whole project for the specified metric.
     *
     * @param metric
     *         the metric to get the value for
     * @return the value of the project, or an empty optional if the metric has not been recorded
     */
    public Optional<Value> getProjectValue(final Metric metric) {
        return getProjectValues().stream()
                .filter(value -> value.getMetric() == metric)
                .findFirst();
    }

    @Override
    protected AbstractXmlStream<Node> createXmlStream() {
        return new NodeXmlStream();
    }

    @Override
    protected JobAction<MetricsBuildAction> createProjectAction() {
        return new MetricsJobAction(getOwner().getParent());
    }

    @Override
    protected String getBuildResultBaseName() {
        return RESULT_FILE;
    }

    @CheckForNull
    @Override
    public String getIconFileName() {
        return null; // no UI
    }

    @Override
    public String getDisplayName() {
        return Messages.Recorder_Name();
    }

    @CheckForNull
    @Override
    public String getUrlName() {
        return null; // no UI
    }

    /**
     * Job action for the {@link MetricsBuildAction}: has no UI of its own.
     */
    static class MetricsJobAction extends JobAction<MetricsBuildAction> {
        MetricsJobAction(final Job<?, ?> owner) {
            super(owner, MetricsBuildAction.class);
        }

        @CheckForNull
        @Override
        public String getIconFileName() {
            return null; // no UI
        }

        @Override
        public String getDisplayName() {
            return Messages.Recorder_Name();
        }

        @CheckForNull
        @Override
        public String getUrlName() {
            return null; // no UI
        }
    }
}
