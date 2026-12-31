/* global jQuery3 */
/**
 * Controls of the methods table:
 * <ul>
 *   <li>The button to select the visible columns is shown next to the search field of the table.</li>
 *   <li>The state of the table (e.g., the visible columns) is shared by all files. The search text and the current
 *   page are not stored, since they would hide the methods of the next file.</li>
 * </ul>
 */
jQuery3(document).ready(function ($) {
    const table = $('#insights-methods');

    table.on('init.dt', function () {
        const controls = document.getElementById('insights-methods-controls');
        const search = table.DataTable().table().container().querySelector('.dt-search');
        if (controls && search) {
            search.before(controls);
            search.parentElement.classList.add('insights-methods__toolbar');
            controls.hidden = false;
        }
    });

    table.on('stateSaveParams.dt', function (_event, _settings, state) {
        state.start = 0;
        state.search.search = '';
    });
});
