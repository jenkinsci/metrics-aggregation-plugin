/* global insightsTreeMapProxy, insightsColors, insightsFiles, echarts, echartsJenkinsApi */

/*
 * Renders the tree map of the insights tab: the folders and files of the workspace, the size of each file is given by
 * the selected size metric, the color by the value of the selected metric. The colors are interpolated between red,
 * yellow, and green using two thresholds that can be changed by the user. The data is provided by
 * TreeMapModel#getTreeMap.
 *
 * A click in the tree map zooms into the selected node. If a file is selected, then a link to the details of this file
 * is shown above the tree map.
 */
(function () {
    const CHART_ID = 'insights-treemap';
    const METRIC_ID = 'treemap-metric';
    const AGGREGATION_ID = 'treemap-aggregation';
    const SIZE_ID = 'treemap-size';
    const GREEN_ID = 'treemap-green';
    const RED_ID = 'treemap-red';
    const DETAILS_HINT_ID = 'treemap-details-hint';
    const DETAILS_LINK_ID = 'treemap-details-link';
    const DETAILS_NAME_ID = 'treemap-details-name';
    const OVERALL = 'OVERALL';
    const PREFERRED_METRICS = ['LINE', 'BRANCH', 'MUTATION', 'CYCLOMATIC_COMPLEXITY', 'WARNINGS'];
    const PREFERRED_SIZE = ['NCSS', 'LOC'];
    const DEFAULT_GREEN = 90; // same defaults as in the coverage plugin
    const DEFAULT_RED = 70;
    const MIN_CHART_HEIGHT = 300;
    const BOTTOM_MARGIN = 40;
    const SHADOW_MARGIN = 4;
    let resizeTimeout;
    let currentTree = null;
    let selectedIndex = null; // the index of the file in the chart that is shown in the details link

    function byId(id) {
        return document.getElementById(id);
    }

    function storageKey(key) {
        return 'jenkins-metrics-aggregation-treemap-' + key;
    }

    function readStored(key) {
        try {
            return localStorage.getItem(storageKey(key));
        }
        catch (e) {
            return null;
        }
    }

    function store(key, value) {
        try {
            localStorage.setItem(storageKey(key), String(value));
        }
        catch (e) {
            // ignore: storage is only a convenience
        }
    }

    function hasOption(select, value) {
        return Array.from(select.options).some(option => option.value === value);
    }

    function selectStoredOrPreferred(select, key, preferred) {
        const stored = readStored(key);
        if (stored !== null && hasOption(select, stored)) {
            select.value = stored;
            return;
        }
        const match = preferred.find(value => hasOption(select, value));
        if (match) {
            select.value = match;
        }
    }

    function fitChartToViewport(element) {
        const footer = document.querySelector('.page-footer');
        const footerHeight = footer ? footer.getBoundingClientRect().height : 0;
        const top = element.getBoundingClientRect().top;
        const availableHeight = window.innerHeight - top - footerHeight - BOTTOM_MARGIN;
        element.style.height = Math.max(availableHeight, MIN_CHART_HEIGHT) + 'px';
    }

    function getSelectedMetric() {
        const select = byId(METRIC_ID);
        return select.options[select.selectedIndex];
    }

    function isLargerBetter() {
        return getSelectedMetric().dataset.largerBetter === 'true';
    }

    function thresholdKey() {
        return 'thresholds-' + byId(METRIC_ID).value + '-' + byId(AGGREGATION_ID).value;
    }

    function readThresholds() {
        return {
            green: parseFloat(byId(GREEN_ID).value),
            red: parseFloat(byId(RED_ID).value)
        };
    }

    function applyThresholds(thresholds) {
        byId(GREEN_ID).value = thresholds.green;
        byId(RED_ID).value = thresholds.red;
    }

    function collectFileValues(node, values) {
        if (node.children.length === 0) {
            values.push(node.metricValue);
        }
        node.children.forEach(child => collectFileValues(child, values));
        return values;
    }

    // Defaults: the usual coverage thresholds for percentages, otherwise the range of the values of all files
    function createDefaultThresholds(tree) {
        const largerIsBetter = isLargerBetter();
        if (getSelectedMetric().dataset.percentage === 'true' && largerIsBetter) {
            return {green: DEFAULT_GREEN, red: DEFAULT_RED};
        }
        const values = collectFileValues(tree, []);
        const min = values.length > 0 ? values.reduce((a, b) => Math.min(a, b)) : 0;
        const max = values.length > 0 ? values.reduce((a, b) => Math.max(a, b)) : 0;
        return largerIsBetter ? {green: max, red: min} : {green: min, red: max};
    }

    function initializeThresholds(tree) {
        try {
            const stored = JSON.parse(readStored(thresholdKey()));
            if (stored && typeof stored.green === 'number' && typeof stored.red === 'number') {
                applyThresholds(stored);
                return;
            }
        }
        catch (e) {
            // ignore broken values and use the defaults
        }
        applyThresholds(createDefaultThresholds(tree));
    }

    function getFillColor(value, thresholds, colors) {
        return insightsColors.getFillColor(value, thresholds, isLargerBetter(), colors);
    }

    function toChartNode(node, thresholds, colors) {
        const fill = getFillColor(node.metricValue, thresholds, colors);
        const label = {show: true, color: insightsColors.getTextColor(fill)};
        const isFolder = node.children.length > 0;
        return {
            name: node.name,
            value: node.value,
            path: node.path,
            fileId: node.fileId,
            metricText: node.metricText,
            sizeText: node.sizeText,
            itemStyle: isFolder ? {color: fill, borderColor: fill, borderWidth: 4} : {color: fill},
            label: label,
            upperLabel: label,
            children: node.children.map(child => toChartNode(child, thresholds, colors))
        };
    }

    function getLevels() {
        const levels = [{itemStyle: {borderWidth: 0, gapWidth: 5}, upperLabel: {show: false}}, {itemStyle: {gapWidth: 3}}];
        for (let i = 0; i < 10; i++) {
            levels.push({itemStyle: {gapWidth: 1}});
        }
        return levels;
    }

    function showDetailsLink(file, index) {
        const link = byId(DETAILS_LINK_ID);
        link.href = insightsFiles.getUrl(file.fileId);
        link.title = file.path;
        byId(DETAILS_NAME_ID).textContent = file.name;
        link.hidden = false;
        byId(DETAILS_HINT_ID).hidden = true;
        selectedIndex = index;
    }

    function hideDetailsLink() {
        byId(DETAILS_LINK_ID).hidden = true;
        byId(DETAILS_HINT_ID).hidden = false;
        selectedIndex = null;
    }

    function onNodeClicked(params) {
        if (params.data && params.data.fileId) {
            showDetailsLink(params.data, params.dataIndex);
        }
        // the events of the breadcrumb have no data, the last entry is the selected file itself
        else if (!params.nodeData || params.nodeData.dataIndex !== selectedIndex) {
            hideDetailsLink();
        }
    }

    function createChart(element) {
        const chart = echarts.init(element);
        chart.on('click', onNodeClicked);
        return chart;
    }

    function renderChart() {
        const element = byId(CHART_ID);
        if (!currentTree) {
            return;
        }
        const thresholds = readThresholds();
        if (isNaN(thresholds.green) || isNaN(thresholds.red)) {
            return;
        }
        const metricName = getSelectedMetric().textContent.trim();
        const sizeSelect = byId(SIZE_ID);
        const sizeName = sizeSelect.value ? sizeSelect.options[sizeSelect.selectedIndex].textContent.trim() : '';
        const encode = echarts.format.encodeHTML;
        const root = toChartNode(currentTree, thresholds, insightsColors.getColors());

        fitChartToViewport(element);
        const chart = echarts.getInstanceByDom(element) || createChart(element);
        hideDetailsLink(); // the new options reset the zoom
        chart.setOption({
            tooltip: {
                formatter: function (info) {
                    const data = info.data;
                    return '<strong>' + encode(data.path || data.name) + '</strong><br/>'
                        + encode(metricName) + ': ' + encode(data.metricText)
                        + (sizeName && data.sizeText ? '<br/>' + encode(sizeName) + ': ' + encode(data.sizeText) : '');
                }
            },
            series: [{
                name: metricName,
                type: 'treemap',
                left: SHADOW_MARGIN,
                right: SHADOW_MARGIN,
                top: SHADOW_MARGIN,
                bottom: SHADOW_MARGIN + 30, // room for the breadcrumb
                roam: false,
                breadcrumb: {
                    itemStyle: {color: '#A4A4A4', textStyle: {color: echartsJenkinsApi.getTextColor()}},
                    emphasis: {itemStyle: {opacity: 0.6}}
                },
                label: {show: true, formatter: '{b}'},
                upperLabel: {show: true, height: 30},
                itemStyle: {shadowColor: '#000', shadowBlur: 3},
                levels: getLevels(),
                data: root.children
            }]
        }, {notMerge: true});
        chart.resize();
    }

    function loadTreeAndRender() {
        const metric = byId(METRIC_ID).value;
        const aggregation = byId(AGGREGATION_ID).value || OVERALL;
        const size = byId(SIZE_ID).value;
        store('metric', metric);
        store('aggregation', aggregation);
        store('size', size);
        insightsTreeMapProxy.getTreeMap(metric, aggregation, size, function (t) {
            if (metric !== byId(METRIC_ID).value || aggregation !== byId(AGGREGATION_ID).value
                || size !== byId(SIZE_ID).value) {
                return; // the selection has been changed in the meantime
            }
            currentTree = JSON.parse(t.responseObject());
            initializeThresholds(currentTree);
            renderChart();
        });
    }

    function onThresholdChanged() {
        const thresholds = readThresholds();
        if (!isNaN(thresholds.green) && !isNaN(thresholds.red)) {
            store(thresholdKey(), JSON.stringify(thresholds));
            renderChart();
        }
    }

    function initialize() {
        const metricSelect = byId(METRIC_ID);
        if (!metricSelect || metricSelect.options.length === 0) {
            return;
        }
        selectStoredOrPreferred(metricSelect, 'metric', PREFERRED_METRICS);
        selectStoredOrPreferred(byId(AGGREGATION_ID), 'aggregation', [OVERALL]);
        selectStoredOrPreferred(byId(SIZE_ID), 'size', PREFERRED_SIZE);

        [METRIC_ID, AGGREGATION_ID, SIZE_ID].forEach(id => byId(id).addEventListener('change', loadTreeAndRender));
        [GREEN_ID, RED_ID].forEach(id => byId(id).addEventListener('change', onThresholdChanged));
        window.addEventListener('resize', function () {
            clearTimeout(resizeTimeout);
            resizeTimeout = setTimeout(function () {
                const element = byId(CHART_ID);
                const chart = echarts.getInstanceByDom(element);
                if (chart) {
                    fitChartToViewport(element);
                    chart.resize();
                }
            }, 150);
        });

        loadTreeAndRender();
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', initialize);
    }
    else {
        initialize();
    }
})();
