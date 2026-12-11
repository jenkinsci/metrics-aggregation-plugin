/* global trendsProxy, echarts, echartsJenkinsApi */

/*
 * Renders the trend dashboard: the trend charts of all providers as tiles in a grid. The user selects the charts, the
 * size of each tile, and the order of the tiles in the edit mode. The layout is stored in the local storage of the
 * browser, so it is the same for all builds and jobs. The models of the charts are loaded asynchronously when a tile
 * becomes visible (TrendsRunTab#getTrendModel).
 */
(function () {
    const STORAGE_KEY = 'jenkins-metrics-aggregation-trends-layout';
    const LEGEND_STORAGE_KEY = 'jenkins-metrics-aggregation-trends-legend-';
    const BUILDS_STORAGE_KEY = 'jenkins-metrics-aggregation-trends-builds';
    const DEFAULT_NUMBER_OF_BUILDS = 50;
    const MIN_NUMBER_OF_BUILDS = 2;
    const ROW_HEIGHT_RATIO = 0.75; // height of a cell relative to its width (4:3)
    const MIN_ROW_HEIGHT = 180;
    const MAX_ROW_HEIGHT = 320;
    const SIZE_LABELS = {SMALL: '1×1', WIDE: '2×1', LARGE: '2×2'};

    const dashboard = document.getElementById('trends-dashboard');
    const grid = document.getElementById('trends-grid');
    const model = JSON.parse(dashboard.dataset.model);
    const tilesById = new Map(model.tiles.map(tile => [tile.id, tile]));
    const charts = new Map(); // ID of the tile -> ECharts instance
    let layout = readLayout();
    let draggedId = null;

    function readStoredLayout() {
        try {
            const stored = JSON.parse(localStorage.getItem(STORAGE_KEY));
            return Array.isArray(stored) ? stored : [];
        }
        catch (e) {
            return [];
        }
    }

    function storeLayout() {
        try {
            localStorage.setItem(STORAGE_KEY, JSON.stringify(layout));
        }
        catch (e) {
            // ignore: storage is only a convenience
        }
    }

    // the legend selection is stored for each tile, so the hidden series stay hidden in small tiles without legend
    function readLegendSelection(id) {
        try {
            const stored = JSON.parse(localStorage.getItem(LEGEND_STORAGE_KEY + id));
            return stored && typeof stored === 'object' ? stored : {};
        }
        catch (e) {
            return {};
        }
    }

    function storeLegendSelection(id, selected) {
        try {
            localStorage.setItem(LEGEND_STORAGE_KEY + id, JSON.stringify(selected));
        }
        catch (e) {
            // ignore: storage is only a convenience
        }
    }

    function readNumberOfBuilds() {
        try {
            const stored = parseInt(localStorage.getItem(BUILDS_STORAGE_KEY), 10);
            return isNaN(stored) || stored < MIN_NUMBER_OF_BUILDS ? DEFAULT_NUMBER_OF_BUILDS : stored;
        }
        catch (e) {
            return DEFAULT_NUMBER_OF_BUILDS;
        }
    }

    function storeNumberOfBuilds(numberOfBuilds) {
        try {
            localStorage.setItem(BUILDS_STORAGE_KEY, String(numberOfBuilds));
        }
        catch (e) {
            // ignore: storage is only a convenience
        }
    }

    function getChartConfiguration() {
        return JSON.stringify({numberOfBuilds: readNumberOfBuilds(), numberOfDays: 0, buildAsDomain: true});
    }

    function isValidSize(size) {
        return model.sizes.some(element => element.name === size);
    }

    /*
     * Returns the layout of the dashboard: the entries of all tiles (ID, size, visibility) in the order of the grid.
     * The stored layout may contain tiles of other jobs: these entries are kept, so that the layout of all jobs is
     * stored in one entry. Tiles that are not part of the stored layout are appended with their default values.
     */
    function readLayout() {
        const stored = readStoredLayout()
            .filter(entry => entry && typeof entry.id === 'string')
            .map(entry => ({
                id: entry.id,
                size: isValidSize(entry.size) ? entry.size : (tilesById.get(entry.id) || {}).size || 'SMALL',
                visible: entry.visible !== false
            }));
        const known = new Set(stored.map(entry => entry.id));
        model.tiles
            .filter(tile => !known.has(tile.id))
            .forEach(tile => stored.push({id: tile.id, size: tile.size, visible: tile.visible}));
        return stored;
    }

    function resetLayout() {
        const ids = new Set(model.tiles.map(tile => tile.id));
        layout = layout.filter(entry => !ids.has(entry.id))
            .concat(model.tiles.map(tile => ({id: tile.id, size: tile.size, visible: tile.visible})));
        storeLayout();
        render();
    }

    function findEntry(id) {
        return layout.find(entry => entry.id === id);
    }

    function getVisibleEntries() {
        return layout.filter(entry => entry.visible && tilesById.has(entry.id));
    }

    function isEditing() {
        return document.body.classList.contains('trends-editing');
    }

    function createButton(label, title, onClick) {
        const button = document.createElement('button');
        button.type = 'button';
        button.className = 'jenkins-button jenkins-button--tertiary';
        button.textContent = label;
        button.title = title;
        button.setAttribute('aria-label', title);
        button.addEventListener('click', onClick);
        return button;
    }

    function getSizeTitle(size) {
        return dashboard.dataset['label' + size.charAt(0) + size.slice(1).toLowerCase()] || size;
    }

    function createChevron() {
        const template = document.getElementById('trends-chevron');
        return template.content.firstElementChild.cloneNode(true);
    }

    function createTile(entry) {
        const tile = tilesById.get(entry.id);

        const element = document.createElement('div');
        element.className = 'jenkins-card trends-tile';
        element.dataset.id = entry.id;
        element.dataset.size = entry.size;

        const header = document.createElement('div');
        header.className = 'jenkins-card__title trends-tile__header';

        const title = document.createElement('span');
        title.className = 'trends-tile__title';
        title.title = tile.title;
        title.textContent = tile.title;
        const group = document.createElement('span');
        group.className = 'trends-tile__group';
        group.textContent = tile.group;
        if (tile.url) {
            const link = document.createElement('a');
            link.className = 'jenkins-card__title-link jenkins-card__reveal trends-tile__link';
            link.href = dashboard.dataset.buildUrl + tile.url;
            link.title = dashboard.dataset.labelDetails;
            link.appendChild(title);
            link.appendChild(group);
            link.appendChild(createChevron());
            header.appendChild(link);
        }
        else {
            header.appendChild(title);
            header.appendChild(group);
        }

        const tools = document.createElement('div');
        tools.className = 'jenkins-card__controls trends-tile__tools';
        model.sizes.forEach(size => {
            const button = createButton(SIZE_LABELS[size.name] || size.name, getSizeTitle(size.name), () => {
                findEntry(entry.id).size = size.name;
                storeLayout();
                render();
            });
            button.setAttribute('aria-pressed', String(size.name === entry.size));
            tools.appendChild(button);
        });
        tools.appendChild(createButton('✕', dashboard.dataset.labelRemove, () => {
            findEntry(entry.id).visible = false;
            storeLayout();
            render();
        }));
        header.appendChild(tools);
        element.appendChild(header);

        const chart = document.createElement('div');
        // no 'jenkins-card__content': Jenkins hides empty card contents, so ECharts would get a size of 0x0
        chart.className = 'trends-tile__chart';
        element.appendChild(chart);

        registerDragAndDrop(element);

        return element;
    }

    function registerDragAndDrop(element) {
        element.addEventListener('dragstart', function (event) {
            draggedId = element.dataset.id;
            element.classList.add('trends-tile--dragging');
            event.dataTransfer.effectAllowed = 'move';
            event.dataTransfer.setData('text/plain', draggedId);
        });
        element.addEventListener('dragend', function () {
            draggedId = null;
            element.classList.remove('trends-tile--dragging');
        });
        element.addEventListener('dragover', event => {
            if (draggedId && draggedId !== element.dataset.id) {
                event.preventDefault();
                event.dataTransfer.dropEffect = 'move';
            }
        });
        element.addEventListener('drop', event => {
            event.preventDefault();
            if (draggedId && draggedId !== element.dataset.id) {
                moveBefore(draggedId, element.dataset.id, isAfter(element, event));
            }
        });
    }

    function isAfter(element, event) {
        const bounds = element.getBoundingClientRect();
        return event.clientX > bounds.left + bounds.width / 2;
    }

    function moveBefore(movedId, targetId, after) {
        const moved = findEntry(movedId);
        layout = layout.filter(entry => entry !== moved);
        const index = layout.indexOf(findEntry(targetId));
        layout.splice(after ? index + 1 : index, 0, moved);
        storeLayout();
        render();
    }

    function getBuildUrl(buildNumber) {
        return dashboard.dataset.jobUrl + buildNumber + '/';
    }

    function createOptions(chartModel, size, legendSelection) {
        const textColor = getComputedStyle(document.body).getPropertyValue('--text-color') || '#333';
        const compact = size === 'SMALL';
        return {
            tooltip: {
                trigger: 'axis',
                confine: true
            },
            legend: {
                show: !compact,
                selected: legendSelection,
                type: 'scroll',
                top: 0,
                textStyle: {
                    color: textColor
                }
            },
            grid: {
                left: compact ? 0 : 10,
                right: compact ? 4 : 10,
                bottom: 0,
                top: compact ? 8 : 30,
                containLabel: true
            },
            xAxis: [{
                type: 'category',
                boundaryGap: false,
                data: chartModel.domainAxisLabels,
                axisLabel: {
                    color: textColor,
                    fontSize: compact ? 10 : 12,
                    hideOverlap: true
                }
            }],
            yAxis: [{
                type: 'value',
                min: chartModel.zeroBasedYAxis ? 0 : (chartModel.rangeMin ?? 'dataMin'),
                max: chartModel.rangeMax ?? 'dataMax',
                splitNumber: compact ? 2 : 5,
                axisLabel: {
                    color: textColor,
                    fontSize: compact ? 10 : 12
                },
                minInterval: chartModel.integerRangeAxis ? 1 : null
            }],
            series: chartModel.series.map(series => compact ? Object.assign({}, series, {symbol: 'none'}) : series)
        };
    }

    function openBuild(chart, chartModel, tile, event) {
        const pointInGrid = chart.convertFromPixel('grid', [event.offsetX, event.offsetY]);
        const index = pointInGrid ? pointInGrid[0] : -1;
        if (index >= 0 && index < chartModel.buildNumbers.length) {
            const url = getBuildUrl(chartModel.buildNumbers[index]) + (tile.url || '');
            if (event.event && (event.event.ctrlKey || event.event.metaKey)) {
                window.open(url, '_blank');
            }
            else {
                window.location.assign(url);
            }
        }
    }

    function loadChart(element) {
        const id = element.dataset.id;
        const tile = tilesById.get(id);
        const chartElement = element.querySelector('.trends-tile__chart');
        const chart = echarts.init(chartElement);
        charts.set(id, chart);
        chart.showLoading();

        trendsProxy.getTrendModel(id, getChartConfiguration(), function (response) {
            if (charts.get(id) !== chart) {
                return; // the tile has been rendered again in the meantime
            }
            chart.hideLoading();
            const chartModel = JSON.parse(echartsJenkinsApi.resolveJenkinsColors(response.responseJSON));
            echartsJenkinsApi.fixEmphasis(chartModel);
            chart.setOption(createOptions(chartModel, element.dataset.size, readLegendSelection(id)), true);
            chart.on('legendselectchanged', params => storeLegendSelection(id, params.selected));
            chart.getZr().on('click', event => {
                // only clicks into the grid open a build: clicks on the legend select the visible series
                if (!isEditing() && chart.containPixel('grid', [event.offsetX, event.offsetY])) {
                    openBuild(chart, chartModel, tile, event);
                }
            });
        });
    }

    const observer = new IntersectionObserver(entries => {
        entries.filter(entry => entry.isIntersecting).forEach(entry => {
            observer.unobserve(entry.target);
            loadChart(entry.target);
        });
    }, {rootMargin: '200px'});

    const resizeObserver = new ResizeObserver(entries => {
        entries.forEach(entry => {
            const chart = charts.get(entry.target.closest('.trends-tile').dataset.id);
            if (chart) {
                chart.resize();
            }
        });
    });

    function disposeCharts() {
        observer.disconnect();
        resizeObserver.disconnect();
        charts.forEach(chart => chart.dispose());
        charts.clear();
    }

    function addTile(id) {
        const entry = findEntry(id);
        entry.visible = true;
        layout = layout.filter(element => element !== entry).concat(entry);
        storeLayout();
        render();
    }

    function renderAvailableCharts() {
        const container = document.getElementById('trends-available-groups');
        container.replaceChildren();

        const hidden = model.tiles.filter(tile => !findEntry(tile.id).visible);
        document.getElementById('trends-available-empty').classList.toggle('jenkins-hidden', hidden.length > 0);

        const groups = new Map();
        hidden.forEach(tile => {
            if (!groups.has(tile.group)) {
                groups.set(tile.group, []);
            }
            groups.get(tile.group).push(tile);
        });
        groups.forEach(function (tiles, name) {
            const group = document.createElement('div');
            group.className = 'trends-available__group';
            const heading = document.createElement('h3');
            heading.textContent = name;
            group.appendChild(heading);
            tiles.forEach(tile => {
                const item = document.createElement('div');
                item.className = 'trends-available__item';
                const label = document.createElement('span');
                label.textContent = tile.title;
                item.appendChild(label);
                item.appendChild(createButton('+', dashboard.dataset.labelAdd, () => addTile(tile.id)));
                group.appendChild(item);
            });
            container.appendChild(group);
        });
    }

    function render() {
        disposeCharts();
        grid.replaceChildren();

        const visible = getVisibleEntries();
        document.getElementById('trends-empty').classList.toggle('jenkins-hidden', visible.length > 0);
        visible.forEach(entry => {
            const element = createTile(entry);
            element.draggable = isEditing();
            grid.appendChild(element);
            observer.observe(element);
            resizeObserver.observe(element.querySelector('.trends-tile__chart'));
        });
        renderAvailableCharts();
    }

    function toggleEditMode() {
        const editing = !isEditing();
        document.body.classList.toggle('trends-editing', editing);
        const button = document.getElementById('trends-edit');
        button.querySelector('.trends-edit-label').textContent
            = editing ? button.dataset.doneLabel : button.dataset.editLabel;
        grid.querySelectorAll('.trends-tile').forEach(function (element) {
            element.draggable = editing;
        });
    }

    const buildsInput = document.getElementById('trends-builds');
    buildsInput.value = readNumberOfBuilds();
    buildsInput.addEventListener('change', () => {
        const numberOfBuilds = parseInt(buildsInput.value, 10);
        if (isNaN(numberOfBuilds) || numberOfBuilds < MIN_NUMBER_OF_BUILDS) {
            buildsInput.value = readNumberOfBuilds();
            return;
        }
        storeNumberOfBuilds(numberOfBuilds);
        render();
    });

    /*
     * Computes the height of the rows from the width of the columns, so that the cells keep their proportions. The
     * number of columns is computed in the same way as 'auto-fill' does in the CSS grid: the computed template of the
     * grid cannot be used, since it also contains the implicit columns of tiles that span two columns.
     */
    function updateRowHeight() {
        const style = getComputedStyle(grid);
        const width = grid.clientWidth;
        const gap = parseFloat(style.columnGap) || 0;
        const minColumnWidth = parseFloat(style.getPropertyValue('--trends-min-column-width')) || 260;
        const columns = Math.max(1, Math.floor((width + gap) / (minColumnWidth + gap)));
        const columnWidth = (width - (columns - 1) * gap) / columns;
        const rowHeight = Math.round(Math.min(MAX_ROW_HEIGHT, Math.max(MIN_ROW_HEIGHT, columnWidth * ROW_HEIGHT_RATIO)));

        grid.style.setProperty('--trends-row-height', rowHeight + 'px');
        grid.classList.toggle('trends-grid--single-column', columns === 1);
    }

    new ResizeObserver(updateRowHeight).observe(grid);
    updateRowHeight();

    document.getElementById('trends-edit').addEventListener('click', toggleEditMode);
    document.getElementById('trends-reset').addEventListener('click', resetLayout);

    if (window.matchMedia) {
        window.matchMedia('(prefers-color-scheme: dark)').addEventListener('change', render);
    }

    render();
})();
