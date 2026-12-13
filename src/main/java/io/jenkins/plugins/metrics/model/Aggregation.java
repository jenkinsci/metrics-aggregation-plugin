package io.jenkins.plugins.metrics.model;

import edu.hm.hafner.coverage.ModuleNode;
import java.util.Map;

/**
 * The result of the aggregation of the metrics of all providers.
 *
 * @param tree the aggregated tree, its root contains the values of the project
 * @param folderValues the values of the folders that are not the aggregation of the values of their files
 * @param packages the packages of the files (e.g., the Java packages reported by the coverage plugin), mapped by the
 *         relative path of the file in the aggregated tree; files without a package are not part of the map
 * @author Ullrich Hafner
 */
public record Aggregation(ModuleNode tree, FolderValues folderValues, Map<String, String> packages) {
    /**
     * Creates a new {@link Aggregation}.
     *
     * @param tree the aggregated tree, its root contains the values of the project
     * @param folderValues the values of the folders that are not the aggregation of the values of their files
     * @param packages the packages of the files, mapped by the relative path of the file
     */
    public Aggregation {
        packages = Map.copyOf(packages);
    }

    /**
     * Creates a new {@link Aggregation} for files without packages.
     *
     * @param tree the aggregated tree, its root contains the values of the project
     * @param folderValues the values of the folders that are not the aggregation of the values of their files
     */
    public Aggregation(final ModuleNode tree, final FolderValues folderValues) {
        this(tree, folderValues, Map.of());
    }
}
