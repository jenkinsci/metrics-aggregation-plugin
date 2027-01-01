/* global jQuery3, dialog */
/**
 * Dialog to select the visible columns of a table, see columns-dialog.jelly. The dialog shows the columns in groups:
 * each group can be toggled as a whole, the presets show the default columns or all columns. The visibility of the
 * columns is stored by DataTables (see TableConfiguration#stateSave). The button that opens the dialog is shown next to
 * the search field of the table.
 */
jQuery3(document).ready(function ($) {
    const template = document.getElementById('metrics-columns-template');
    const button = document.getElementById('metrics-columns-button');
    if (!template || !button) {
        return;
    }
    const table = $('#' + template.dataset.table);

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
        content.appendChild(template.content.cloneNode(true));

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
     * Preserves the stored state of the columns that are not part of this table: the columns depend on the available
     * metrics, so the selection of the other columns would be lost otherwise.
     */
    table.on('stateSaveParams.dt', function (_event, settings, state) {
        const loaded = settings.oLoadedState;
        if (loaded && loaded.columns) {
            const names = new Set(state.columns.map(column => column.name));
            state.columns.push(...loaded.columns.filter(column => column.name && !names.has(column.name)));
        }
    });

    table.on('init.dt', function () {
        const controls = document.getElementById('metrics-columns-controls');
        const search = table.DataTable().table().container().querySelector('.dt-search');
        if (controls && search) {
            search.before(controls);
            search.parentElement.classList.add('metrics-columns-toolbar');
            controls.hidden = false;
        }
    });

    button.addEventListener('click', () => {
        dialog.modal(createContent(table.DataTable()), {
            title: template.dataset.title,
            maxWidth: '800px'
        });
    });
});
