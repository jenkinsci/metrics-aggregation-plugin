/* global jQuery3 */
/**
 * Selects the visible columns of the metrics table by a group of columns: the default metrics, the metrics of a
 * provider, or all metrics. If the user toggles individual columns (using the column visibility button), then the
 * group 'custom' is shown. The visibility of the columns is stored by DataTables (see TableConfiguration#stateSave).
 */
jQuery3(document).ready(function ($) {
    const TABLE_SELECTOR = '#metrics-files';
    const COLUMNS_SELECT_SELECTOR = '#metrics-columns-select';
    const ALWAYS_VISIBLE = 'always-visible';
    const COMMON_COLUMN = 'metrics-common';
    const DEFAULT_COLUMN = 'metrics-default';
    const PROVIDER_PREFIX = 'metrics-provider-';
    const DEFAULT_GROUP = 'default';
    const ALL_GROUP = 'all';
    const CUSTOM_GROUP = 'custom';

    const select = document.querySelector(COLUMNS_SELECT_SELECTOR);
    const table = $(TABLE_SELECTOR);
    if (!select || table.length === 0) {
        return;
    }

    /**
     * Determines whether a column belongs to the specified group of columns.
     *
     * @param {Element} header the header cell of the column
     * @param {String} group the group of columns
     * @return {Boolean} true if the column is visible in the group, false otherwise
     */
    function isVisibleInGroup(header, group) {
        const classes = header.classList;
        if (classes.contains(ALWAYS_VISIBLE) || classes.contains(COMMON_COLUMN) || group === ALL_GROUP) {
            return true;
        }
        if (group === DEFAULT_GROUP) {
            return classes.contains(DEFAULT_COLUMN);
        }
        return classes.contains(PROVIDER_PREFIX + group);
    }

    /**
     * Shows the columns of the specified group and hides all other columns.
     *
     * @param {Object} dataTable the DataTables API instance
     * @param {String} group the group of columns
     */
    function showGroup(dataTable, group) {
        dataTable.columns().every(function () {
            const visible = isVisibleInGroup(this.header(), group);
            if (this.visible() !== visible) {
                this.visible(visible, false);
            }
        });
        dataTable.columns.adjust().draw(false);
    }

    /**
     * Finds the group of columns that matches the currently visible columns.
     *
     * @param {Object} dataTable the DataTables API instance
     * @return {String} the matching group, or 'custom' if no group matches
     */
    function findGroup(dataTable) {
        const groups = Array.from(select.options)
            .map(option => option.value)
            .filter(value => value !== CUSTOM_GROUP);
        const columns = dataTable.columns().indexes().toArray().map(index => dataTable.column(index));

        return groups.find(group => columns.every(
            column => column.visible() === isVisibleInGroup(column.header(), group))) || CUSTOM_GROUP;
    }

    function bindSelect(dataTable) {
        select.value = findGroup(dataTable);
        select.addEventListener('change', function () {
            if (select.value !== CUSTOM_GROUP) {
                showGroup(dataTable, select.value);
            }
        });
        table.on('column-visibility.dt', function () {
            select.value = findGroup(dataTable);
        });
    }

    if ($.fn.dataTable.isDataTable(table)) {
        bindSelect(table.DataTable());
    }
    else {
        table.on('init.dt', function () {
            bindSelect(table.DataTable());
        });
    }
});
