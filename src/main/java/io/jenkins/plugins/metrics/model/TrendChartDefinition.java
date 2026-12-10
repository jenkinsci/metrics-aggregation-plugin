package io.jenkins.plugins.metrics.model;

import edu.hm.hafner.echarts.ChartModelConfiguration;
import java.util.Optional;
import java.util.function.Function;
import org.apache.commons.lang3.StringUtils;
import tools.jackson.databind.ObjectMapper;

/**
 * A trend chart that is shown as a tile in the trend dashboard. The chart is bound to the build that has been passed
 * to {@link TrendChartProvider#createCharts(hudson.model.Run)}: the model of the chart shows the history of the
 * results up to this build. The model is created on demand only, when the tile is rendered in the browser.
 *
 * <p>
 * The chart model must be a {@code LinesChartModel} of {@code echarts-build-trends}, either from the package
 * {@code edu.hm.hafner.echarts} or {@code edu.hm.hafner.echarts.line}: both are serialized to the same JSON
 * representation.
 * </p>
 *
 * <p>
 * Instances are immutable: the {@code with} methods return a modified copy.
 * </p>
 *
 * @author Ullrich Hafner
 */
public final class TrendChartDefinition {
    private final String id;
    private final String displayName;
    private final Function<ChartModelConfiguration, ?> modelFactory;
    private final TileSize defaultSize;
    private final boolean visibleByDefault;
    private final String url;

    /**
     * Creates a new trend chart that is visible by default, uses the size {@link TileSize#SMALL}, and has no link to
     * the details of the results.
     *
     * @param id
     *         the ID of the chart, must be unique within the charts of the provider and must not change between builds
     *         since the selection of the user is stored using this ID
     * @param displayName
     *         the human-readable name of the chart, shown as the title of the tile
     * @param modelFactory
     *         creates the model of the chart for a given configuration (number of builds, etc.)
     */
    public TrendChartDefinition(
            final String id, final String displayName, final Function<ChartModelConfiguration, ?> modelFactory) {
        this(id, displayName, modelFactory, TileSize.SMALL, true, StringUtils.EMPTY);
    }

    private TrendChartDefinition(
            final String id,
            final String displayName,
            final Function<ChartModelConfiguration, ?> modelFactory,
            final TileSize defaultSize,
            final boolean visibleByDefault,
            final String url) {
        this.id = id;
        this.displayName = displayName;
        this.modelFactory = modelFactory;
        this.defaultSize = defaultSize;
        this.visibleByDefault = visibleByDefault;
        this.url = url;
    }

    /**
     * Returns a copy of this chart with the specified default size.
     *
     * @param size
     *         the size of the tile if the user did not select another size
     *
     * @return the modified copy
     */
    public TrendChartDefinition withSize(final TileSize size) {
        return new TrendChartDefinition(id, displayName, modelFactory, size, visibleByDefault, url);
    }

    /**
     * Returns a copy of this chart that is hidden by default: the user can add it to the dashboard.
     *
     * @return the modified copy
     */
    public TrendChartDefinition hiddenByDefault() {
        return new TrendChartDefinition(id, displayName, modelFactory, defaultSize, false, url);
    }

    /**
     * Returns a copy of this chart with a link to the details of the results, e.g., the tab of the plugin.
     *
     * @param relativeUrl
     *         the URL of the details, relative to the URL of the build (e.g., {@code coverage})
     *
     * @return the modified copy
     */
    public TrendChartDefinition withUrl(final String relativeUrl) {
        return new TrendChartDefinition(id, displayName, modelFactory, defaultSize, visibleByDefault, relativeUrl);
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public TileSize getDefaultSize() {
        return defaultSize;
    }

    public boolean isVisibleByDefault() {
        return visibleByDefault;
    }

    /**
     * Returns the URL of the details of the results, relative to the URL of the build.
     *
     * @return the URL, or an empty {@link Optional} if there is no such page
     */
    public Optional<String> getUrl() {
        return Optional.of(url).filter(StringUtils::isNotBlank);
    }

    /**
     * Creates the model of the chart and returns its JSON representation.
     *
     * @param configuration
     *         the configuration of the chart (number of builds, etc.)
     *
     * @return the model of the chart as JSON
     */
    public String createModel(final ChartModelConfiguration configuration) {
        return new ObjectMapper().writeValueAsString(modelFactory.apply(configuration));
    }

    @Override
    public String toString() {
        return id;
    }
}
