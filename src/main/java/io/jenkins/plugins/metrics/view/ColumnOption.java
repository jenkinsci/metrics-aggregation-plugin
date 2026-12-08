package io.jenkins.plugins.metrics.view;

/**
 * A column of the metrics table that can be shown or hidden by the user.
 *
 * @author Ullrich Hafner
 */
public final class ColumnOption {
    private final String name;
    private final String label;
    private final boolean visibleByDefault;

    /**
     * Creates a new {@link ColumnOption}.
     *
     * @param name the name of the column (see {@code columns.name} of DataTables)
     * @param label the label of the column
     * @param visibleByDefault determines whether the column is visible by default
     */
    ColumnOption(final String name, final String label, final boolean visibleByDefault) {
        this.name = name;
        this.label = label;
        this.visibleByDefault = visibleByDefault;
    }

    public String getName() {
        return name;
    }

    public String getLabel() {
        return label;
    }

    public boolean isVisibleByDefault() {
        return visibleByDefault;
    }

    @Override
    public String toString() {
        return name;
    }
}
