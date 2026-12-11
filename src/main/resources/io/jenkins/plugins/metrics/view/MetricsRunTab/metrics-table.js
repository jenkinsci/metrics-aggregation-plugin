/* global jQuery3, dialog */
/**
 * Controls of the metrics table:
 * <ul>
 *   <li>A filter for the files (all files, source files, files with warnings). The selected filter is stored in the
 *   local storage of the browser. The URL parameter 'filter' (e.g., the links of the overview) selects a filter as
 *   well.</li>
 *   <li>A dialog to select the visible columns of the metrics table. The dialog shows the columns in groups: each
 *   group can be toggled as a whole, the presets show the default columns or all columns. The visibility of the
 *   columns is stored by DataTables (see TableConfiguration#stateSave).</li>
 * </ul>
 */
jQuery3(document).ready(function ($) {
    const TABLE_ID = 'metrics-files';
    const FILTER_STORAGE_KEY = 'jenkins-metrics-aggregation-files-filter';
    const ROW_PROPERTIES = {source: 'sourceFile', warnings: 'withWarnings'};

    const table = $('#' + TABLE_ID);
    if (table.length === 0) {
        return;
    }

    /**
     * Returns the specified filter if it is an enabled option of the specified select box.
     *
     * @param {HTMLSelectElement} select the select box with the filters
     * @param {String|null} filter the filter to check
     * @return {String|undefined} the filter, or undefined if it is not a valid option
     */
    function getValidFilter(select, filter) {
        const option = Array.from(select.options).find(o => o.value === filter && !o.disabled);
        return option ? option.value : undefined;
    }

    /**
     * Returns the stored filter if it is an enabled option of the specified select box.
     *
     * @param {HTMLSelectElement} select the select box with the filters
     * @return {String|undefined} the stored filter, or undefined if there is no valid stored filter
     */
    function getStoredFilter(select) {
        try {
            return getValidFilter(select, localStorage.getItem(FILTER_STORAGE_KEY));
        }
        catch (ignore) {
            return undefined;
        }
    }

    /**
     * Returns the filter of the URL parameter 'filter' if it is an enabled option of the specified select box.
     *
     * @param {HTMLSelectElement} select the select box with the filters
     * @return {String|undefined} the filter of the URL, or undefined if there is no valid filter in the URL
     */
    function getRequestedFilter(select) {
        return getValidFilter(select, new URLSearchParams(window.location.search).get('filter'));
    }

    function storeFilter(filter) {
        try {
            localStorage.setItem(FILTER_STORAGE_KEY, filter);
        }
        catch (ignore) {
            // the local storage is not available, the filter is not stored
        }
    }

    /**
     * Filters the rows of the metrics table by the selected filter.
     */
    function initializeFilesFilter() {
        const select = document.getElementById('metrics-files-filter');
        if (!select) {
            return;
        }
        const requested = getRequestedFilter(select);
        if (requested) {
            storeFilter(requested);
        }
        select.value = requested || getStoredFilter(select) || select.dataset.default;

        $.fn.dataTable.ext.search.push(function (settings, _searchData, _index, rowData) {
            if (settings.nTable.id !== TABLE_ID) {
                return true;
            }
            const property = ROW_PROPERTIES[select.value];
            return property === undefined || rowData[property] === true;
        });

        select.addEventListener('change', () => {
            storeFilter(select.value);
            table.DataTable().draw();
        });
        if ($.fn.dataTable.isDataTable(table)) {
            table.DataTable().draw();
        }
    }

    /**
     * Returns the column with the specified name.
     *
     * @param {Object} dataTable the DataTables API instance
     * @param {String} name the name of the column
     * @return {Object} the DataTables API instance of the column
     */
    function getColumn(dataTable, name) {
        return dataTable.column(name + ':name');
    }

    /**
     * Shows or hides the columns of the specified checkboxes.
     *
     * @param {Object} dataTable the DataTables API instance
     * @param {Array<HTMLInputElement>} checkboxes the checkboxes of the columns
     */
    function applyVisibility(dataTable, checkboxes) {
        checkboxes.forEach(checkbox => {
            const column = getColumn(dataTable, checkbox.dataset.column);
            if (column.visible() !== checkbox.checked) {
                column.visible(checkbox.checked, false);
            }
        });
        dataTable.columns.adjust().draw(false);
    }

    /**
     * Updates the checkboxes of the groups: a group is checked if all of its columns are visible, and indeterminate if
     * some of its columns are visible.
     *
     * @param {HTMLElement} content the content of the dialog
     */
    function updateGroups(content) {
        content.querySelectorAll('[data-group-toggle]').forEach(toggle => {
            const checkboxes = getGroupCheckboxes(content, toggle.dataset.groupToggle);
            const visible = checkboxes.filter(checkbox => checkbox.checked).length;
            toggle.checked = visible === checkboxes.length;
            toggle.indeterminate = visible > 0 && visible < checkboxes.length;
        });
    }

    function getGroupCheckboxes(content, group) {
        return Array.from(content.querySelectorAll('fieldset[data-group="' + group + '"] [data-column]'));
    }

    /**
     * Creates the content of the dialog from the template. The checkboxes show the current visibility of the columns.
     *
     * @param {Object} dataTable the DataTables API instance
     * @return {HTMLElement} the content of the dialog
     */
    function createContent(dataTable) {
        const content = document.createElement('div');
        content.appendChild(getTemplate().content.cloneNode(true));

        const checkboxes = Array.from(content.querySelectorAll('[data-column]'));
        checkboxes.forEach(checkbox => {
            checkbox.checked = getColumn(dataTable, checkbox.dataset.column).visible();
            checkbox.addEventListener('change', () => {
                applyVisibility(dataTable, [checkbox]);
                updateGroups(content);
            });
        });
        content.querySelectorAll('[data-group-toggle]').forEach(toggle => {
            toggle.addEventListener('change', () => {
                const groupCheckboxes = getGroupCheckboxes(content, toggle.dataset.groupToggle);
                groupCheckboxes.forEach(checkbox => {
                    checkbox.checked = toggle.checked;
                });
                applyVisibility(dataTable, groupCheckboxes);
                updateGroups(content);
            });
        });
        content.querySelectorAll('[data-preset]').forEach(preset => {
            preset.addEventListener('click', () => {
                const showAll = preset.dataset.preset === 'all';
                checkboxes.forEach(checkbox => {
                    checkbox.checked = showAll || checkbox.dataset.default === 'true';
                });
                applyVisibility(dataTable, checkboxes);
                updateGroups(content);
            });
        });
        updateGroups(content);

        return content;
    }

    /**
     * Opens the dialog to select the visible columns if the user clicks the columns button.
     */
    function initializeColumnsDialog() {
        const button = document.getElementById('metrics-columns-button');
        if (!button) {
            return;
        }
        button.addEventListener('click', () => {
            dialog.modal(createContent(table.DataTable()), {
                title: getTemplate().dataset.title,
                maxWidth: '800px'
            });
        });
    }

    function getTemplate() {
        return document.getElementById('metrics-columns-template');
    }

    initializeFilesFilter();
    initializeColumnsDialog();
});
