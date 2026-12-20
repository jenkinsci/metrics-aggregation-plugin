package io.jenkins.plugins.metrics.steps;

import edu.umd.cs.findbugs.annotations.CheckForNull;
import edu.umd.cs.findbugs.annotations.NonNull;
import hudson.Extension;
import hudson.FilePath;
import hudson.model.Run;
import hudson.model.TaskListener;
import io.jenkins.plugins.util.AbstractExecution;
import java.io.IOException;
import java.io.Serial;
import java.io.Serializable;
import java.util.Set;
import org.jenkinsci.plugins.workflow.graph.FlowNode;
import org.jenkinsci.plugins.workflow.steps.Step;
import org.jenkinsci.plugins.workflow.steps.StepContext;
import org.jenkinsci.plugins.workflow.steps.StepDescriptor;
import org.jenkinsci.plugins.workflow.steps.StepExecution;
import org.kohsuke.stapler.DataBoundConstructor;
import org.kohsuke.stapler.DataBoundSetter;

/**
 * A pipeline {@code Step} that records the software metrics of the {@code metrics.xml} files in the workspace. This
 * step delegates to the {@link MetricsRecorder}, but marks the stage (and not only the build) if errors are reported.
 *
 * @author Ullrich Hafner
 */
@SuppressWarnings("PMD.DataClass")
public class MetricsStep extends Step implements Serializable {
    @Serial
    private static final long serialVersionUID = 6245364117383843422L;

    private String pattern = MetricsRecorder.DEFAULT_PATTERN;
    private boolean ignoreParsingErrors;
    private boolean failOnError;
    private boolean enabledForFailure;
    private boolean skipSymbolicLinks;

    /**
     * Creates a new instance of {@link MetricsStep}.
     */
    @DataBoundConstructor
    public MetricsStep() {
        super();

        // empty constructor required for Stapler
    }

    @Override
    public StepExecution start(final StepContext context) throws Exception {
        return new Execution(context, this);
    }

    /**
     * Sets the Ant-style pattern of the {@code metrics.xml} files to parse.
     *
     * @param pattern
     *         the pattern of the files
     * @see MetricsRecorder#setPattern(String)
     */
    @DataBoundSetter
    public void setPattern(final String pattern) {
        this.pattern = pattern;
    }

    public String getPattern() {
        return pattern;
    }

    /**
     * Specify if parsing errors should be ignored.
     *
     * @param ignoreParsingErrors
     *         if parsing errors should be ignored
     * @see MetricsRecorder#setIgnoreParsingErrors(boolean)
     */
    @DataBoundSetter
    public void setIgnoreParsingErrors(final boolean ignoreParsingErrors) {
        this.ignoreParsingErrors = ignoreParsingErrors;
    }

    public boolean isIgnoreParsingErrors() {
        return ignoreParsingErrors;
    }

    /**
     * Determines whether to fail the step if errors are reported during the recording.
     *
     * @param failOnError
     *         if {@code true} then the result of the step will be set to FAILURE if errors are reported
     * @see MetricsRecorder#setFailOnError(boolean)
     */
    @DataBoundSetter
    public void setFailOnError(final boolean failOnError) {
        this.failOnError = failOnError;
    }

    public boolean isFailOnError() {
        return failOnError;
    }

    /**
     * Determines whether the metrics should be recorded for failed builds as well.
     *
     * @param enabledForFailure
     *         {@code true} if the metrics should be recorded for failed builds as well
     * @see MetricsRecorder#setEnabledForFailure(boolean)
     */
    @DataBoundSetter
    public void setEnabledForFailure(final boolean enabledForFailure) {
        this.enabledForFailure = enabledForFailure;
    }

    public boolean isEnabledForFailure() {
        return enabledForFailure;
    }

    /**
     * Specify if traversal of symbolic links should be skipped.
     *
     * @param skipSymbolicLinks
     *         if symbolic links should be skipped
     * @see MetricsRecorder#setSkipSymbolicLinks(boolean)
     */
    @DataBoundSetter
    public void setSkipSymbolicLinks(final boolean skipSymbolicLinks) {
        this.skipSymbolicLinks = skipSymbolicLinks;
    }

    public boolean isSkipSymbolicLinks() {
        return skipSymbolicLinks;
    }

    /**
     * Actually performs the execution of the associated step.
     */
    static class Execution extends AbstractExecution<Void> {
        @Serial
        private static final long serialVersionUID = -3375960361298113442L;

        private static final Void UNUSED = null;

        private final MetricsStep step;

        Execution(@NonNull final StepContext context, final MetricsStep step) {
            super(context);

            this.step = step;
        }

        @Override
        @CheckForNull
        protected Void run() throws IOException, InterruptedException {
            var recorder = new MetricsRecorder();
            recorder.setPattern(step.getPattern());
            recorder.setIgnoreParsingErrors(step.isIgnoreParsingErrors());
            recorder.setFailOnError(step.isFailOnError());
            recorder.setEnabledForFailure(step.isEnabledForFailure());
            recorder.setSkipSymbolicLinks(step.isSkipSymbolicLinks());

            recorder.perform(getRun(), getWorkspace(), getTaskListener(), createResultHandler());

            return UNUSED;
        }
    }

    /**
     * Descriptor for this step: defines the context and the UI labels.
     */
    @Extension
    public static class Descriptor extends StepDescriptor {
        @Override
        public String getFunctionName() {
            return "recordMetrics";
        }

        @NonNull
        @Override
        public String getDisplayName() {
            return Messages.Recorder_Name();
        }

        @Override
        public Set<? extends Class<?>> getRequiredContext() {
            return Set.of(FilePath.class, FlowNode.class, Run.class, TaskListener.class);
        }
    }
}
