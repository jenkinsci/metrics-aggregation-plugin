package io.jenkins.plugins.metrics.model;

import edu.hm.hafner.coverage.ModuleNode;

/**
 * The result of the aggregation of the metrics of all providers.
 *
 * @param tree the aggregated tree, its root contains the values of the project
 * @param folderValues the values of the folders that are not the aggregation of the values of their files
 * @author Ullrich Hafner
 */
public record Aggregation(ModuleNode tree, FolderValues folderValues) {}
