/*
 * Selects the insights tab and the current view in the side panel. Jenkins core marks a run tab (and a side panel
 * task) as selected only if the current URL ends with the URL of the tab. The views of the insights tab are subpages
 * (e.g., .../insights/scatter), so the tab would not be selected. This script fixes the selection on the client side.
 */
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
