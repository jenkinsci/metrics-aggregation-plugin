/* global trendsProxy, echarts, echartsJenkinsApi, dialog */

/*
 * Renders the trend dashboard: the trend charts of all providers as tiles in a grid. In the edit mode, the user changes
 * the size of each tile, the order of the tiles (drag and drop), and adds charts using the gallery dialog. The layout is stored in the local storage of the
 * browser, so it is the same for all builds and jobs. The models of the charts are loaded asynchronously when a tile
 * becomes visible (TrendsRunTab#getTrendModel). In the view mode, each chart can be expanded to the full width of the
 * dashboard: the other charts are hidden until the chart is collapsed again.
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
    const chartModels = new Map(); // ID of the tile -> loaded model of the chart
    const EXPAND_TRANSITION_NAME = 'trends-expanded-tile';
    let layout = readLayout();
    let draggedId = null;
    let expandedId = null; // ID of the tile that is expanded to the full width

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

    function createIcon(templateId) {
        const template = document.getElementById(templateId);
        return template.content.firstElementChild.cloneNode(true);
    }

    function createChevron() {
        return createIcon('trends-chevron');
    }

    function createExpandButton(id) {
        const button = document.createElement('button');
        button.type = 'button';
        button.className = 'jenkins-button jenkins-button--tertiary trends-tile__expand';
        button.addEventListener('click', () => setExpanded(expandedId === id ? null : id));
        updateExpandButton(button, id === expandedId);
        return button;
    }

    function updateExpandButton(button, expanded) {
        const label = expanded ? dashboard.dataset.labelCollapse : dashboard.dataset.labelExpand;
        button.replaceChildren(createIcon(expanded ? 'trends-collapse' : 'trends-expand'));
        button.title = label;
        button.setAttribute('aria-label', label);
        button.setAttribute('aria-expanded', String(expanded));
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
        header.appendChild(createExpandButton(entry.id));
        element.appendChild(header);
        element.classList.toggle('trends-tile--expanded', entry.id === expandedId);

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

    /*
     * Loads the model of the specified chart and renders it in the ECharts instance. The callback is invoked with the
     * model, unless the instance has been disposed in the meantime (the tile or the preview has been rendered again).
     */
    function loadModel(chart, id, size, onLoaded) {
        chart.showLoading();
        trendsProxy.getTrendModel(id, getChartConfiguration(), function (response) {
            if (chart.isDisposed()) {
                return;
            }
            chart.hideLoading();
            const chartModel = JSON.parse(echartsJenkinsApi.resolveJenkinsColors(response.responseJSON));
            echartsJenkinsApi.fixEmphasis(chartModel);
            chart.setOption(createOptions(chartModel, size, readLegendSelection(id)), true);
            chart.on('legendselectchanged', params => storeLegendSelection(id, params.selected));
            onLoaded(chartModel);
        });
    }

    // an expanded chart has enough space for the legend and the symbols, even if the tile is small
    function getChartSize(element) {
        return element.dataset.id === expandedId ? 'LARGE' : element.dataset.size;
    }

    function loadChart(element) {
        const id = element.dataset.id;
        const tile = tilesById.get(id);
        const chart = echarts.init(element.querySelector('.trends-tile__chart'));
        charts.set(id, chart);

        loadModel(chart, id, getChartSize(element), chartModel => {
            chartModels.set(id, chartModel);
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
        // the charts of hidden tiles (while another chart is expanded) have no size
        entries.filter(entry => entry.contentRect.width > 0).forEach(entry => {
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
        chartModels.clear();
    }

    /*
     * Expands the specified tile to the full width of the dashboard and hides the other tiles, or shows all tiles again
     * if the ID is null. The charts of the expanded (or collapsed) tile are rendered again, so that the options (legend,
     * symbols) match the new size. The charts of the other tiles stay as they are.
     */
    function setExpanded(id) {
        const previousId = expandedId;
        const animated = findTile(id || previousId);
        if (!animated || !document.startViewTransition
                || window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
            updateExpanded(id, previousId);
            return;
        }
        // the browser morphs the tile from the old to the new position and size, the other tiles fade out (or in)
        animated.style.viewTransitionName = EXPAND_TRANSITION_NAME;
        const transition = document.startViewTransition(() => updateExpanded(id, previousId));
        transition.finished.finally(() => {
            animated.style.viewTransitionName = '';
        });
    }

    function findTile(id) {
        return id ? grid.querySelector('.trends-tile[data-id="' + CSS.escape(id) + '"]') : null;
    }

    function updateExpanded(id, previousId) {
        expandedId = id;
        grid.classList.toggle('trends-grid--expanded', expandedId !== null);
        grid.querySelectorAll('.trends-tile').forEach(element => {
            const tileId = element.dataset.id;
            const expanded = tileId === expandedId;
            element.classList.toggle('trends-tile--expanded', expanded);
            updateExpandButton(element.querySelector('.trends-tile__expand'), expanded);
            if (tileId === expandedId || tileId === previousId) {
                updateChart(element);
            }
        });
        const focused = findTile(id || previousId);
        if (focused) {
            focused.scrollIntoView({block: id ? 'nearest' : 'center'});
            focused.querySelector('.trends-tile__expand').focus({preventScroll: true});
        }
    }

    /*
     * Renders the already loaded chart in the new size of the tile: the model is not loaded again, so the chart is
     * shown immediately (also in the final state of the transition). Charts that have not been loaded yet are loaded
     * by the intersection observer as soon as they become visible.
     */
    function updateChart(element) {
        const id = element.dataset.id;
        const chart = charts.get(id);
        const chartModel = chartModels.get(id);
        if (chart && chartModel) {
            chart.resize();
            chart.setOption(createOptions(chartModel, getChartSize(element), readLegendSelection(id)), true);
        }
    }

    function addTile(id, size) {
        const entry = findEntry(id);
        entry.visible = true;
        entry.size = size;
        layout = layout.filter(element => element !== entry).concat(entry);
        storeLayout();
        render();
    }

    function getHiddenTiles() {
        return model.tiles.filter(tile => !findEntry(tile.id).visible);
    }

    /*
     * Opens the gallery of the charts that are not shown in the dashboard. The gallery shows one chart at a time as a
     * preview in the selected size. The user browses the charts with the arrow buttons, the arrow keys, the dots, or by
     * swiping, and adds the selected chart to the dashboard. The gallery stays open, so that several charts can be
     * added one after another.
     */
    function openGallery() {
        const template = document.getElementById('trends-gallery-template');
        const gallery = template.content.firstElementChild.cloneNode(true);
        const preview = gallery.querySelector('.trends-gallery__preview');
        const chartElement = gallery.querySelector('.trends-gallery__chart');
        let group = '';
        let index = 0;
        let size = 'SMALL';
        let chart = null;

        function getCandidates() {
            return getHiddenTiles().filter(tile => !group || tile.group === group);
        }

        function disposePreview() {
            if (chart) {
                chart.dispose();
                chart = null;
            }
        }

        function showPreview() {
            disposePreview();
            const candidates = getCandidates();
            const empty = candidates.length === 0;
            gallery.querySelector('.trends-gallery__content').classList.toggle('jenkins-hidden', empty);
            gallery.querySelector('.trends-gallery__empty').classList.toggle('jenkins-hidden', !empty);
            renderFilter();
            if (empty) {
                return;
            }
            index = Math.min(index, candidates.length - 1);
            const tile = candidates[index];

            gallery.querySelector('.trends-gallery__title').textContent = tile.title;
            gallery.querySelector('.trends-gallery__group').textContent = tile.group;
            gallery.querySelector('.trends-gallery__counter').textContent = (index + 1) + ' / ' + candidates.length;
            preview.dataset.size = size;
            gallery.querySelectorAll('.trends-gallery__sizes .jenkins-button').forEach(button => {
                button.setAttribute('aria-pressed', String(button.dataset.size === size));
            });
            renderDots(candidates.length);
            const single = candidates.length < 2;
            gallery.querySelector('.trends-gallery__previous').disabled = single;
            gallery.querySelector('.trends-gallery__next').disabled = single;

            chart = echarts.init(chartElement);
            loadModel(chart, tile.id, size, () => {});
        }

        // selects the chart with the specified index (wraps around) and uses its default size
        function select(newIndex) {
            if (group && getCandidates().length === 0) {
                group = ''; // all charts of the selected source have been added: show the charts of all sources
            }
            const candidates = getCandidates();
            if (candidates.length > 0) {
                index = ((newIndex % candidates.length) + candidates.length) % candidates.length;
                size = candidates[index].size;
            }
            showPreview();
        }

        function selectGroup(name) {
            group = name;
            select(0);
        }

        function selectSize(name) {
            size = name;
            showPreview();
        }

        function renderDots(count) {
            const dots = gallery.querySelector('.trends-gallery__dots');
            dots.replaceChildren();
            for (let i = 0; i < count; i++) {
                const dot = document.createElement('button');
                dot.type = 'button';
                dot.className = 'trends-gallery__dot';
                dot.setAttribute('aria-label', (i + 1) + ' / ' + count);
                dot.setAttribute('aria-current', String(i === index));
                dot.addEventListener('click', () => select(i));
                dots.appendChild(dot);
            }
        }

        function renderFilter() {
            const filter = gallery.querySelector('.trends-gallery__filter');
            filter.replaceChildren();
            const hidden = getHiddenTiles();
            const groups = [...new Set(model.tiles.map(tile => tile.group))];
            [''].concat(groups).forEach(name => {
                const count = hidden.filter(tile => !name || tile.group === name).length;
                const label = (name || dashboard.dataset.labelAll) + ' (' + count + ')';
                const button = createButton(label, label, () => selectGroup(name));
                button.setAttribute('aria-pressed', String(name === group));
                button.disabled = count === 0;
                filter.appendChild(button);
            });
        }

        function renderSizes() {
            const sizes = gallery.querySelector('.trends-gallery__sizes');
            model.sizes.forEach(element => {
                const button = createButton(SIZE_LABELS[element.name] || element.name, getSizeTitle(element.name),
                    () => selectSize(element.name));
                button.dataset.size = element.name;
                sizes.appendChild(button);
            });
        }

        function registerSwipe() {
            let startX = null;
            preview.addEventListener('pointerdown', function (event) {
                startX = event.clientX;
            });
            preview.addEventListener('pointerup', function (event) {
                if (startX !== null && Math.abs(event.clientX - startX) > 50) {
                    select(event.clientX < startX ? index + 1 : index - 1);
                }
                startX = null;
            });
        }

        renderSizes();
        registerSwipe();
        // the preview changes its size with the selected tile size and the dialog
        new ResizeObserver(() => chart && chart.resize()).observe(chartElement);
        gallery.querySelector('.trends-gallery__previous').addEventListener('click', () => select(index - 1));
        gallery.querySelector('.trends-gallery__next').addEventListener('click', () => select(index + 1));
        gallery.querySelector('.trends-gallery__add').addEventListener('click', () => {
            addTile(getCandidates()[index].id, size);
            select(index); // the added chart is removed from the candidates, so the index points to the next chart
        });
        gallery.addEventListener('keydown', event => {
            if (event.key === 'ArrowLeft') {
                select(index - 1);
                event.preventDefault();
            }
            else if (event.key === 'ArrowRight') {
                select(index + 1);
                event.preventDefault();
            }
        });

        dialog.modal(gallery, {title: template.dataset.title, maxWidth: '900px'});
        const dialogElement = gallery.closest('dialog');
        if (dialogElement) {
            // Jenkins does not close the dialog: it handles the cancel event, plays an animation, and then removes the
            // open dialog from the document (no close event). Chrome then moves the selection of the removed dialog to
            // the next text of the page and shows a blinking text cursor there. This listener is registered after the
            // listener of Jenkins, so it runs after the dialog has been removed.
            dialogElement.addEventListener('cancel', () => {
                dialogElement.addEventListener('animationend', () => {
                    disposePreview();
                    window.getSelection().removeAllRanges();
                    document.getElementById('trends-add').focus({preventScroll: true});
                }, {once: true});
            }, {once: true});
        }
        select(0);
        gallery.focus();
    }

    function render() {
        disposeCharts();
        grid.replaceChildren();

        const visible = getVisibleEntries();
        if (!visible.some(entry => entry.id === expandedId)) {
            expandedId = null;
        }
        grid.classList.toggle('trends-grid--expanded', expandedId !== null);
        document.getElementById('trends-empty').classList.toggle('jenkins-hidden', visible.length > 0);
        visible.forEach(entry => {
            const element = createTile(entry);
            element.draggable = isEditing();
            grid.appendChild(element);
            observer.observe(element);
            resizeObserver.observe(element.querySelector('.trends-tile__chart'));
        });
    }

    function toggleEditMode() {
        const editing = !isEditing();
        if (editing && expandedId) {
            setExpanded(null); // the layout of all tiles is changed in the edit mode
        }
        document.body.classList.toggle('trends-editing', editing);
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
    document.getElementById('trends-add').addEventListener('click', openGallery);
    document.addEventListener('keydown', event => {
        if (event.key === 'Escape' && expandedId && !document.querySelector('dialog[open]')) {
            setExpanded(null);
        }
    });

    if (window.matchMedia) {
        window.matchMedia('(prefers-color-scheme: dark)').addEventListener('change', render);
    }

    render();
})();
