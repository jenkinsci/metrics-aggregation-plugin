/*
 * Selects the insights tab and the current view in the side panel. Jenkins core marks a run tab (and a side panel
 * task) as selected only if the current URL ends with the URL of the tab. The views of the insights tab are subpages
 * (e.g., .../insights/scatter), so the tab would not be selected. This script fixes the selection on the client side.
 *
 * Additionally, provides the links to the details of a file (see FileModel) for the scripts of the other views.
 */
const insightsFiles = {
    /**
     * Returns the URL of the details of the specified file.
     *
     * @param {String} id the ID of the file (see FileModel#createId)
     * @return {String} the URL
     */
    getUrl: function (id) {
        return document.querySelector('.insights-sidebar').dataset.tabUrl + '/file/' + encodeURIComponent(id) + '/';
    },

    /**
     * Opens the details of the selected file of a chart. If the user presses the control or command key, then a new
     * browser tab is opened (same behavior as a link).
     *
     * @param {Object} params the parameters of the click event of the chart, the data contains the ID of the file
     */
    openSelected: function (params) {
        if (!params.data || !params.data.fileId) {
            return; // folders have no details
        }
        const url = insightsFiles.getUrl(params.data.fileId);
        const event = params.event && params.event.event;
        if (event && (event.ctrlKey || event.metaKey)) {
            window.open(url, '_blank', 'noopener');
        }
        else {
            window.location.href = url;
        }
    }
};

(function () {
    const TAB_URL = '/insights'; // see MetricsRunTab.URL
    const TERTIARY = 'jenkins-button--tertiary';
    const ACTIVE_TASK = 'task-link--active';

    function normalize(path) {
        return path.replace(/\/$/, '');
    }

    function selectInsightsTab() {
        const tabs = Array.from(document.querySelectorAll('.app-build-tabs > a'));
        const insightsTab = tabs.find(tab => normalize(tab.getAttribute('href')).endsWith(TAB_URL));
        if (insightsTab) {
            tabs.forEach(tab => tab.classList.toggle(TERTIARY, tab !== insightsTab));
        }
    }

    function selectSidePanelTask() {
        const sidePanel = document.querySelector('.insights-sidebar');
        if (!sidePanel) {
            return;
        }
        const active = sidePanel.getAttribute('data-active-task') || '';
        sidePanel.querySelectorAll('a.task-link').forEach(function (link) {
            const href = normalize(link.getAttribute('href'));
            const selected = active ? href.endsWith('/' + active) : href.endsWith(TAB_URL);
            link.classList.toggle(ACTIVE_TASK, selected);
        });
    }

    function select() {
        selectInsightsTab();
        selectSidePanelTask();
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', select);
    }
    else {
        select();
    }
})();
