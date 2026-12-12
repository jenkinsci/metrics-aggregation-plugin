/* global insightsHistogramProxy, echarts, echartsJenkinsApi */

/*
 * Renders the histogram of the insights tab: the distribution of the values of the selected metric over all files.
 * The data is provided by HistogramModel#getHistogramData. Clicking a bar shows the files of the bar in the table of
 * the files: the table is filtered by an expression that selects the range of the bar.
 */
(function () {
    const CHART_ID = 'insights-histogram';
    const METRIC_ID = 'histogram-metric';
    const STORAGE_KEY = 'jenkins-metrics-aggregation-histogram-metric';
    const PREFERRED = ['LOC', 'CYCLOMATIC_COMPLEXITY', 'WARNINGS', 'LINE'];
    const MIN_CHART_HEIGHT = 300;
    const BOTTOM_MARGIN = 40;
    let resizeTimeout;
    let dataSet = null;

    function byId(id) {
        return document.getElementById(id);
    }

    function readStored() {
        try {
            return localStorage.getItem(STORAGE_KEY);
        }
        catch (e) {
            return null;
        }
    }

    function store(value) {
        try {
            localStorage.setItem(STORAGE_KEY, value);
        }
        catch (e) {
            // ignore: storage is only a convenience
        }
    }

    function findMetric(id) {
        return dataSet.metrics.find(metric => metric.id === id);
    }

    function fitChartToViewport(element) {
        const footer = document.querySelector('.page-footer');
        const footerHeight = footer ? footer.getBoundingClientRect().height : 0;
        const top = element.getBoundingClientRect().top;
        const availableHeight = window.innerHeight - top - footerHeight - BOTTOM_MARGIN;
        element.style.height = Math.max(availableHeight, MIN_CHART_HEIGHT) + 'px';
    }

    // The metrics are shown in the same groups as in the dialog to select the columns of the table
    function populateSelect() {
        const select = byId(METRIC_ID);
        select.replaceChildren();
        dataSet.groups.forEach(function (group) {
            const metrics = group.metrics.map(findMetric).filter(Boolean);
            if (metrics.length === 0) {
                return;
            }
            const optgroup = document.createElement('optgroup');
            optgroup.label = group.name;
            metrics.forEach(function (metric) {
                const option = document.createElement('option');
                option.value = metric.id;
                option.textContent = metric.name;
                optgroup.appendChild(option);
            });
            select.appendChild(optgroup);
        });
        const previous = readStored();
        const preferred = PREFERRED.find(findMetric) || dataSet.metrics[0].id;
        select.value = previous && findMetric(previous) ? previous : preferred;
    }

    /**
     * Creates the expression that selects the files of the specified bucket in the table of the files.
     *
     * @param {Object} metric the metric of the histogram
     * @param {Number} bucket the index of the bucket
     * @return {String} the expression, e.g., 'LOC >= 10 and LOC < 20'
     */
    function createExpression(metric, bucket) {
        const lower = metric.id + ' >= ' + metric.bounds[bucket];
        if (bucket + 1 < metric.bounds.length) {
            return lower + ' and ' + metric.id + ' < ' + metric.bounds[bucket + 1];
        }
        return lower;
    }

    function showFiles(element, metric, bucket) {
        const parameters = new URLSearchParams({filter: 'all', expression: createExpression(metric, bucket)});
        window.location.href = element.dataset.filesUrl + '?' + parameters.toString();
    }

    function createChartOption(element, metric) {
        const textColor = echartsJenkinsApi.getTextColor();
        const encode = echarts.format.encodeHTML;
        const isEmpty = metric.counts.every(count => count === 0);

        return {
            animation: false,
            title: isEmpty ? {
                text: element.dataset.emptyLabel,
                left: 'center',
                top: 'middle',
                textStyle: {color: textColor, fontSize: 14, fontWeight: 'normal'}
            } : undefined,
            tooltip: {
                trigger: 'item',
                formatter: params => '<strong>' + encode(metric.name) + ': ' + encode(params.name) + '</strong><br/>'
                    + encode(element.dataset.filesLabel) + ': ' + params.value + '<br/>'
                    + '<em>' + encode(element.dataset.clickLabel) + '</em>'
            },
            grid: {left: 38, right: 30, top: 30, bottom: 38, containLabel: true},
            xAxis: {
                type: 'category',
                data: metric.labels,
                name: metric.name,
                nameLocation: 'middle',
                nameGap: 30,
                nameTextStyle: {color: textColor},
                axisLabel: {color: textColor, interval: 0, hideOverlap: true}
            },
            yAxis: {
                type: 'value',
                minInterval: 1,
                name: element.dataset.filesLabel,
                nameLocation: 'middle',
                nameGap: 48,
                nameTextStyle: {color: textColor},
                axisLabel: {color: textColor},
                splitLine: {lineStyle: {opacity: 0.25}}
            },
            series: [{
                name: metric.name,
                type: 'bar',
                data: metric.counts,
                barCategoryGap: '10%',
                cursor: 'pointer',
                itemStyle: {color: '#1f78b4', opacity: 0.8},
                emphasis: {itemStyle: {opacity: 1}},
                label: {show: true, position: 'top', color: textColor, formatter: params => params.value || ''}
            }]
        };
    }

    function renderChart() {
        const element = byId(CHART_ID);
        if (!element || !dataSet) {
            return;
        }
        const metric = findMetric(byId(METRIC_ID).value);
        if (!metric) {
            return;
        }
        store(metric.id);

        fitChartToViewport(element);
        const chart = echarts.getInstanceByDom(element) || echarts.init(element);
        chart.setOption(createChartOption(element, metric), true);
        chart.off('click');
        chart.on('click', params => {
            if (params.value > 0) {
                showFiles(element, metric, params.dataIndex);
            }
        });
        chart.resize();
    }

    function renderEmpty() {
        const element = byId(CHART_ID);
        fitChartToViewport(element);
        const chart = echarts.getInstanceByDom(element) || echarts.init(element);
        chart.setOption(createChartOption(element, {name: '', labels: [], counts: [], bounds: []}), true);
    }

    function initialize() {
        insightsHistogramProxy.getHistogramData(function (t) {
            dataSet = JSON.parse(t.responseObject());
            if (dataSet.metrics.length === 0) {
                renderEmpty();
                return;
            }
            populateSelect();
            renderChart();
        });

        byId(METRIC_ID).addEventListener('change', renderChart);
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
