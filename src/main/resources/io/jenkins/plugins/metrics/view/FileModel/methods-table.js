/* global jQuery3 */
/**
 * The state of the methods table (e.g., the visible columns) is shared by all files. The search text and the current
 * page are not stored, since they would hide the methods of the next file.
 */
jQuery3(document).ready(function ($) {
    $('#insights-methods').on('stateSaveParams.dt', function (_event, _settings, state) {
        state.start = 0;
        state.search.search = '';
    });
});
