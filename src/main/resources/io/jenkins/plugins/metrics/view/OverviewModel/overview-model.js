/* global insightsColors */

/*
 * Colors the coverage rings of the overview of the insights tab. The colors are interpolated between red, yellow, and
 * green using two thresholds that can be changed by the user (stored in the local storage of the browser).
 */
(function () {
    const RING_SELECTOR = '.insights-ring';
    const GREEN_ID = 'overview-green';
    const RED_ID = 'overview-red';
    const STORAGE_KEY = 'jenkins-metrics-aggregation-overview-thresholds';
    const DEFAULT_THRESHOLDS = {green: 90, red: 70}; // same defaults as in the coverage plugin

    function byId(id) {
        return document.getElementById(id);
    }

    function readStoredThresholds() {
        try {
            const parsed = JSON.parse(localStorage.getItem(STORAGE_KEY));
            if (parsed && typeof parsed.green === 'number' && typeof parsed.red === 'number') {
                return parsed;
            }
        }
        catch (e) {
            // ignore: storage is only a convenience
        }
        return DEFAULT_THRESHOLDS;
    }

    function storeThresholds(thresholds) {
        try {
            localStorage.setItem(STORAGE_KEY, JSON.stringify(thresholds));
        }
        catch (e) {
            // ignore: storage is only a convenience
        }
    }

    function readThresholds() {
        const green = parseFloat(byId(GREEN_ID).value);
        const red = parseFloat(byId(RED_ID).value);
        return {
            green: isNaN(green) ? DEFAULT_THRESHOLDS.green : green,
            red: isNaN(red) ? DEFAULT_THRESHOLDS.red : red
        };
    }

    function colorRings(thresholds) {
        const colors = insightsColors.getColors();
        document.querySelectorAll(RING_SELECTOR).forEach(function (ring) {
            const value = parseFloat(ring.getAttribute('data-value')) || 0;
            const color = insightsColors.getFillColor(value, thresholds, true, colors);
            ring.style.setProperty('--insights-ring-color', color);
            ring.style.setProperty('--insights-ring-value', Math.min(100, Math.max(0, value)));
        });
    }

    function onThresholdChanged() {
        const thresholds = readThresholds();
        storeThresholds(thresholds);
        colorRings(thresholds);
    }

    function initialize() {
        const green = byId(GREEN_ID);
        const red = byId(RED_ID);
        if (!green || !red) {
            return;
        }
        const thresholds = readStoredThresholds();
        green.value = thresholds.green;
        red.value = thresholds.red;
        green.addEventListener('change', onThresholdChanged);
        red.addEventListener('change', onThresholdChanged);
        colorRings(thresholds);
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', initialize);
    }
    else {
        initialize();
    }
})();
