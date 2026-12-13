package io.jenkins.plugins.metrics.model;

import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.coverage.PackageNode;
import edu.hm.hafner.util.FilteredLog;
import edu.hm.hafner.util.TreeString;
import edu.hm.hafner.util.VisibleForTesting;
import hudson.model.Run;
import io.jenkins.plugins.util.JenkinsFacade;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;

/**
 * Aggregates the trees of all {@link MetricsProvider providers} into a single tree. The files of the individual trees
 * are matched by their normalized relative paths, so all providers need to report paths relative to the workspace. The
 * aggregated tree uses the folders of the files as packages. The actual packages of the files (e.g., the Java packages
 * reported by the coverage plugin) are provided separately, see {@link Aggregation#packages()}.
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
    private static final int MAX_MAPPINGS = 20;
    private static final String UNKNOWN_PACKAGE = "-";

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
     * @return the aggregated tree and the values of its folders
     */
    public Aggregation aggregate(final Run<?, ?> run, final FilteredLog log) {
        var providers = getProviders();
        List<FilteredLog> logs = new ArrayList<>();
        List<Node> trees = new ArrayList<>();
        for (MetricsProvider provider : providers) {
            var providerLog = new FilteredLog(StringUtils.EMPTY);
            trees.add(provider.createTree(run, providerLog));
            logs.add(providerLog);
        }
        var names = providers.stream().map(MetricsProvider::getDisplayName).toList();
        List<Map<String, String>> paths = new ArrayList<>();
        Map<String, String> packages = new TreeMap<>();
        var tree = aggregate(run.getParent().getDisplayName(), names, trees, logs, paths, packages, log);

        var folderValues = new FolderValues();
        for (int provider = 0; provider < providers.size(); provider++) {
            folderValues =
                    folderValues.merge(providers.get(provider).createFolderValues(run, paths.get(provider), log));
        }
        folderValues.getValues(FolderValues.ROOT).forEach(tree::replaceValue);
        return new Aggregation(tree, folderValues, packages);
    }

    /**
     * Aggregates the specified trees into a single tree. The files of the trees are matched by their normalized
     * relative paths. The names of the trees are used to identify the trees in the log messages.
     *
     * @param name the name of the aggregated tree
     * @param trees the trees to aggregate
     * @param log the logger for messages and errors
     * @return the aggregated tree
     */
    public ModuleNode aggregate(final String name, final List<? extends Node> trees, final FilteredLog log) {
        return aggregate(
                name,
                trees.stream().map(Node::getName).toList(),
                trees,
                trees.stream().map(tree -> new FilteredLog(StringUtils.EMPTY)).toList(),
                new ArrayList<>(),
                new TreeMap<>(),
                log);
    }

    private ModuleNode aggregate(
            final String name,
            final List<String> names,
            final List<? extends Node> trees,
            final List<FilteredLog> providerLogs,
            final List<Map<String, String>> paths,
            final Map<String, String> packages,
            final FilteredLog log) {
        var packagesOfTrees = trees.stream()
                .map(tree ->
                        tree.getAllFileNodes().stream().map(this::getPackage).toList())
                .toList();
        var normalizedTrees = trees.stream()
                .map(tree -> tree.getAllFileNodes().stream()
                        .map(this::createNormalizedCopy)
                        .toList())
                .toList();
        var pathsOfProviders = normalizedTrees.stream()
                .map(files -> files.stream().map(FileNode::getRelativePath).collect(Collectors.toSet()))
                .toList();
        var matcher = new PathMatcher(pathsOfProviders);

        Map<String, FileNode> files = new TreeMap<>();
        for (int provider = 0; provider < normalizedTrees.size(); provider++) {
            var filesOfTree = normalizedTrees.get(provider);
            var mappings = mapPaths(matcher, provider, filesOfTree, log);
            var prefix = PathPrefix.find(mappings);
            int prefixed = 0;
            Map<String, FileNode> filesOfProvider = new TreeMap<>();
            Map<String, String> pathsOfProvider = new TreeMap<>();
            for (int index = 0; index < filesOfTree.size(); index++) {
                var file = filesOfTree.get(index);
                var original = file.getRelativePath();
                var path = mappings.getOrDefault(original, original);
                if (prefix.isPresent()
                        && !mappings.containsKey(original)
                        && !pathsOfProviders.get(provider).contains(prefix.get() + original)) {
                    path = prefix.get() + original;
                    prefixed++;
                }
                pathsOfProvider.put(original, path);
                var finalPath = path;
                packagesOfTrees
                        .get(provider)
                        .get(index)
                        .ifPresent(packageName -> packages.putIfAbsent(finalPath, packageName));
                file.setRelativePath(TreeString.valueOf(path));
                filesOfProvider.merge(path, file, (existing, added) -> mergeSameProvider(existing, added, log));
            }
            if (prefix.isPresent()) {
                logPrefix(names.get(provider), filesOfTree.size(), mappings.size(), prefix.get(), prefixed, log);
            } else {
                logProvider(names.get(provider), filesOfTree.size(), mappings, log);
            }
            logProviderMessages(providerLogs.get(provider), log);
            paths.add(pathsOfProvider);
            filesOfProvider.forEach(
                    (path, file) -> files.merge(path, file, (existing, added) -> merge(existing, added, log)));
        }

        var root = new ModuleNode(name);
        files.forEach(
                (path, file) -> root.findOrCreatePackageNode(getFolder(path)).addChild(file));
        log.logInfo("Aggregated %d files of %d providers", files.size(), trees.size());
        return root;
    }

    // Maps the paths of the provider to the paths of the other providers, unchanged paths are not part of the result
    private Map<String, String> mapPaths(
            final PathMatcher matcher, final int provider, final List<FileNode> files, final FilteredLog log) {
        Map<String, String> mappings = new TreeMap<>();
        for (FileNode file : files) {
            var original = file.getRelativePath();
            var path = matcher.match(provider, original, log);
            if (!path.equals(original)) {
                mappings.put(original, path);
            }
        }
        return mappings;
    }

    // Logs a summary for each provider, the mapped paths are limited so that the log stays readable
    private void logProvider(
            final String name, final int size, final Map<String, String> mappings, final FilteredLog log) {
        if (mappings.isEmpty()) {
            log.logInfo("-> %s: %d files", name, size);
            return;
        }
        log.logInfo("-> %s: %d files, mapped %d paths to the paths of other providers:", name, size, mappings.size());
        mappings.entrySet().stream()
                .limit(MAX_MAPPINGS)
                .forEach(entry -> log.logInfo("   %s -> %s", entry.getKey(), entry.getValue()));
        if (mappings.size() > MAX_MAPPINGS) {
            log.logInfo("   ... and %d more", mappings.size() - MAX_MAPPINGS);
        }
    }

    // If all paths got the same prefix, the individual mappings do not provide additional information
    private void logPrefix(
            final String name,
            final int size,
            final int mapped,
            final String prefix,
            final int prefixed,
            final FilteredLog log) {
        log.logInfo(
                "-> %s: %d files, mapped %d paths to the paths of other providers by adding the prefix '%s'",
                name, size, mapped, prefix);
        if (prefixed > 0) {
            log.logInfo("   added the prefix to the %d other paths as well", prefixed);
        }
    }

    // The messages of a provider are shown below the summary of the provider
    private void logProviderMessages(final FilteredLog providerLog, final FilteredLog log) {
        providerLog.getInfoMessages().forEach(message -> log.logInfo("   %s", message));
        providerLog.getErrorMessages().stream().filter(StringUtils::isNotBlank).forEach(log::logError);
    }

    // The package of a file is the name of its parent if the provider uses packages (e.g., the coverage plugin)
    private Optional<String> getPackage(final FileNode file) {
        if (file.hasParent() && file.getParent() instanceof PackageNode packageNode) {
            return Optional.of(packageNode.getName())
                    .filter(StringUtils::isNotBlank)
                    .filter(name -> !UNKNOWN_PACKAGE.equals(name));
        }
        return Optional.empty();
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
