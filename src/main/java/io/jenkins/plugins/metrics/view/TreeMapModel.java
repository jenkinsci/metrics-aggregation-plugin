package io.jenkins.plugins.metrics.view;

import edu.hm.hafner.coverage.Coverage;
import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.MetricAggregation;
import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.coverage.PackageNode;
import edu.hm.hafner.coverage.Value;
import hudson.Functions;
import hudson.model.ModelObject;
import hudson.model.Run;
import io.jenkins.plugins.metrics.model.FolderValues;
import io.jenkins.plugins.metrics.model.MetricsProvider;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.apache.commons.lang3.StringUtils;
import org.kohsuke.stapler.bind.JavaScriptMethod;
import tools.jackson.databind.ObjectMapper;

/**
 * Server side model that provides the data for the tree map of the insights tab (URL {@code insights/treemap}). The
 * tree map shows the folders and files of the aggregated tree: the size of each file is given by an absolute metric
 * (e.g., the lines of code), the color by the value of another metric that can be freely selected on the client side
 * (see {@code treemap-model.js}). The colors are computed in the browser using two thresholds, so this model only
 * delivers the hierarchy and the values of the nodes.
 *
 * @author Ullrich Hafner
 */
public class TreeMapModel implements ModelObject {
    static final String URL = "treemap";

    private static final String SLASH = "/";
    private static final String NO_VALUE = "-";

    private final MetricsRunTab tab;
    private final Node tree;
    private final FolderValues folderValues;
    private final List<MetricsProvider> providers;
    private final Locale locale;

    /**
     * Creates a new {@link TreeMapModel}.
     *
     * @param tab the insights tab that owns this model
     * @param tree the aggregated tree of metrics
     * @param folderValues the values of the folders that are not the aggregation of the values of their files
     * @param providers the providers of the metrics
     */
    TreeMapModel(
            final MetricsRunTab tab,
            final Node tree,
            final FolderValues folderValues,
            final List<MetricsProvider> providers) {
        this(tab, tree, folderValues, providers, Functions.getCurrentLocale());
    }

    TreeMapModel(
            final MetricsRunTab tab,
            final Node tree,
            final FolderValues folderValues,
            final List<MetricsProvider> providers,
            final Locale locale) {
        this.tab = tab;
        this.tree = tree;
        this.folderValues = folderValues;
        this.providers = List.copyOf(providers);
        this.locale = locale;
    }

    @Override
    public String getDisplayName() {
        return Messages.TreeMap_displayName();
    }

    public Run<?, ?> getObject() {
        return tab.getRun();
    }

    public MetricsRunTab getTab() {
        return tab;
    }

    /**
     * Returns the aggregations that can be used to compute the value of a node, mapped to their localized names.
     *
     * @return the aggregations
     */
    public Map<String, String> getAggregations() {
        var aggregations = new LinkedHashMap<String, String>();
        aggregations.put(MetricAggregation.OVERALL.name(), Messages.Aggregation_Overall());
        aggregations.put(MetricAggregation.MAXIMUM.name(), Messages.Aggregation_Maximum());
        aggregations.put(MetricAggregation.MINIMUM.name(), Messages.Aggregation_Minimum());
        return aggregations;
    }

    /**
     * Returns all metrics that can be visualized in the tree map: all non-container metrics that have a value for at
     * least one file.
     *
     * @return the available metrics
     */
    public List<Metric> getMetrics() {
        var metrics = EnumSet.noneOf(Metric.class);
        tree.getAllFileNodes().forEach(file -> metrics.addAll(file.getMetrics()));
        metrics.removeIf(Metric::isContainer);
        return List.copyOf(metrics);
    }

    /**
     * Returns the metrics that can be used to determine the size of the files: all metrics with absolute values.
     *
     * @return the metrics for the size of the files
     */
    public List<Metric> getSizeMetrics() {
        return getMetrics().stream()
                .filter(metric -> !metric.getUnit().isPercentage())
                .toList();
    }

    /**
     * Returns the groups of the metrics that are shown in the metric selection, in the same way as in the dialog to
     * select the columns of the table.
     *
     * @return the groups of metrics
     */
    public List<ColumnGroup> getMetricGroups() {
        var metrics = getMetrics();
        if (metrics.isEmpty()) {
            return List.of();
        }
        return new MetricGroups(EnumSet.copyOf(metrics), providers).getGroups();
    }

    /**
     * Returns whether larger values of the specified metric are better. Used by the client to initialize the
     * thresholds of the colors.
     *
     * @param metricName the name of the metric
     * @return {@code true} if larger values are better, {@code false} otherwise
     */
    public boolean isLargerBetter(final String metricName) {
        return Metric.valueOf(metricName).getTendency() == Metric.MetricTendency.LARGER_IS_BETTER;
    }

    /**
     * Returns whether the values of the specified metric are percentages.
     *
     * @param metricName the name of the metric
     * @return {@code true} if the values are percentages, {@code false} otherwise
     */
    public boolean isPercentage(final String metricName) {
        return Metric.valueOf(metricName).getUnit().isPercentage();
    }

    /**
     * Returns the hierarchy of folders and files for the ECharts tree map, as JSON. Every node contains the value of
     * the selected metric that is used for its color. The leaves (files) additionally contain their size. Files that
     * do not provide the selected metric are skipped. Folders that contain only a single folder are merged with this
     * folder.
     *
     * @param metricName the name of the metric that defines the colors
     * @param aggregation the aggregation that is used to compute the value of each node (OVERALL, MAXIMUM, MINIMUM)
     * @param sizeMetricName the name of the metric that defines the size of the files, an empty string to use the
     *         same size for all files
     * @return the root of the tree map (converted to a JSON string)
     */
    @JavaScriptMethod
    public String getTreeMap(final String metricName, final String aggregation, final String sizeMetricName) {
        var metric = Metric.valueOf(metricName);
        var sizeMetric = StringUtils.isBlank(sizeMetricName)
                ? Optional.<Metric>empty()
                : Optional.of(Metric.valueOf(sizeMetricName));
        var metricAggregation = MetricAggregation.fromString(aggregation);

        var folders = createFolderTree(metric);
        var children = folders.getChildren().stream()
                .map(child -> toTreeMapNode(child, metric, metricAggregation, sizeMetric, StringUtils.EMPTY))
                .flatMap(Optional::stream)
                .toList();
        var root = new TreeMapNode(
                tab.getRun().getFullDisplayName(),
                StringUtils.EMPTY,
                getFolderValue(FolderValues.ROOT, folders, metric, metricAggregation)
                        .map(ScatterModel::asDisplayValue)
                        .orElse(0.0),
                getFolderValue(FolderValues.ROOT, folders, metric, metricAggregation)
                        .map(value -> value.asText(locale))
                        .orElse(NO_VALUE),
                sumSizes(children),
                StringUtils.EMPTY,
                StringUtils.EMPTY,
                children);
        return new ObjectMapper().writeValueAsString(root);
    }

    // Creates a tree with one package node for each folder of the file paths. Unlike the packages of the aggregated
    // tree, which contain the whole folder in their name, the folders are nested so that the values of all levels can
    // be computed.
    private ModuleNode createFolderTree(final Metric metric) {
        var root = new ModuleNode(StringUtils.EMPTY);
        for (FileNode file : tree.getAllFileNodes()) {
            if (file.getValue(metric).isEmpty()) {
                continue;
            }
            Node parent = root;
            for (String folder : getFolders(file.getRelativePath())) {
                parent = getOrCreateFolder(parent, folder);
            }
            parent.addChild(file.copyTree());
        }
        return root;
    }

    private List<String> getFolders(final String path) {
        if (!path.contains(SLASH)) {
            return List.of();
        }
        return List.of(StringUtils.split(StringUtils.substringBeforeLast(path, SLASH), SLASH));
    }

    private Node getOrCreateFolder(final Node parent, final String name) {
        var existing = parent.getChildren().stream()
                .filter(child -> child instanceof PackageNode && child.getName().equals(name))
                .findFirst();
        if (existing.isPresent()) {
            return existing.get();
        }
        var folder = new PackageNode(name);
        parent.addChild(folder);
        return folder;
    }

    private Optional<TreeMapNode> toTreeMapNode(
            final Node node,
            final Metric metric,
            final MetricAggregation aggregation,
            final Optional<Metric> sizeMetric,
            final String parentPath) {
        if (node instanceof FileNode file) {
            return getValue(file, metric, aggregation)
                    .map(value -> new TreeMapNode(
                            file.getName(),
                            file.getRelativePath(),
                            ScatterModel.asDisplayValue(value),
                            value.asText(locale),
                            getSize(file, sizeMetric),
                            getSizeText(file, sizeMetric),
                            FileModel.createId(file.getRelativePath()),
                            List.of()));
        }

        // merge folders that contain only a single folder, e.g. src/main/java
        var folders = new ArrayList<String>();
        folders.add(node.getName());
        var current = node;
        while (current.getChildren().size() == 1 && current.getChildren().get(0) instanceof PackageNode child) {
            folders.add(child.getName());
            current = child;
        }
        var name = String.join(SLASH, folders);
        var path = parentPath.isEmpty() ? name : parentPath + SLASH + name;
        List<TreeMapNode> children = new ArrayList<>();
        for (Node child : current.getChildren()) {
            toTreeMapNode(child, metric, aggregation, sizeMetric, path).ifPresent(children::add);
        }
        if (children.isEmpty()) {
            return Optional.empty();
        }
        // metrics that count distinct elements (e.g., authors) have no value for folders without folder values
        var value = getFolderValue(path, current, metric, aggregation);
        return Optional.of(new TreeMapNode(
                name,
                path,
                value.map(ScatterModel::asDisplayValue).orElse(0.0),
                value.map(v -> v.asText(locale)).orElse(NO_VALUE),
                sumSizes(children),
                StringUtils.EMPTY,
                StringUtils.EMPTY,
                children));
    }

    // The overall value of some metrics is not the aggregation of the values of the files, e.g., the distinct authors
    private Optional<Value> getFolderValue(
            final String path, final Node node, final Metric metric, final MetricAggregation aggregation) {
        if (aggregation == MetricAggregation.OVERALL) {
            var value = folderValues.getValue(path, metric);
            if (value.isPresent()) {
                return value;
            }
        }
        return getValue(node, metric, aggregation);
    }

    private Optional<Value> getValue(final Node node, final Metric metric, final MetricAggregation aggregation) {
        return node.getValue(metric, aggregation);
    }

    private double sumSizes(final List<TreeMapNode> children) {
        return children.stream().mapToDouble(TreeMapNode::value).sum();
    }

    // Files without a value of the size metric get the minimum size, so that they are still visible
    private double getSize(final FileNode file, final Optional<Metric> sizeMetric) {
        return sizeMetric
                .flatMap(file::getValue)
                .map(TreeMapModel::asSize)
                .filter(size -> size > 0)
                .orElse(1.0);
    }

    private static double asSize(final Value value) {
        if (value instanceof Coverage coverage) {
            return coverage.getTotal();
        }
        return value.asDouble();
    }

    private String getSizeText(final FileNode file, final Optional<Metric> sizeMetric) {
        return sizeMetric
                .flatMap(file::getValue)
                .map(value -> value.asText(locale))
                .orElse(StringUtils.EMPTY);
    }

    /**
     * A node of the ECharts tree map.
     *
     * @param name the name of the node (folder or file name)
     * @param path the path of the node, relative to the workspace
     * @param metricValue the value of the selected metric as a number, used for the color of the node
     * @param metricText the formatted value of the selected metric
     * @param value the size of the node, the size of a folder is the sum of the sizes of its children
     * @param sizeText the formatted value of the size metric
     * @param fileId the ID of the file, see {@link FileModel#createId(String)}, empty for folders
     * @param children the children of the node
     */
    public record TreeMapNode(
            String name,
            String path,
            double metricValue,
            String metricText,
            double value,
            String sizeText,
            String fileId,
            List<TreeMapNode> children) {}
}
