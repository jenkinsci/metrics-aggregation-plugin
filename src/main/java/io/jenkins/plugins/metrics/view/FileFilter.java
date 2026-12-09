package io.jenkins.plugins.metrics.view;

/**
 * A filter for the files of the metrics table, e.g., all files or the source files only.
 *
 * @author Ullrich Hafner
 */
public final class FileFilter {
    private final String id;
    private final String label;
    private final long count;

    /**
     * Creates a new {@link FileFilter}.
     *
     * @param id the ID of the filter
     * @param label the human-readable label of the filter
     * @param count the number of files that match the filter
     */
    FileFilter(final String id, final String label, final long count) {
        this.id = id;
        this.label = label;
        this.count = count;
    }

    public String getId() {
        return id;
    }

    public String getLabel() {
        return label;
    }

    public long getCount() {
        return count;
    }

    @Override
    public String toString() {
        return id + ": " + count;
    }
}
