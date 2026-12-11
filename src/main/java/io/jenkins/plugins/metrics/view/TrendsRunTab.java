package io.jenkins.plugins.metrics.view;

import edu.hm.hafner.echarts.ChartModelConfiguration;
import edu.hm.hafner.echarts.line.LinesChartModel;
import edu.hm.hafner.util.VisibleForTesting;
import edu.umd.cs.findbugs.annotations.CheckForNull;
import hudson.model.Run;
import io.jenkins.plugins.metrics.model.TileSize;
import io.jenkins.plugins.metrics.model.TrendChartDefinition;
import io.jenkins.plugins.metrics.model.TrendChartProvider;
import io.jenkins.plugins.util.JenkinsFacade;
import java.util.Arrays;
import java.util.List;
import jenkins.model.Tab;
import org.kohsuke.stapler.bind.JavaScriptMethod;
import tools.jackson.databind.ObjectMapper;

/**
 * Defines the trends tab for a run (URL {@code trends}). The tab shows the trend charts of all
 * {@link TrendChartProvider providers} as tiles in a grid. The user selects the charts and the size of each tile in
 * the browser, the selection is stored in the local storage of the browser.
 *
 * @author Ullrich Hafner
 */
public class TrendsRunTab extends Tab {
    static final String URL = "trends";
    private static final String ID_SEPARATOR = ".";

    private final Run<?, ?> run;
    private final JenkinsFacade jenkins;

    @CheckForNull
    private List<Tile> tiles; // created on demand

    /**
     * Creates a new {@link TrendsRunTab}.
     *
     * @param run
     *         the run to create the tab for
     */
    public TrendsRunTab(final Run<?, ?> run) {
        this(run, new JenkinsFacade());
    }

    @VisibleForTesting
    TrendsRunTab(final Run<?, ?> run, final JenkinsFacade jenkins) {
        super(run);

        this.run = run;
        this.jenkins = jenkins;
    }

    @Override
    @CheckForNull
    public String getIconFileName() {
        if (getTiles().isEmpty()) {
            return null; // Jenkins API: null hides the tab
        }
        return "symbol-trending-up-outline plugin-ionicons-api";
    }

    @Override
    public String getDisplayName() {
        return Messages.Trends_displayName();
    }

    @Override
    public String getUrlName() {
        return URL;
    }

    /**
     * Returns the run of this tab.
     *
     * @return the run
     */
    public Run<?, ?> getRun() {
        return run;
    }

    /**
     * Returns the tiles with the trend charts of all providers. The ID of a tile is the ID of the provider and the ID of
     * the chart, so the IDs of different providers do not clash.
     *
     * @return the tiles
     */
    List<Tile> getTiles() {
        if (tiles == null) {
            tiles = jenkins.getExtensionsFor(TrendChartProvider.class).stream()
                    .flatMap(provider -> provider.createCharts(run).stream().map(chart -> new Tile(provider, chart)))
                    .toList();
        }
        return tiles;
    }

    /**
     * Returns the tiles and the available sizes of the tiles as JSON. This JSON object is used in the browser to render
     * the grid.
     *
     * @return the tiles as JSON
     */
    @SuppressWarnings("unused") // Called by jelly view
    public String getDashboardModel() {
        return new ObjectMapper()
                .writeValueAsString(new DashboardModel(
                        getTiles().stream().map(Tile::toModel).toList(),
                        Arrays.stream(TileSize.values())
                                .map(size -> new SizeModel(size.name(), size.getColumns(), size.getRows()))
                                .toList()));
    }

    /**
     * Returns the model of the specified trend chart as JSON.
     *
     * @param id
     *         the ID of the tile
     * @param configuration
     *         JSON configuration of the chart (number of builds, etc.)
     *
     * @return the model of the chart as JSON, an empty chart if there is no such tile
     */
    @JavaScriptMethod
    public String getTrendModel(final String id, final String configuration) {
        var chartConfiguration = ChartModelConfiguration.fromJson(configuration);
        return getTiles().stream()
                .filter(tile -> tile.getId().equals(id))
                .findFirst()
                .map(tile -> tile.chart().createModel(chartConfiguration))
                .orElseGet(() -> new ObjectMapper().writeValueAsString(new LinesChartModel()));
    }

    /**
     * A tile of the dashboard: a trend chart of a provider.
     *
     * @param provider
     *         the provider of the chart
     * @param chart
     *         the chart
     */
    record Tile(TrendChartProvider provider, TrendChartDefinition chart) {
        String getId() {
            return provider.getId() + ID_SEPARATOR + chart.getId();
        }

        TileModel toModel() {
            return new TileModel(
                    getId(),
                    provider.getDisplayName(),
                    chart.getDisplayName(),
                    chart.getDefaultSize().name(),
                    chart.isVisibleByDefault(),
                    chart.getUrl().orElse(""));
        }
    }

    /**
     * The model of the dashboard that is serialized to JSON.
     *
     * @param tiles
     *         the available tiles
     * @param sizes
     *         the available sizes of the tiles
     */
    record DashboardModel(List<TileModel> tiles, List<SizeModel> sizes) {}

    /**
     * The model of a tile that is serialized to JSON.
     *
     * @param id
     *         the ID of the tile
     * @param group
     *         the name of the provider
     * @param title
     *         the title of the chart
     * @param size
     *         the default size of the tile
     * @param visible
     *         determines whether the tile is shown by default
     * @param url
     *         the URL of the details relative to the build, empty if there are no details
     */
    record TileModel(String id, String group, String title, String size, boolean visible, String url) {}

    /**
     * The model of a size of a tile that is serialized to JSON.
     *
     * @param name
     *         the name of the size
     * @param columns
     *         the number of columns of the tile
     * @param rows
     *         the number of rows of the tile
     */
    record SizeModel(String name, int columns, int rows) {}
}
