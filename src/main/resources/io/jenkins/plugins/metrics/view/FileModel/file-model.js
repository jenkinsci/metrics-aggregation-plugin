/*
 * Shows or hides the markers of the plugins in the source code of a file. The markers and annotations of a plugin have
 * the attribute 'data-marker-provider' (see SourceMarkerProvider of prism-api). The hidden plugins are stored in the
 * local storage, so the selection is the same for all files. The checkboxes stay visible below the tabs of the build
 * while the source code is scrolled.
 */
(function () {
    const STORAGE_KEY = 'jenkins-metrics-aggregation-source-hidden-layers';
    const LAYERS = '.insights-file__layers [data-layer]';

    function readHiddenLayers() {
        try {
            const stored = JSON.parse(localStorage.getItem(STORAGE_KEY));
            return new Set(Array.isArray(stored) ? stored : []);
        }
        catch (e) {
            return new Set();
        }
    }

    function storeHiddenLayers(hiddenLayers) {
        try {
            localStorage.setItem(STORAGE_KEY, JSON.stringify(Array.from(hiddenLayers)));
        }
        catch (e) {
            // ignore: storage is only a convenience
        }
    }

    function updateMarkers(hiddenLayers) {
        document.querySelectorAll('.prism-source [data-marker-provider]').forEach(function (element) {
            element.hidden = hiddenLayers.has(element.dataset.markerProvider);
        });
        document.dispatchEvent(new CustomEvent('prism-markers-changed'));
    }

    /*
     * Removes an empty selection: the browser might show it as a blinking text cursor. Selected text is preserved.
     */
    function removeTextCursor() {
        const selection = window.getSelection();
        if (selection.isCollapsed) {
            selection.removeAllRanges();
        }
    }

    /*
     * Positions the checkboxes below the tabs of the build: the height of the tabs depends on the width of the window.
     */
    function updatePosition(bar, tabs) {
        const top = (parseFloat(getComputedStyle(tabs).top) || 0) + tabs.offsetHeight;
        const padding = parseFloat(getComputedStyle(document.documentElement).scrollPaddingTop) || 0;
        const root = document.documentElement.style;
        root.setProperty('--insights-layers-top', (top - 1) + 'px');
        root.setProperty('--insights-layers-margin', Math.max(0, top + bar.offsetHeight - padding) + 'px');
    }

    function observePosition() {
        const bar = document.querySelector('.insights-file__layers');
        const tabs = document.querySelector('.app-build-bar');
        if (bar && tabs) {
            updatePosition(bar, tabs);
            const observer = new ResizeObserver(function () {
                updatePosition(bar, tabs);
            });
            observer.observe(bar);
            observer.observe(tabs);
        }
    }

    function initialize() {
        observePosition();
        const hiddenLayers = readHiddenLayers();
        document.querySelectorAll(LAYERS).forEach(function (layer) {
            const checkbox = layer.querySelector('input[type="checkbox"]');
            checkbox.checked = !hiddenLayers.has(layer.dataset.layer);
            checkbox.addEventListener('change', function () {
                // the layers of other files that are not part of this file are preserved
                const changed = readHiddenLayers();
                if (checkbox.checked) {
                    changed.delete(layer.dataset.layer);
                }
                else {
                    changed.add(layer.dataset.layer);
                }
                storeHiddenLayers(changed);
                updateMarkers(changed);
                removeTextCursor();
            });
        });
        updateMarkers(hiddenLayers);
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', initialize);
    }
    else {
        initialize();
    }
})();
