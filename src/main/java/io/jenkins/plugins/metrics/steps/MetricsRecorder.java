package io.jenkins.plugins.metrics.steps;

import edu.hm.hafner.coverage.CoverageParser.ProcessingMode;
import edu.hm.hafner.coverage.FileNode;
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
import hudson.model.BuildableItem;
import hudson.model.Item;
import hudson.model.Result;
import hudson.model.Run;
import hudson.model.TaskListener;
import hudson.tasks.BuildStepDescriptor;
import hudson.tasks.BuildStepMonitor;
import hudson.tasks.Publisher;
import hudson.tasks.Recorder;
import hudson.util.ComboBoxModel;
import hudson.util.FormValidation;
import hudson.util.ListBoxModel;
import io.jenkins.plugins.coverage.api.CoverageReportScanner;
import io.jenkins.plugins.prism.CollectOptions;
import io.jenkins.plugins.prism.SourceCodeDirectory;
import io.jenkins.plugins.prism.SourceCodeRetention;
import io.jenkins.plugins.prism.SourceFile;
import io.jenkins.plugins.prism.SourceStore;
import io.jenkins.plugins.util.EnvironmentResolver;
import io.jenkins.plugins.util.JenkinsFacade;
import io.jenkins.plugins.util.LogHandler;
import io.jenkins.plugins.util.ResultHandler;
import io.jenkins.plugins.util.RunResultHandler;
import io.jenkins.plugins.util.ValidationUtilities;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import jenkins.model.Jenkins;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.jenkinsci.Symbol;
import org.kohsuke.stapler.AncestorInPath;
import org.kohsuke.stapler.DataBoundConstructor;
import org.kohsuke.stapler.DataBoundSetter;
import org.kohsuke.stapler.QueryParameter;
import org.kohsuke.stapler.verb.POST;

/**
 * Records the software metrics of the {@code metrics.xml} files in the workspace (e.g., the metrics of PMD) and
 * persists them in the build. The metrics are then provided to the metrics aggregation by the
 * {@link SoftwareMetricsProvider}. This recorder can be used in freestyle jobs, in pipelines the {@link MetricsStep}
 * delegates to this recorder.
 *
 * @author Ullrich Hafner
 */
@SuppressWarnings("PMD.DataClass") // the options of the step
public class MetricsRecorder extends Recorder {
    static final String DEFAULT_PATTERN = "**/metrics.xml";
    /** The ID of this plugin in the consumers of the {@link SourceStore}. */
    static final String SOURCE_STORE_CONSUMER = "metrics";

    private static final PathUtil PATH_UTIL = new PathUtil();
    private static final String SLASH = "/";

    private String pattern = DEFAULT_PATTERN;
    private boolean ignoreParsingErrors;
    private boolean failOnError;
    private boolean enabledForFailure;
    private boolean skipSymbolicLinks;
    private String sourceCodeEncoding = StringUtils.EMPTY;
    private List<SourceCodeDirectory> sourceDirectories = List.of();
    private SourceCodeRetention sourceCodeRetention = SourceCodeRetention.LAST_BUILD;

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

    /**
     * Sets the encoding to use to read the source code files. If the encoding is blank or not supported, the default
     * encoding of the agent is used.
     *
     * @param sourceCodeEncoding
     *         the encoding of the source code files
     */
    @DataBoundSetter
    public void setSourceCodeEncoding(final String sourceCodeEncoding) {
        this.sourceCodeEncoding = sourceCodeEncoding;
    }

    public String getSourceCodeEncoding() {
        return sourceCodeEncoding;
    }

    /**
     * Sets the paths to the directories that contain the source code. The paths of the {@code metrics.xml} files
     * might be relative to these directories. If a directory is not relative and thus not part of the workspace, then
     * it needs to be permitted in the global configuration of Jenkins to prevent accessing forbidden resources.
     *
     * @param sourceDirectories
     *         directories containing the source code
     */
    @DataBoundSetter
    public void setSourceDirectories(final List<SourceCodeDirectory> sourceDirectories) {
        this.sourceDirectories = List.copyOf(sourceDirectories);
    }

    public List<SourceCodeDirectory> getSourceDirectories() {
        return sourceDirectories;
    }

    /**
     * Defines the retention strategy for the source code files in the source store of the build.
     *
     * @param sourceCodeRetention
     *         the retention strategy for source code files
     */
    @DataBoundSetter
    public void setSourceCodeRetention(final SourceCodeRetention sourceCodeRetention) {
        this.sourceCodeRetention = sourceCodeRetention;
    }

    public SourceCodeRetention getSourceCodeRetention() {
        return sourceCodeRetention;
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
                var storedFiles = storeSourceFiles(run, workspace, tree, log);
                makePathsRelative(tree, workspace, storedFiles, log);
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
     * Stores the source code files of the metrics in the {@link SourceStore} of the build.
     *
     * @param run
     *         the build
     * @param workspace
     *         the workspace of the build
     * @param tree
     *         the tree with the files
     * @param log
     *         the logger
     *
     * @return the stored files, mapped by the paths of the files in the tree
     * @throws InterruptedException
     *         if the user canceled the build
     */
    private Map<String, SourceFile> storeSourceFiles(
            final Run<?, ?> run, final FilePath workspace, final Node tree, final FilteredLog log)
            throws InterruptedException {
        var paths =
                tree.getAllFileNodes().stream().map(FileNode::getRelativePath).collect(Collectors.toSet());
        var options = new CollectOptions.Builder(SOURCE_STORE_CONSUMER, StringUtils.EMPTY)
                .withSourceCodeEncoding(sourceCodeEncoding)
                .withSourceDirectories(sourceDirectories.stream()
                        .map(SourceCodeDirectory::getPath)
                        .collect(Collectors.toSet()))
                .withRetention(sourceCodeRetention)
                .build();
        return SourceStore.of(run).collect(run, workspace, paths, options, log);
    }

    /**
     * Makes the paths of the files relative to the workspace (the metrics parser reports absolute paths). If a file
     * has been stored in the {@link SourceStore}, then the path of the stored file is used: this path is relative to
     * the workspace, even if the file has been resolved using one of the source directories. Otherwise, the absolute
     * paths of files in the workspace are made relative to the workspace. The paths of other files remain unchanged.
     *
     * @param tree
     *         the tree with the files
     * @param workspace
     *         the workspace of the build
     * @param storedFiles
     *         the files in the source store, mapped by the paths of the files in the tree
     * @param log
     *         the logger
     */
    private void makePathsRelative(
            final Node tree,
            final FilePath workspace,
            final Map<String, SourceFile> storedFiles,
            final FilteredLog log) {
        var prefix = PATH_UTIL.getAbsolutePath(workspace.getRemote()) + SLASH;
        int relative = 0;
        for (var file : tree.getAllFileNodes()) {
            var path = Optional.ofNullable(storedFiles.get(file.getRelativePath()))
                    .map(SourceFile::getPath)
                    .orElseGet(() -> removePrefix(PATH_UTIL.getAbsolutePath(file.getRelativePath()), prefix));
            if (!path.equals(file.getRelativePath())) {
                file.setRelativePath(TreeString.valueOf(path));
                relative++;
            }
        }
        if (relative > 0) {
            log.logInfo("Made the paths of %d files relative to the workspace", relative);
        }
    }

    private String removePrefix(final String path, final String prefix) {
        if (Strings.CS.startsWith(path, prefix)) {
            return path.substring(prefix.length());
        }
        return path;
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
        private static final JenkinsFacade JENKINS = new JenkinsFacade();
        private static final ValidationUtilities VALIDATION_UTILITIES = new ValidationUtilities();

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
