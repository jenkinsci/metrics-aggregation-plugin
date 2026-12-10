/*
 * Computes the colors of the values in the views of the insights tab (tree map and overview). The colors are
 * interpolated between the Jenkins colors red, yellow, and green using two thresholds: the value from which on a
 * result is fully green and the value from which on a result is fully red.
 */
window.insightsColors = (function () {
    const FALLBACK_COLORS = {red: '#e6001f', yellow: '#ffc300', green: '#1ea64b'};

    function getColors() {
        const style = getComputedStyle(document.body);
        const read = (name) => {
            const value = style.getPropertyValue('--' + name).trim();
            return /^#[0-9a-fA-F]{6}$/.test(value) ? value : FALLBACK_COLORS[name];
        };
        return {red: read('red'), yellow: read('yellow'), green: read('green')};
    }

    function toRgb(hex) {
        return [1, 3, 5].map(index => parseInt(hex.substring(index, index + 2), 16));
    }

    function mix(from, to, ratio) {
        const a = toRgb(from);
        const b = toRgb(to);
        return '#' + a.map((value, index) => Math.round(value + (b[index] - value) * ratio)
            .toString(16).padStart(2, '0')).join('');
    }

    // Returns 1 for values that are fully green, 0 for values that are fully red
    function getRatio(value, thresholds, largerIsBetter) {
        if (thresholds.green === thresholds.red) {
            const isGood = largerIsBetter ? value >= thresholds.green : value <= thresholds.green;
            return isGood ? 1 : 0;
        }
        const ratio = (value - thresholds.red) / (thresholds.green - thresholds.red);
        return Math.min(1, Math.max(0, ratio));
    }

    function getFillColor(value, thresholds, largerIsBetter, colors) {
        const ratio = getRatio(value, thresholds, largerIsBetter);
        if (ratio < 0.5) {
            return mix(colors.red, colors.yellow, ratio * 2);
        }
        return mix(colors.yellow, colors.green, (ratio - 0.5) * 2);
    }

    function getTextColor(fill) {
        const [r, g, b] = toRgb(fill);
        return (0.299 * r + 0.587 * g + 0.114 * b) > 150 ? '#000000' : '#ffffff';
    }

    return {getColors, getFillColor, getTextColor};
})();
