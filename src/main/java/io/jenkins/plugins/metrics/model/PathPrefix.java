package io.jenkins.plugins.metrics.model;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Detects the folder that has been added to the paths of a provider by the {@link PathMatcher}. If all mapped paths of
 * a provider got the same prefix (e.g., {@code module/} if the repository has been checked out into a subfolder of
 * the workspace), then this prefix is the folder of the files of the provider relative to the workspace. It can be
 * added to the paths of the other files of the provider as well, which have no counterpart in the other providers.
 *
 * @author Ullrich Hafner
 */
public final class PathPrefix {
    /** The minimum number of mapped paths that are required to detect a prefix. */
    static final int MIN_MAPPINGS = 3;

    private PathPrefix() {
        // prevents instantiation
    }

    /**
     * Returns the prefix that has been added to all mapped paths.
     *
     * @param mappings the mapped paths: the original path is the key, the mapped path the value
     * @return the common prefix, or an empty {@link Optional} if there are not enough mappings or if the prefixes of
     *         the mappings are different
     */
    public static Optional<String> find(final Map<String, String> mappings) {
        if (mappings.size() < MIN_MAPPINGS) {
            return Optional.empty();
        }
        Set<String> prefixes = mappings.entrySet().stream()
                .filter(entry -> entry.getValue().endsWith("/" + entry.getKey()))
                .map(entry -> entry.getValue()
                        .substring(0, entry.getValue().length() - entry.getKey().length()))
                .collect(Collectors.toSet());
        if (prefixes.size() == 1 && isSuffixOfAll(mappings)) {
            return prefixes.stream().findFirst();
        }
        return Optional.empty();
    }

    private static boolean isSuffixOfAll(final Map<String, String> mappings) {
        return mappings.entrySet().stream().allMatch(entry -> entry.getValue().endsWith("/" + entry.getKey()));
    }
}
