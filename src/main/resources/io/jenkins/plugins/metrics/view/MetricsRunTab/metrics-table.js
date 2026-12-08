/* global jQuery3, dialog */
/**
 * Opens a dialog to select the visible columns of the metrics table. The dialog shows the columns in groups: each
 * group can be toggled as a whole, the presets show the default columns or all columns. The visibility of the columns
 * is stored by DataTables (see TableConfiguration#stateSave).
 */
jQuery3(document).ready(function ($) {
    const table = $('#metrics-files');
    const button = document.getElementById('metrics-columns-button');
    const template = document.getElementById('metrics-columns-template');
    if (table.length === 0 || !button || !template) {
        return;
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

    button.addEventListener('click', () => {
        dialog.modal(createContent(table.DataTable()), {
            title: template.dataset.title,
            maxWidth: '800px'
        });
    });
});
