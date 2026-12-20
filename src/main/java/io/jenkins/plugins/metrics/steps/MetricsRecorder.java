package io.jenkins.plugins.metrics.steps;

import edu.hm.hafner.coverage.CoverageParser.ProcessingMode;
import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.coverage.registry.ParserRegistry.CoverageParserType;
import edu.hm.hafner.util.FilteredLog;
import edu.hm.hafner.util.PathUtil;
import edu.hm.hafner.util.TreeString;
import edu.umd.cs.findbugs.annotations.NonNull;
import hudson.Extension;
import hudson.FilePath;
import hudson.Launcher;
import hudson.model.AbstractBuild;
import hudson.model.AbstractProject;
import hudson.model.BuildListener;
import hudson.model.Result;
import hudson.model.Run;
import hudson.model.TaskListener;
import hudson.tasks.BuildStepDescriptor;
import hudson.tasks.BuildStepMonitor;
import hudson.tasks.Publisher;
import hudson.tasks.Recorder;
import io.jenkins.plugins.coverage.api.CoverageReportScanner;
import io.jenkins.plugins.util.EnvironmentResolver;
import io.jenkins.plugins.util.LogHandler;
import io.jenkins.plugins.util.ResultHandler;
import io.jenkins.plugins.util.RunResultHandler;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.apache.commons.lang3.Strings;
import org.jenkinsci.Symbol;
import org.kohsuke.stapler.DataBoundConstructor;
import org.kohsuke.stapler.DataBoundSetter;

/**
 * Records the software metrics of the {@code metrics.xml} files in the workspace (e.g., the metrics of PMD) and
 * persists them in the build. The metrics are then provided to the metrics aggregation by the
 * {@link SoftwareMetricsProvider}. This recorder can be used in freestyle jobs, in pipelines the {@link MetricsStep}
 * delegates to this recorder.
 *
 * @author Ullrich Hafner
 */
@SuppressWarnings("PMD.DataClass")
public class MetricsRecorder extends Recorder {
    static final String DEFAULT_PATTERN = "**/metrics.xml";

    private static final PathUtil PATH_UTIL = new PathUtil();
    private static final String SLASH = "/";

    private String pattern = DEFAULT_PATTERN;
    private boolean ignoreParsingErrors;
    private boolean failOnError;
    private boolean enabledForFailure;
    private boolean skipSymbolicLinks;

    /**
     * Creates a new instance of {@link MetricsRecorder}.
     */
    @DataBoundConstructor
    public MetricsRecorder() {
        super();

        // empty constructor required for Stapler
    }

    /**
     * Sets the Ant-style pattern of the {@code metrics.xml} files to parse. If the pattern is empty, the default
     * pattern {@value #DEFAULT_PATTERN} is used.
     *
     * @param pattern
     *         the pattern of the files
     */
    @DataBoundSetter
    public void setPattern(final String pattern) {
        this.pattern = pattern;
    }

    public String getPattern() {
        return pattern;
    }

    String getActualPattern() {
        return pattern.isBlank() ? DEFAULT_PATTERN : pattern;
    }

    /**
     * Specify if parsing errors should be ignored. If set, the parser skips the parts of a file that cannot be parsed
     * (e.g., unknown metrics) instead of aborting the step.
     *
     * @param ignoreParsingErrors
     *         if parsing errors should be ignored
     */
    @DataBoundSetter
    public void setIgnoreParsingErrors(final boolean ignoreParsingErrors) {
        this.ignoreParsingErrors = ignoreParsingErrors;
    }

    public boolean isIgnoreParsingErrors() {
        return ignoreParsingErrors;
    }

    /**
     * Determines whether to fail the step if errors are reported during the recording (e.g., no files found).
     *
     * @param failOnError
     *         if {@code true} then the result of the step will be set to FAILURE if errors are reported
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
     *         {@code true} if the metrics should be recorded for failed builds as well, {@code false} if only
     *         successful or unstable builds should be considered
     */
    @DataBoundSetter
    public void setEnabledForFailure(final boolean enabledForFailure) {
        this.enabledForFailure = enabledForFailure;
    }

    public boolean isEnabledForFailure() {
        return enabledForFailure;
    }

    /**
     * Specify if traversal of symbolic links should be skipped while scanning for the {@code metrics.xml} files.
     *
     * @param skipSymbolicLinks
     *         if symbolic links should be skipped
     */
    @DataBoundSetter
    public void setSkipSymbolicLinks(final boolean skipSymbolicLinks) {
        this.skipSymbolicLinks = skipSymbolicLinks;
    }

    public boolean isSkipSymbolicLinks() {
        return skipSymbolicLinks;
    }

    @Override
    public BuildStepMonitor getRequiredMonitorService() {
        return BuildStepMonitor.NONE;
    }

    @Override
    public boolean perform(final AbstractBuild<?, ?> build, final Launcher launcher, final BuildListener listener)
            throws InterruptedException, IOException {
        var workspace = build.getWorkspace();
        if (workspace == null) {
            throw new IOException("No workspace found for " + build);
        }

        perform(build, workspace, listener, new RunResultHandler(build));

        return true;
    }

    void perform(
            final Run<?, ?> run,
            final FilePath workspace,
            final TaskListener taskListener,
            final ResultHandler resultHandler)
            throws InterruptedException {
        var logHandler = new LogHandler(taskListener, "Metrics");
        var overallResult = run.getResult();
        if (enabledForFailure || overallResult == null || overallResult.isBetterOrEqualTo(Result.UNSTABLE)) {
            var log = new FilteredLog("Errors while recording software metrics:");
            log.logInfo("Recording software metrics");

            var results = scan(run, workspace, resultHandler, log);
            if (results.isEmpty()) {
                log.logError("No software metrics found for pattern '%s'! Configuration error?", getActualPattern());
            } else {
                var tree = Node.merge(results);
                makePathsRelative(tree, workspace, log);
                run.addOrReplaceAction(new MetricsBuildAction(run, tree));
                log.logInfo(
                        "Recorded software metrics of %d files",
                        tree.getAllFileNodes().size());
            }
            logHandler.log(log);
        } else {
            logHandler.log("Skipping execution of metrics recorder since overall result is '%s'", overallResult);
        }
    }

    private List<ModuleNode> scan(
            final Run<?, ?> run, final FilePath workspace, final ResultHandler resultHandler, final FilteredLog log)
            throws InterruptedException {
        var expandedPattern = expandPattern(run, getActualPattern());
        if (!expandedPattern.equals(getActualPattern())) {
            log.logInfo("Expanding pattern '%s' to '%s'", getActualPattern(), expandedPattern);
        }
        try {
            var result = workspace.act(new CoverageReportScanner(
                    CoverageParserType.METRICS,
                    expandedPattern,
                    StandardCharsets.UTF_8.name(),
                    !skipSymbolicLinks,
                    ignoreParsingErrors ? ProcessingMode.IGNORE_ERRORS : ProcessingMode.FAIL_FAST));
            log.merge(result.getLog());
            if (result.hasErrors() && failOnError) {
                var message = "Failing build because errors have been reported while recording the software metrics";
                log.logInfo(message);
                resultHandler.publishResult(Result.FAILURE, message);
            }
            return result.getResults();
        } catch (IOException exception) {
            log.logException(exception, "Exception while scanning for software metrics");
            return List.of();
        }
    }

    /**
     * Makes the absolute paths of the files in the workspace relative to the workspace (the metrics parser reports
     * absolute paths). The paths of files outside the workspace remain unchanged.
     *
     * @param tree
     *         the tree with the files
     * @param workspace
     *         the workspace of the build
     * @param log
     *         the logger
     */
    private void makePathsRelative(final Node tree, final FilePath workspace, final FilteredLog log) {
        var prefix = PATH_UTIL.getAbsolutePath(workspace.getRemote()) + SLASH;
        int relative = 0;
        for (var file : tree.getAllFileNodes()) {
            var path = PATH_UTIL.getAbsolutePath(file.getRelativePath());
            if (Strings.CS.startsWith(path, prefix)) {
                file.setRelativePath(TreeString.valueOf(path.substring(prefix.length())));
                relative++;
            }
        }
        if (relative > 0) {
            log.logInfo("Made the paths of %d files relative to the workspace", relative);
        }
    }

    private String expandPattern(final Run<?, ?> run, final String actualPattern) {
        try {
            return new EnvironmentResolver()
                    .expandEnvironmentVariables(run.getEnvironment(TaskListener.NULL), actualPattern);
        } catch (IOException | InterruptedException ignore) {
            return actualPattern; // fallback, no expansion
        }
    }

    @Override
    public Descriptor getDescriptor() {
        return (Descriptor) super.getDescriptor();
    }

    /**
     * Descriptor for this recorder: defines the context and the UI elements.
     */
    @Extension
    @Symbol("recordMetrics")
    public static class Descriptor extends BuildStepDescriptor<Publisher> {
        @NonNull
        @Override
        public String getDisplayName() {
            return Messages.Recorder_Name();
        }

        @Override
        @SuppressWarnings("rawtypes")
        public boolean isApplicable(final Class<? extends AbstractProject> jobType) {
            return true;
        }
    }
}
