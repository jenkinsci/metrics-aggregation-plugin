/* global insightsScatterProxy, insightsFiles, echarts, echartsJenkinsApi */

/*
 * Renders the scatter plot of the insights tab: one point per file, the X- and Y-coordinates are the values of two
 * metrics that can be selected by the user. The data is provided by ScatterModel#getScatterData.
 */
(function () {
    const CHART_ID = 'insights-scatter';
    const X_ID = 'scatter-x-metric';
    const Y_ID = 'scatter-y-metric';
    const SIZE_ID = 'scatter-size-metric';
    const AGGREGATION_ID = 'scatter-aggregation';
    const OVERALL = 'OVERALL';
    const CONSTANT_SIZE = '';
    const PREFERRED_X = ['LINE', 'BRANCH', 'MUTATION', 'CYCLOMATIC_COMPLEXITY'];
    const PREFERRED_Y = ['CYCLOMATIC_COMPLEXITY', 'WARNINGS', 'CODE_CHURN', 'LOC'];
    const PREFERRED_SIZE = ['NCSS', 'LOC'];
    const MIN_SYMBOL_SIZE = 6;
    const MAX_SYMBOL_SIZE = 30;
    const DEFAULT_SYMBOL_SIZE = 9;
    const SIZE_PERCENTILE = 0.95;
    const MIN_CHART_HEIGHT = 300;
    const BOTTOM_MARGIN = 40;
    let resizeTimeout;
    let dataSet = null; // all metrics of all files (overall values)
    let axisDataSet = null; // all metrics of all files using the selected aggregation, used for the X- and Y-axis

    function byId(id) {
        return document.getElementById(id);
    }

    function storageKey(key) {
        return 'jenkins-metrics-aggregation-scatter-' + key;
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

    function findMetricIn(data, id) {
        return data.metrics.find(metric => metric.id === id);
    }

    function findMetric(id) {
        return findMetricIn(dataSet, id);
    }

    function findFirst(preferred, excluded) {
        return preferred.find(id => id !== excluded && findMetric(id));
    }

    function fitChartToViewport(element) {
        const footer = document.querySelector('.page-footer');
        const footerHeight = footer ? footer.getBoundingClientRect().height : 0;
        const top = element.getBoundingClientRect().top;
        const availableHeight = window.innerHeight - top - footerHeight - BOTTOM_MARGIN;
        element.style.height = Math.max(availableHeight, MIN_CHART_HEIGHT) + 'px';
    }

    function createOption(value, label) {
        const option = document.createElement('option');
        option.value = value;
        option.textContent = label;
        return option;
    }

    // The metrics are shown in the same groups as in the dialog to select the columns of the table
    function fillAxisSelect(select, key, defaultId) {
        select.replaceChildren();
        dataSet.groups.forEach(function (group) {
            const optgroup = document.createElement('optgroup');
            optgroup.label = group.name;
            group.metrics.map(findMetric).filter(Boolean).forEach(function (metric) {
                optgroup.appendChild(createOption(metric.id, metric.name));
            });
            select.appendChild(optgroup);
        });
        const previous = readStored(key);
        select.value = previous && findMetric(previous) ? previous : defaultId;
    }

    // Only absolute metrics make sense as size of the points
    function fillSizeSelect(select) {
        select.replaceChildren();
        select.appendChild(createOption(CONSTANT_SIZE, select.dataset.constantLabel));
        dataSet.metrics.filter(metric => !metric.unit).forEach(function (metric) {
            select.appendChild(createOption(metric.id, metric.name));
        });
        const previous = readStored('size');
        if (previous !== null && (previous === CONSTANT_SIZE || findMetric(previous))) {
            select.value = previous;
        }
        else {
            select.value = findFirst(PREFERRED_SIZE) || CONSTANT_SIZE;
        }
    }

    function populateSelects() {
        const metrics = dataSet.metrics;
        const x = findFirst(PREFERRED_X) || metrics[0].id;
        const y = findFirst(PREFERRED_Y, x) || (metrics.find(metric => metric.id !== x) || metrics[0]).id;
        fillAxisSelect(byId(X_ID), 'x', x);
        fillAxisSelect(byId(Y_ID), 'y', y);
        fillSizeSelect(byId(SIZE_ID));
    }

    // Maps the values to a symbol size. The area (not the radius) is proportional to the value, large outliers are
    // capped at a percentile so that they do not squash all other points.
    function createSizeFunction(sizeMetric, indices) {
        const values = sizeMetric
            ? indices.map(index => sizeMetric.values[index])
                .filter(value => value !== undefined && value > 0)
                .sort((a, b) => a - b)
            : [];
        if (values.length === 0) {
            return () => DEFAULT_SYMBOL_SIZE;
        }
        const max = values[Math.min(values.length - 1, Math.floor(values.length * SIZE_PERCENTILE))];
        return function (index) {
            const value = sizeMetric.values[index];
            if (value === undefined || value <= 0) {
                return MIN_SYMBOL_SIZE;
            }
            const ratio = Math.sqrt(Math.min(value, max) / max);
            return MIN_SYMBOL_SIZE + ratio * (MAX_SYMBOL_SIZE - MIN_SYMBOL_SIZE);
        };
    }

    function formatValue(metric, value) {
        return value + metric.unit;
    }

    function createAxis(metric, isX, textColor) {
        return {
            type: 'value',
            scale: true, // do not force zero: the points should use the whole area
            name: metric.name + (metric.unit ? ' (' + metric.unit + ')' : ''),
            nameLocation: 'middle',
            nameGap: isX ? 30 : 48,
            nameTextStyle: {color: textColor},
            axisLabel: {
                color: textColor,
                formatter: value => formatValue(metric, value)
            },
            splitLine: {lineStyle: {opacity: 0.25}}
        };
    }

    function createChartOption(xMetric, yMetric, sizeMetric) {
        const textColor = echartsJenkinsApi.getTextColor();

        // one point per file, files that do not provide both metrics are skipped
        const included = [];
        dataSet.names.forEach(function (name, index) {
            if (xMetric.values[index] !== undefined && yMetric.values[index] !== undefined) {
                included.push(index);
            }
        });
        const sizeOf = createSizeFunction(sizeMetric, included);
        const points = included.map(index => ({
            name: dataSet.names[index],
            path: dataSet.paths[index],
            fileId: dataSet.ids[index],
            value: [xMetric.values[index], yMetric.values[index]],
            size: sizeMetric ? sizeMetric.values[index] : undefined,
            symbolSize: sizeOf(index)
        }));
        const encode = echarts.format.encodeHTML;

        return {
            animation: false,
            title: points.length > 0 ? undefined : {
                text: byId(CHART_ID).dataset.emptyLabel,
                left: 'center',
                top: 'middle',
                textStyle: {color: textColor, fontSize: 14, fontWeight: 'normal'}
            },
            tooltip: {
                trigger: 'item',
                formatter: params => '<strong>' + encode(params.name) + '</strong><br/>'
                    + encode(params.data.path) + '<br/>'
                    + encode(xMetric.name) + ': ' + formatValue(xMetric, params.value[0]) + '<br/>'
                    + encode(yMetric.name) + ': ' + formatValue(yMetric, params.value[1])
                    + (sizeMetric && params.data.size !== undefined
                        ? '<br/>' + encode(sizeMetric.name) + ': ' + params.data.size : '')
            },
            // the axis names are not part of containLabel, so the grid needs room for them
            grid: {left: 38, right: 30, top: 30, bottom: 38, containLabel: true},
            xAxis: createAxis(xMetric, true, textColor),
            yAxis: createAxis(yMetric, false, textColor),
            series: [{
                name: yMetric.name + ' / ' + xMetric.name,
                type: 'scatter',
                data: points,
                large: points.length > 2000,
                itemStyle: {color: '#1f78b4', opacity: 0.65, borderColor: textColor, borderWidth: 0.5},
                emphasis: {itemStyle: {opacity: 1, borderWidth: 2}}
            }]
        };
    }

    function createChart(element) {
        const chart = echarts.init(element);
        chart.on('click', insightsFiles.openSelected);
        return chart;
    }

    function renderChart() {
        const element = byId(CHART_ID);
        if (!element || !dataSet || dataSet.metrics.length === 0) {
            return;
        }
        // The axes use the selected aggregation, while the size always uses the overall value (e.g. the lines of
        // code of a file), so the points keep their size when the aggregation is changed.
        const axisData = axisDataSet || dataSet;
        const xMetric = findMetricIn(axisData, byId(X_ID).value);
        const yMetric = findMetricIn(axisData, byId(Y_ID).value);
        if (!xMetric || !yMetric) {
            return;
        }
        const sizeMetric = findMetric(byId(SIZE_ID).value);
        store('x', xMetric.id);
        store('y', yMetric.id);
        store('size', sizeMetric ? sizeMetric.id : CONSTANT_SIZE);

        fitChartToViewport(element);
        const chart = echarts.getInstanceByDom(element) || createChart(element);
        chart.setOption(createChartOption(xMetric, yMetric, sizeMetric), true);
        chart.resize();
    }

    function getSelectedAggregation() {
        const select = byId(AGGREGATION_ID);
        return select && select.value ? select.value : OVERALL;
    }

    function loadAxisDataAndRender() {
        const aggregation = getSelectedAggregation();
        store('aggregation', aggregation);
        if (aggregation === OVERALL) {
            axisDataSet = null;
            renderChart();
            return;
        }
        insightsScatterProxy.getScatterData(aggregation, function (t) {
            if (aggregation !== getSelectedAggregation()) {
                return; // the selection has been changed in the meantime
            }
            axisDataSet = JSON.parse(t.responseObject());
            renderChart();
        });
    }

    function initializeAggregationSelect() {
        const select = byId(AGGREGATION_ID);
        const previous = readStored('aggregation');
        if (previous && Array.from(select.options).some(option => option.value === previous)) {
            select.value = previous;
        }
    }

    function initialize() {
        initializeAggregationSelect();
        insightsScatterProxy.getScatterData(OVERALL, function (t) {
            dataSet = JSON.parse(t.responseObject());
            if (dataSet.metrics.length === 0) {
                return;
            }
            populateSelects();
            loadAxisDataAndRender();
        });

        [X_ID, Y_ID, SIZE_ID].forEach(id => byId(id).addEventListener('change', renderChart));
        byId(AGGREGATION_ID).addEventListener('change', loadAxisDataAndRender);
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
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', initialize);
    }
    else {
        initialize();
    }
})();
