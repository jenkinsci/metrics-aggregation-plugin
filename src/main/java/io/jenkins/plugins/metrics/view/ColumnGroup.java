package io.jenkins.plugins.metrics.view;

import java.util.List;

/**
 * A group of columns of the metrics table that is shown in the dialog to select the visible columns.
 *
 * @author Ullrich Hafner
 */
public final class ColumnGroup {
    private final String id;
    private final String displayName;
    private final List<ColumnOption> columns;

    /**
     * Creates a new {@link ColumnGroup}.
     *
     * @param id the ID of the group
     * @param displayName the human-readable name of the group
     * @param columns the columns of the group
     */
    ColumnGroup(final String id, final String displayName, final List<ColumnOption> columns) {
        this.id = id;
        this.displayName = displayName;
        this.columns = List.copyOf(columns);
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public List<ColumnOption> getColumns() {
        return columns;
    }

    @Override
    public String toString() {
        return id + ": " + columns;
    }
}
