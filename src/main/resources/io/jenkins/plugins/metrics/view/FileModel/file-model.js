/*
 * Shows or hides the markers of the plugins in the source code of a file. The markers and annotations of a plugin have
 * the attribute 'data-marker-provider' (see SourceMarkerProvider of prism-api). The hidden plugins are stored in the
 * local storage, so the selection is the same for all files.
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

    function initialize() {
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
