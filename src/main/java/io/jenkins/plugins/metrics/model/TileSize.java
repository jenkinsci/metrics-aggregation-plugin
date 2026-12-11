package io.jenkins.plugins.metrics.model;

/**
 * The size of a tile in the grid of the trend dashboard, given as the number of columns and rows the tile spans.
 *
 * @author Ullrich Hafner
 */
public enum TileSize {
    /** A tile that spans one column and one row. */
    SMALL(1, 1),
    /** A tile that spans two columns and one row. */
    WIDE(2, 1),
    /** A tile that spans two columns and two rows. */
    LARGE(2, 2);

    private final int columns;
    private final int rows;

    TileSize(final int columns, final int rows) {
        this.columns = columns;
        this.rows = rows;
    }

    /**
     * Returns the number of columns of the grid that the tile spans.
     *
     * @return the number of columns
     */
    public int getColumns() {
        return columns;
    }

    /**
     * Returns the number of rows of the grid that the tile spans.
     *
     * @return the number of rows
     */
    public int getRows() {
        return rows;
    }
}
