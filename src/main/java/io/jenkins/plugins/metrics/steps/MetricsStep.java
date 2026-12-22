package io.jenkins.plugins.metrics.steps;

import edu.umd.cs.findbugs.annotations.CheckForNull;
import edu.umd.cs.findbugs.annotations.NonNull;
import hudson.Extension;
import hudson.FilePath;
import hudson.model.BuildableItem;
import hudson.model.Item;
import hudson.model.Run;
import hudson.model.TaskListener;
import hudson.util.ComboBoxModel;
import hudson.util.FormValidation;
import hudson.util.ListBoxModel;
import io.jenkins.plugins.prism.SourceCodeDirectory;
import io.jenkins.plugins.prism.SourceCodeRetention;
import io.jenkins.plugins.util.AbstractExecution;
import io.jenkins.plugins.util.JenkinsFacade;
import io.jenkins.plugins.util.ValidationUtilities;
import java.io.IOException;
import java.io.Serial;
import java.io.Serializable;
import java.util.List;
import java.util.Set;
import jenkins.model.Jenkins;
import org.apache.commons.lang3.StringUtils;
import org.jenkinsci.plugins.workflow.graph.FlowNode;
import org.jenkinsci.plugins.workflow.steps.Step;
import org.jenkinsci.plugins.workflow.steps.StepContext;
import org.jenkinsci.plugins.workflow.steps.StepDescriptor;
import org.jenkinsci.plugins.workflow.steps.StepExecution;
import org.kohsuke.stapler.AncestorInPath;
import org.kohsuke.stapler.DataBoundConstructor;
import org.kohsuke.stapler.DataBoundSetter;
import org.kohsuke.stapler.QueryParameter;
import org.kohsuke.stapler.verb.POST;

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
    private String sourceCodeEncoding = StringUtils.EMPTY;
    private SourceCodeDirectory[] sourceDirectories = new SourceCodeDirectory[0];
    private SourceCodeRetention sourceCodeRetention = SourceCodeRetention.LAST_BUILD;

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

    @DataBoundSetter
    public void setSourceCodeEncoding(final String sourceCodeEncoding) {
        this.sourceCodeEncoding = sourceCodeEncoding;
    }

    public String getSourceCodeEncoding() {
        return sourceCodeEncoding;
    }

    @DataBoundSetter
    public void setSourceDirectories(final List<SourceCodeDirectory> sourceDirectories) {
        this.sourceDirectories = sourceDirectories.toArray(new SourceCodeDirectory[0]);
    }

    public List<SourceCodeDirectory> getSourceDirectories() {
        return List.of(sourceDirectories);
    }

    @DataBoundSetter
    public void setSourceCodeRetention(final SourceCodeRetention sourceCodeRetention) {
        this.sourceCodeRetention = sourceCodeRetention;
    }

    public SourceCodeRetention getSourceCodeRetention() {
        return sourceCodeRetention;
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
            recorder.setSourceCodeEncoding(step.getSourceCodeEncoding());
            recorder.setSourceDirectories(step.getSourceDirectories());
            recorder.setSourceCodeRetention(step.getSourceCodeRetention());

            recorder.perform(getRun(), getWorkspace(), getTaskListener(), createResultHandler());

            return UNUSED;
        }
    }

    /**
     * Descriptor for this step: defines the context and the UI labels.
     */
    @Extension
    public static class Descriptor extends StepDescriptor {
        private static final JenkinsFacade JENKINS = new JenkinsFacade();
        private static final ValidationUtilities VALIDATION_UTILITIES = new ValidationUtilities();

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

        /**
         * Returns a model with all {@link SourceCodeRetention} strategies.
         *
         * @return a model with all {@link SourceCodeRetention} strategies.
         */
        @POST
        @SuppressWarnings("unused") // used by Stapler view data binding
        public ListBoxModel doFillSourceCodeRetentionItems() {
            if (JENKINS.hasPermission(Jenkins.READ)) {
                return SourceCodeRetention.fillItems();
            }
            return new ListBoxModel();
        }

        /**
         * Returns a model with all available charsets.
         *
         * @return a model with all available charsets
         */
        @POST
        @SuppressWarnings("unused") // used by Stapler view data binding
        public ComboBoxModel doFillSourceCodeEncodingItems() {
            if (JENKINS.hasPermission(Jenkins.READ)) {
                return VALIDATION_UTILITIES.getAllCharsets();
            }
            return new ComboBoxModel();
        }

        /**
         * Performs on-the-fly validation on the character encoding.
         *
         * @param project
         *         the project that is configured
         * @param sourceCodeEncoding
         *         the character encoding
         *
         * @return the validation result
         */
        @POST
        @SuppressWarnings("unused") // used by Stapler view data binding
        public FormValidation doCheckSourceCodeEncoding(
                @AncestorInPath final BuildableItem project, @QueryParameter final String sourceCodeEncoding) {
            if (!JENKINS.hasPermission(Item.CONFIGURE, project)) {
                return FormValidation.ok();
            }
            return VALIDATION_UTILITIES.validateCharset(sourceCodeEncoding);
        }
    }
}
