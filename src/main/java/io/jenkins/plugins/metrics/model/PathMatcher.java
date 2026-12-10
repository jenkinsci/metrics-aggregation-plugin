package io.jenkins.plugins.metrics.model;

import edu.hm.hafner.util.FilteredLog;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Matches the paths of the files of different providers that are relative to different folders. The paths of the
 * coverage plugin are relative to the source folders if the coverage plugin did not find the source files (e.g.,
 * {@code edu/hm/Foo.java}), the paths of the forensics plugin are relative to the root of the repository, and the paths
 * of the warnings plugin are relative to the workspace (e.g., {@code module/src/main/java/edu/hm/Foo.java}). A short path
 * of one provider is replaced by a longer path of another provider if the longer path ends with the short path.
 *
 * <p>Rules:</p>
 * <ul>
 *     <li>Only paths with at least one folder are matched, so that a file name like {@code pom.xml} is not mapped
 *     to the file of a module.</li>
 *     <li>A path that is reported by another provider in the same way is not changed.</li>
 *     <li>Paths of the same provider are never candidates: if a provider reports both paths, these are different
 *     files.</li>
 *     <li>Candidates that are a suffix of another candidate describe the same file (with paths that are relative to
 *     different folders), the longest path is used.</li>
 *     <li>If there are several candidates left (e.g., the same file in different modules), the path is not changed
 *     and an error is logged.</li>
 * </ul>
 *
 * @author Ullrich Hafner
 */
class PathMatcher {
    private static final char SLASH = '/';

    private final List<Set<String>> pathsOfProviders;
    private final Map<String, Set<String>> pathsBySuffix = new HashMap<>();
    private final Map<String, Set<Integer>> providersByPath = new HashMap<>();

    /**
     * Creates a new {@link PathMatcher} for the specified paths.
     *
     * @param pathsOfProviders the normalized paths of the files, one set for each provider
     */
    PathMatcher(final List<Set<String>> pathsOfProviders) {
        this.pathsOfProviders = List.copyOf(pathsOfProviders);

        for (int provider = 0; provider < pathsOfProviders.size(); provider++) {
            for (String path : pathsOfProviders.get(provider)) {
                providersByPath.computeIfAbsent(path, key -> new TreeSet<>()).add(provider);
                indexSuffixes(path);
            }
        }
    }

    private void indexSuffixes(final String path) {
        for (int index = path.indexOf(SLASH); index >= 0; index = path.indexOf(SLASH, index + 1)) {
            pathsBySuffix
                    .computeIfAbsent(path.substring(index + 1), key -> new TreeSet<>())
                    .add(path);
        }
    }

    /**
     * Returns the path that should be used for the specified file of a provider.
     *
     * @param provider the index of the provider that reports the file
     * @param path the normalized path of the file
     * @param log the logger for messages and errors
     * @return the longer path of another provider if there is exactly one matching file, otherwise the path itself
     */
    String match(final int provider, final String path, final FilteredLog log) {
        if (path.indexOf(SLASH) < 0 || isReportedByOtherProvider(provider, path)) {
            return path;
        }

        var ownPaths = pathsOfProviders.get(provider);
        var candidates = pathsBySuffix.getOrDefault(path, Set.of()).stream()
                .filter(candidate -> !ownPaths.contains(candidate))
                .collect(Collectors.toCollection(TreeSet::new));
        var files = candidates.stream()
                .filter(candidate -> !isSuffixOfOtherCandidate(candidate, candidates))
                .collect(Collectors.toCollection(TreeSet::new));

        if (files.isEmpty()) {
            return path;
        }
        if (files.size() > 1) {
            log.logError("Path '%s' matches several files, keeping the path: %s", path, files);
            return path;
        }
        var match = files.first();
        log.logInfo("Mapping path '%s' to '%s'", path, match);
        return match;
    }

    private boolean isReportedByOtherProvider(final int provider, final String path) {
        return providersByPath.getOrDefault(path, Set.of()).stream().anyMatch(other -> other != provider);
    }

    private boolean isSuffixOfOtherCandidate(final String candidate, final Set<String> candidates) {
        return candidates.stream()
                .anyMatch(other -> other.length() > candidate.length() && other.endsWith(SLASH + candidate));
    }
}
