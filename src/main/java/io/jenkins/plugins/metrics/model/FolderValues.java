package io.jenkins.plugins.metrics.model;

import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Value;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The values of the folders of the aggregated tree for metrics where the value of a folder is not the aggregation of
 * the values of its files, e.g., the number of distinct authors: an author is counted in every file that has been
 * changed. The folders are identified by their path in the aggregated tree, the root of the project is the empty
 * path {@link #ROOT}.
 *
 * @author Ullrich Hafner
 */
public final class FolderValues {
    /** The path of the root folder of the project. */
    public static final String ROOT = "";

    private final Map<String, List<Value>> values;

    /**
     * Creates empty {@link FolderValues}.
     */
    public FolderValues() {
        this(Map.of());
    }

    /**
     * Creates new {@link FolderValues}.
     *
     * @param values the values of each folder, the key is the path of the folder
     */
    public FolderValues(final Map<String, ? extends Collection<Value>> values) {
        Map<String, List<Value>> copy = new HashMap<>();
        values.forEach((folder, folderValues) -> copy.put(folder, List.copyOf(folderValues)));
        this.values = Map.copyOf(copy);
    }

    /**
     * Returns whether there are no values.
     *
     * @return {@code true} if there are no values, {@code false} otherwise
     */
    public boolean isEmpty() {
        return values.isEmpty();
    }

    /**
     * Returns the values of the specified folder.
     *
     * @param folder the path of the folder
     * @return the values of the folder, an empty list if there are no values for this folder
     */
    public List<Value> getValues(final String folder) {
        return values.getOrDefault(folder, List.of());
    }

    /**
     * Returns the value of the specified metric for the specified folder.
     *
     * @param folder the path of the folder
     * @param metric the metric to get the value for
     * @return the value, or an empty {@link Optional} if there is no such value for this folder
     */
    public Optional<Value> getValue(final String folder, final Metric metric) {
        return getValues(folder).stream()
                .filter(value -> value.getMetric() == metric)
                .findAny();
    }

    /**
     * Returns new {@link FolderValues} that contain the values of this instance and of the specified instance. Since
     * each metric is provided by exactly one provider, a value of the other instance replaces a value of the same
     * metric of this instance.
     *
     * @param other the values to add
     * @return the combined values
     */
    public FolderValues merge(final FolderValues other) {
        Map<String, Map<Metric, Value>> merged = new HashMap<>();
        addAll(merged, values);
        addAll(merged, other.values);
        Map<String, Collection<Value>> result = new HashMap<>();
        merged.forEach((folder, folderValues) -> result.put(folder, folderValues.values()));
        return new FolderValues(result);
    }

    private void addAll(final Map<String, Map<Metric, Value>> merged, final Map<String, List<Value>> additional) {
        additional.forEach((folder, folderValues) ->
                folderValues.forEach(value -> merged.computeIfAbsent(folder, key -> new EnumMap<>(Metric.class))
                        .put(value.getMetric(), value)));
    }
}
