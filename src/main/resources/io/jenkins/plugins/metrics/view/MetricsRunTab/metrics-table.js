/* global jQuery3, dialog, MetricsExpression, insightsColors, insightsFiles */
/**
 * Controls of the metrics table:
 * <ul>
 *   <li>A filter for the files (all files, source files, files with warnings). The selected filter is stored in the
 *   local storage of the browser. The URL parameter 'filter' (e.g., the links of the overview) selects a filter as
 *   well.</li>
 *   <li>A filter for the files by an expression on their metrics, e.g., {@code LOC > 100 and LINE < 50} (see
 *   metrics-expression.js). The expression is stored in the local storage of the browser. The URL parameter
 *   'expression' (e.g., the links of the histogram) sets an expression as well.</li>
 *   <li>Coverage values are shown with a bar that is colored between red, yellow, and green. The colors use the
 *   thresholds of the overview (see insights-colors.js).</li>
 *   <li>The outliers of absolute metrics (e.g., the lines of code or the warnings) are highlighted with a red badge:
 *   the files in the last bucket of the histogram of the metric (see MetricDistribution).</li>
 *   <li>The names of the files link to the details of the file (see FileModel).</li>
 *   <li>A dialog to select the visible columns of the metrics table. The dialog shows the columns in groups: each
 *   group can be toggled as a whole, the presets show the default columns or all columns. The visibility of the
 *   columns is stored by DataTables (see TableConfiguration#stateSave).</li>
 * </ul>
 */
jQuery3(document).ready(function ($) {
    const TABLE_ID = 'metrics-files';
    const FILTER_STORAGE_KEY = 'jenkins-metrics-aggregation-files-filter';
    const ROW_PROPERTIES = {source: 'sourceFile', warnings: 'withWarnings'};
    const EXPRESSION_STORAGE_KEY = 'jenkins-metrics-aggregation-files-expression';
    const NO_VALUE = '-'; // display value of a cell without value (MetricsTableModel.NO_VALUE)
    const EXPRESSION_DELAY = 250;
    const COVERAGE_ALPHA = '80'; // opacity of the coverage bars (hex), same as in the coverage plugin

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

    /**
     * Returns the value of the specified cell of a row.
     *
     * @param {Object} cell the cell of the row (a DetailedCell with the display and the sort value)
     * @return {Number|undefined} the value of the metric, or undefined if the file has no value for the metric
     */
    function getValue(cell) {
        if (!cell || cell.display === NO_VALUE) {
            return undefined;
        }
        return cell.sort;
    }

    function readStoredExpression() {
        try {
            return localStorage.getItem(EXPRESSION_STORAGE_KEY) || '';
        }
        catch (e) {
            return ''; // the local storage is not available
        }
    }

    /**
     * Returns the expression of the URL parameter 'expression'.
     *
     * @return {String|null} the expression of the URL, or null if the URL has no such parameter
     */
    function getRequestedExpression() {
        return new URLSearchParams(window.location.search).get('expression');
    }

    function storeExpression(expression) {
        try {
            localStorage.setItem(EXPRESSION_STORAGE_KEY, expression);
        }
        catch (e) {
            // the local storage is not available, the expression is not stored
        }
    }

    /**
     * Filters the rows of the metrics table by the expression of the user. While the user types an invalid
     * expression, the error is shown next to the input and the rows are filtered by the last valid expression.
     */
    function initializeExpressionFilter() {
        const input = document.getElementById('metrics-expression');
        if (!input) {
            return;
        }
        const container = input.closest('.metrics-expression');
        const error = document.getElementById('metrics-expression-error');
        const template = document.getElementById('metrics-expression-template');
        const clear = document.getElementById('metrics-expression-clear');
        const metrics = Array.from(template.content.querySelectorAll('[data-metric]'))
            .map(button => button.dataset.metric);
        let predicate = () => true;
        const pending = {timeout: null}; // the update of the table is delayed while the user types

        function showError(expressionError) {
            const key = 'error' + expressionError.key.charAt(0).toUpperCase() + expressionError.key.slice(1);
            const message = (input.dataset[key] || expressionError.message).replace('{0}', expressionError.detail);
            error.textContent = message;
            error.title = message;
            container.classList.add('metrics-expression--invalid');
            input.setAttribute('aria-invalid', 'true');
        }

        function clearError() {
            error.textContent = '';
            error.title = '';
            container.classList.remove('metrics-expression--invalid');
            input.removeAttribute('aria-invalid');
        }

        function update() {
            clear.hidden = input.value === '';
            storeExpression(input.value);
            try {
                predicate = MetricsExpression.parse(input.value, metrics);
                clearError();
            }
            catch (e) {
                if (!(e instanceof MetricsExpression.ExpressionError)) {
                    throw e;
                }
                showError(e);
                return;
            }
            if ($.fn.dataTable.isDataTable(table)) {
                table.DataTable().draw();
            }
        }

        $.fn.dataTable.ext.search.push(function (settings, _searchData, _index, rowData) {
            if (settings.nTable.id !== TABLE_ID) {
                return true;
            }
            return predicate(metric => getValue(rowData[metric]));
        });

        input.addEventListener('input', () => {
            clear.hidden = input.value === '';
            clearTimeout(pending.timeout);
            pending.timeout = setTimeout(update, EXPRESSION_DELAY);
        });

        function clearExpression() {
            clearTimeout(pending.timeout);
            input.value = '';
            update();
            input.focus();
        }

        clear.addEventListener('click', clearExpression);
        input.addEventListener('keydown', event => {
            if (event.key === 'Escape' && input.value !== '') {
                event.preventDefault();
                clearExpression();
            }
        });

        document.getElementById('metrics-expression-help').addEventListener('click', () => {
            const content = document.createElement('div');
            content.appendChild(template.content.cloneNode(true));
            content.querySelectorAll('[data-metric]').forEach(button => {
                button.addEventListener('click', () => insertMetric(button.dataset.metric));
            });
            dialog.modal(content, {title: template.dataset.title, maxWidth: '800px'});
        });

        // inserts the metric at the position of the cursor, the dialog stays open to insert several metrics
        function insertMetric(metric) {
            const start = input.selectionStart ?? input.value.length;
            const end = input.selectionEnd ?? start;
            const before = input.value.slice(0, start);
            const separator = before.length > 0 && !before.endsWith(' ') ? ' ' : '';
            const text = separator + metric + ' ';
            input.value = before + text + input.value.slice(end);
            const cursor = start + text.length;
            input.setSelectionRange(cursor, cursor);
            update();
        }

        const requested = getRequestedExpression();
        input.value = requested === null ? readStoredExpression() : requested;
        update();
    }

    /**
     * Links the names of the files to the details of the file. The links are not part of the data of the table, so
     * they do not affect the search. Only the cells of the current page are linked, each cell is linked once.
     */
    function initializeFileLinks() {
        function linkCells() {
            const dataTable = table.DataTable();
            dataTable.cells(null, 'fileName:name', {page: 'current'}).every(function () {
                const node = this.node();
                if (!node || node.dataset.fileLink) {
                    return;
                }
                const link = document.createElement('a');
                link.href = insightsFiles.getUrl(dataTable.row(this.index().row).data().fileId);
                link.append(...node.childNodes);
                node.replaceChildren(link);
                node.dataset.fileLink = 'true';
            });
        }

        table.on('draw.dt', linkCells);
        if ($.fn.dataTable.isDataTable(table)) {
            linkCells();
        }
    }

    /**
     * Shows the coverage values with a colored bar: the width of the bar is the coverage, the color is interpolated
     * between red, yellow, and green. Only the cells of the current page are colored, each cell is colored once.
     */
    function initializeCoverageColors() {
        const container = table.closest('[data-coverage-columns]');
        const columns = (container.data('coverage-columns') || '').toString().split(',').filter(Boolean);
        if (columns.length === 0) {
            return;
        }
        const colors = insightsColors.getColors();
        const thresholds = insightsColors.getCoverageThresholds();

        function createBar(text, value) {
            const percentage = Math.min(100, Math.max(0, value));
            const fill = insightsColors.getFillColor(percentage, thresholds, true, colors);
            const outer = document.createElement('div');
            outer.className = 'metrics-coverage-cell';
            const inner = document.createElement('div');
            inner.className = 'metrics-coverage-cell__bar';
            inner.style.backgroundImage = 'linear-gradient(90deg, ' + fill + COVERAGE_ALPHA + ' ' + percentage
                + '%, transparent ' + percentage + '%)';
            inner.textContent = text;
            outer.appendChild(inner);
            return outer;
        }

        function colorCells() {
            const dataTable = table.DataTable();
            columns.forEach(name => {
                dataTable.cells(null, name + ':name', {page: 'current'}).every(function () {
                    const node = this.node();
                    const value = getValue(this.data());
                    if (!node || node.dataset.coverageBar || value === undefined) {
                        return;
                    }
                    node.replaceChildren(createBar(node.textContent, value));
                    node.dataset.coverageBar = 'true';
                });
            });
        }

        table.on('draw.dt', colorCells);
        if ($.fn.dataTable.isDataTable(table)) {
            colorCells();
        }
    }

    /**
     * Highlights the outliers of the absolute metrics with a red badge: the values that are greater than or equal to
     * the threshold of the metric. Only the cells of the current page are highlighted, each cell is checked once.
     */
    function initializeOutliers() {
        const container = table.closest('[data-outlier-thresholds]');
        let thresholds = {};
        try {
            thresholds = JSON.parse(container.attr('data-outlier-thresholds') || '{}');
        }
        catch (e) {
            return; // no valid thresholds, nothing to highlight
        }
        const columns = Object.keys(thresholds);
        if (columns.length === 0) {
            return;
        }
        const red = insightsColors.getColors().red;

        function createBadge(text) {
            const outer = document.createElement('div');
            outer.className = 'metrics-coverage-cell';
            const inner = document.createElement('div');
            inner.className = 'metrics-coverage-cell__bar metrics-outlier-cell';
            inner.style.backgroundColor = red + COVERAGE_ALPHA;
            inner.textContent = text;
            outer.appendChild(inner);
            return outer;
        }

        function highlightCells() {
            const dataTable = table.DataTable();
            columns.forEach(name => {
                dataTable.cells(null, name + ':name', {page: 'current'}).every(function () {
                    const node = this.node();
                    if (!node || node.dataset.outlier) {
                        return;
                    }
                    node.dataset.outlier = 'checked';
                    const value = getValue(this.data());
                    if (value !== undefined && value >= thresholds[name]) {
                        node.replaceChildren(createBadge(node.textContent));
                        node.dataset.outlier = 'true';
                    }
                });
            });
        }

        table.on('draw.dt', highlightCells);
        if ($.fn.dataTable.isDataTable(table)) {
            highlightCells();
        }
    }

    initializeFileLinks();
    initializeFilesFilter();
    initializeExpressionFilter();
    initializeCoverageColors();
    initializeOutliers();
    initializeColumnsDialog();
});
