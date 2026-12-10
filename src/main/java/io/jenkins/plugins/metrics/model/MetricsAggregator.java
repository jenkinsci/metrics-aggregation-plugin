package io.jenkins.plugins.metrics.model;

import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.util.FilteredLog;
import edu.hm.hafner.util.TreeString;
import edu.hm.hafner.util.VisibleForTesting;
import hudson.model.Run;
import io.jenkins.plugins.util.JenkinsFacade;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;

/**
 * Aggregates the trees of all {@link MetricsProvider providers} into a single tree. The files of the individual trees
 * are matched by their normalized relative paths, so all providers need to report paths relative to the workspace. The
 * aggregated tree uses the folders of the files as packages.
 *
 * <p>
 * Each metric should be reported by exactly one provider. If the same metric of a file is reported by several
 * providers, then an error is logged and the worse value is used.
 * </p>
 *
 * @author Ullrich Hafner
 */
public class MetricsAggregator {
    private static final String SLASH = "/";

    private final PathNormalizer normalizer = new PathNormalizer();
    private final JenkinsFacade jenkins;

    /**
     * Creates a new aggregator that uses all registered {@link MetricsProvider providers}.
     */
    public MetricsAggregator() {
        this(new JenkinsFacade());
    }

    @VisibleForTesting
    MetricsAggregator(final JenkinsFacade jenkins) {
        this.jenkins = jenkins;
    }

    /**
     * Returns all registered {@link MetricsProvider providers}.
     *
     * @return the providers
     */
    public List<MetricsProvider> getProviders() {
        return jenkins.getExtensionsFor(MetricsProvider.class);
    }

    /**
     * Aggregates the metrics of all registered {@link MetricsProvider providers} for the specified build.
     *
     * @param run the build to aggregate the metrics for
     * @param log the logger for messages and errors
     * @return the aggregated tree
     */
    public ModuleNode aggregate(final Run<?, ?> run, final FilteredLog log) {
        var trees = getProviders().stream()
                .map(provider -> createTree(provider, run, log))
                .toList();
        return aggregate(run.getParent().getDisplayName(), trees, log);
    }

    private Node createTree(final MetricsProvider provider, final Run<?, ?> run, final FilteredLog log) {
        var tree = provider.createTree(run, log);
        log.logInfo(
                "-> %s: %d files",
                provider.getDisplayName(), tree.getAllFileNodes().size());
        return tree;
    }

    /**
     * Aggregates the specified trees into a single tree. The files of the trees are matched by their normalized
     * relative paths.
     *
     * @param name the name of the aggregated tree
     * @param trees the trees to aggregate
     * @param log the logger for messages and errors
     * @return the aggregated tree
     */
    public ModuleNode aggregate(final String name, final List<? extends Node> trees, final FilteredLog log) {
        var normalizedTrees = trees.stream()
                .map(tree -> tree.getAllFileNodes().stream()
                        .map(this::createNormalizedCopy)
                        .toList())
                .toList();
        var matcher = new PathMatcher(normalizedTrees.stream()
                .map(files -> files.stream().map(FileNode::getRelativePath).collect(Collectors.toSet()))
                .toList());

        Map<String, FileNode> files = new TreeMap<>();
        for (int provider = 0; provider < normalizedTrees.size(); provider++) {
            Map<String, FileNode> filesOfProvider = new TreeMap<>();
            for (FileNode file : normalizedTrees.get(provider)) {
                var path = matcher.match(provider, file.getRelativePath(), log);
                file.setRelativePath(TreeString.valueOf(path));
                filesOfProvider.merge(path, file, (existing, added) -> mergeSameProvider(existing, added, log));
            }
            filesOfProvider.forEach(
                    (path, file) -> files.merge(path, file, (existing, added) -> merge(existing, added, log)));
        }

        var root = new ModuleNode(name);
        files.forEach(
                (path, file) -> root.findOrCreatePackageNode(getFolder(path)).addChild(file));
        return root;
    }

    private FileNode createNormalizedCopy(final FileNode file) {
        var copy = (FileNode) file.copyTree();
        var path = StringUtils.defaultIfBlank(file.getRelativePath(), file.getName());
        copy.setRelativePath(TreeString.valueOf(normalizer.normalize(path)));
        return copy;
    }

    // A provider reports the same path several times, e.g., the coverage of files with the same package in different
    // modules if the coverage plugin did not find the source files
    private FileNode mergeSameProvider(final FileNode existing, final FileNode added, final FilteredLog log) {
        log.logError(
                "File '%s' is reported several times by the same provider (e.g., in different modules), "
                        + "merging the values",
                existing.getRelativePath());
        return (FileNode) existing.merge(added);
    }

    private FileNode merge(final FileNode existing, final FileNode added, final FilteredLog log) {
        var path = existing.getRelativePath();
        if (!existing.getName().equals(added.getName())) {
            log.logError(
                    "Skipping file '%s': the file names '%s' and '%s' do not match",
                    path, existing.getName(), added.getName());
            return existing;
        }

        NavigableSet<Metric> duplicates = existing.getValueMetrics();
        duplicates.retainAll(added.getValueMetrics());
        if (!duplicates.isEmpty()) {
            log.logError(
                    "Metrics %s of file '%s' are reported by several providers, using the worse values",
                    duplicates, path);
        }
        return (FileNode) existing.merge(added);
    }

    private String getFolder(final String path) {
        if (path.contains(SLASH)) {
            return StringUtils.substringBeforeLast(path, SLASH);
        }
        return StringUtils.EMPTY;
    }
}
