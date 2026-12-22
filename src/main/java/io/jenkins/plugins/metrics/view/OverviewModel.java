package io.jenkins.plugins.metrics.view;

import edu.hm.hafner.coverage.Coverage;
import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Metric.MetricTendency;
import edu.hm.hafner.coverage.Metric.MetricValueType;
import edu.hm.hafner.coverage.MetricAggregation;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.coverage.Value;
import hudson.Functions;
import hudson.model.ModelObject;
import hudson.model.Run;
import io.jenkins.plugins.metrics.model.MetricsProvider;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Server side model that provides the data for the overview of the insights tab (URL {@code insights/}). The overview
 * shows the values of the whole project in several cards: the number of files, the coverage metrics, the software
 * metrics, and the metrics of the files grouped by their provider (e.g., warnings or commit statistics).
 *
 * @author Ullrich Hafner
 */
@SuppressWarnings("PMD.CouplingBetweenObjects") // the model combines the values of all cards of the overview
public class OverviewModel implements ModelObject {
    /**
     * Metrics whose value for the whole project is not the sum of the values of the files: an author or a commit is
     * counted in every file that has been changed. The values of the project are stored in the root of the tree (see
     * {@link io.jenkins.plugins.metrics.model.MetricsProvider#createTree}) and are shown in the repository card. The
     * cards of the providers show no total for these metrics.
     */
    static final Set<Metric> NOT_SUMMABLE = EnumSet.of(Metric.AUTHORS, Metric.COMMITS);

    private static final String NO_VALUE = "–";

    private final MetricsRunTab tab;
    private final Node tree;
    private final List<MetricsProvider> providers;
    private final Locale locale;

    /**
     * Creates a new {@link OverviewModel}.
     *
     * @param tab the insights tab that owns this model
     * @param tree the aggregated tree of metrics
     * @param providers the providers of the metrics
     */
    OverviewModel(final MetricsRunTab tab, final Node tree, final List<MetricsProvider> providers) {
        this(tab, tree, providers, Functions.getCurrentLocale());
    }

    OverviewModel(
            final MetricsRunTab tab, final Node tree, final List<MetricsProvider> providers, final Locale locale) {
        this.tab = tab;
        this.tree = tree;
        this.providers = List.copyOf(providers);
        this.locale = locale;
    }

    @Override
    public String getDisplayName() {
        return Messages.Overview_displayName();
    }

    public Run<?, ?> getObject() {
        return tab.getRun();
    }

    public MetricsRunTab getTab() {
        return tab;
    }

    /**
     * Returns the number of files of the aggregated tree: all files, the source files, and the files with warnings.
     * These are the same numbers as in the file filter of the table.
     *
     * @return the file filters, including the number of matching files
     */
    public List<FileFilter> getFileCounts() {
        return new MetricsTableModel(MetricsRunTab.FILES_TABLE_ID, tree, providers, locale).getFileFilters();
    }

    /**
     * Returns the number of distinct authors and commits of the project. These values are stored in the root of the
     * tree, since they are not the sum of the values of the files.
     *
     * @return the values of the project, empty if no provider reports these values
     */
    public List<RepositoryCount> getRepositoryCounts() {
        return List.of(
                        createRepositoryCount(Metric.AUTHORS, Messages.Repository_Authors()),
                        createRepositoryCount(Metric.COMMITS, Messages.Repository_Commits()))
                .stream()
                .flatMap(Optional::stream)
                .toList();
    }

    private Optional<RepositoryCount> createRepositoryCount(final Metric metric, final String label) {
        return getProjectValue(metric).map(value -> new RepositoryCount(label, value.asText(locale)));
    }

    /**
     * Returns the names of the providers that report at least one metric of the aggregated tree.
     *
     * @return the display names of the providers with results, in the order of the providers
     */
    public List<String> getProviderNames() {
        var metrics = tree.getMetrics();
        return providers.stream()
                .filter(provider -> provider.getProvidedMetrics().stream().anyMatch(metrics::contains))
                .map(MetricsProvider::getDisplayName)
                .toList();
    }

    /**
     * Returns the names of the providers that report at least one metric of the aggregated tree as a single text,
     * e.g., to be shown in a tooltip.
     *
     * @return the display names of the providers with results, separated by commas
     */
    public String getProviderNamesText() {
        return String.join(", ", getProviderNames());
    }

    /**
     * Returns the coverage metrics of the whole project. Container metrics (e.g., file or package coverage) are
     * skipped, since they merely aggregate the structure of the tree.
     *
     * @return the coverage metrics, in their natural order
     */
    public List<CoverageSummary> getCoverageSummaries() {
        return getMetrics(metric -> metric.getType() == MetricValueType.COVERAGE).stream()
                .map(metric -> tree.getValue(metric))
                .flatMap(Optional::stream)
                .map(this::createCoverageSummary)
                .toList();
    }

    private CoverageSummary createCoverageSummary(final Value value) {
        if (value instanceof Coverage coverage) {
            return new CoverageSummary(
                    value.getMetric(),
                    coverage.getCoveredPercentage().toDouble(),
                    value.asText(locale),
                    coverage.getCovered(),
                    coverage.getTotal());
        }
        return new CoverageSummary(value.getMetric(), ScatterModel.asDisplayValue(value), value.asText(locale), 0, 0);
    }

    /**
     * Returns the software metrics of the whole project (e.g., lines of code or cyclomatic complexity), together
     * with the worst value of a single element (e.g., the maximum complexity of all methods).
     *
     * @return the software metrics, in their natural order
     */
    public List<MetricSummary> getSoftwareMetrics() {
        return getMetrics(metric -> MetricGroups.SOFTWARE_METRICS.contains(metric.getType())).stream()
                .map(this::createMetricSummary)
                .toList();
    }

    private MetricSummary createMetricSummary(final Metric metric) {
        var aggregation = metric.getTendency() == MetricTendency.LARGER_IS_BETTER
                ? MetricAggregation.MINIMUM
                : MetricAggregation.MAXIMUM;
        return new MetricSummary(
                metric,
                format(tree.getValue(metric)),
                format(tree.getValue(metric, aggregation)),
                aggregation == MetricAggregation.MINIMUM
                        ? Messages.Aggregation_Minimum()
                        : Messages.Aggregation_Maximum());
    }

    /**
     * Returns the metrics of the files grouped by their provider (e.g., the warnings or the commit statistics). For
     * each metric, the value of the project, the number of affected files, and the worst file are shown.
     *
     * @return the groups of file metrics, empty groups are skipped
     */
    public List<ProviderSummary> getProviderSummaries() {
        var metrics = getMetrics(metric -> metric.getType() == MetricValueType.FILE_METRIC);
        if (metrics.isEmpty()) {
            return List.of();
        }
        return new MetricGroups(EnumSet.copyOf(metrics), providers)
                .getGroups().stream()
                        .map(group -> new ProviderSummary(
                                group.getDisplayName(),
                                group.getColumns().stream()
                                        .map(option -> createFileMetricSummary(Metric.valueOf(option.getName())))
                                        .toList()))
                        .toList();
    }

    private FileMetricSummary createFileMetricSummary(final Metric metric) {
        var files = tree.getAllFileNodes().stream()
                .filter(file -> file.getValue(metric)
                        .filter(value -> value.asDouble() != 0)
                        .isPresent())
                .toList();
        var total = NOT_SUMMABLE.contains(metric) ? NO_VALUE : format(tree.getValue(metric));
        var worst = files.stream().max(createWorstFileComparator(metric));
        return new FileMetricSummary(
                metric,
                total,
                NOT_SUMMABLE.contains(metric),
                files.size(),
                worst.map(FileNode::getRelativePath).orElse(""),
                worst.flatMap(file -> file.getValue(metric))
                        .map(value -> value.asText(locale))
                        .orElse(NO_VALUE));
    }

    // The value of the project is stored in the root of the tree and is not aggregated from the files
    private Optional<Value> getProjectValue(final Metric metric) {
        return tree.getValues().stream()
                .filter(value -> value.getMetric() == metric)
                .findAny();
    }

    // The worst file is the maximum of this comparator
    private Comparator<FileNode> createWorstFileComparator(final Metric metric) {
        Comparator<FileNode> byValue = Comparator.comparingDouble(
                file -> file.getValue(metric).map(Value::asDouble).orElse(0.0));
        return metric.getTendency() == MetricTendency.LARGER_IS_BETTER ? byValue.reversed() : byValue;
    }

    private List<Metric> getMetrics(final Predicate<Metric> filter) {
        return tree.getMetrics().stream()
                .filter(metric -> !metric.isContainer())
                .filter(filter)
                .toList();
    }

    private String format(final Optional<Value> value) {
        return value.map(v -> v.asText(locale)).orElse(NO_VALUE);
    }

    /**
     * The value of a coverage metric for the whole project.
     */
    public static final class CoverageSummary {
        private final Metric metric;
        private final double percentage;
        private final String text;
        private final int covered;
        private final int total;

        CoverageSummary(
                final Metric metric, final double percentage, final String text, final int covered, final int total) {
            this.metric = metric;
            this.percentage = percentage;
            this.text = text;
            this.covered = covered;
            this.total = total;
        }

        public Metric getMetric() {
            return metric;
        }

        public String getDisplayName() {
            return metric.getDisplayName();
        }

        /**
         * Returns the percentage in the interval [0, 100], formatted with a period as decimal separator. This value is
         * read by the client to draw the ring and is not shown to the user.
         *
         * @return the percentage
         */
        public String getPercentage() {
            return String.format(Locale.ENGLISH, "%.2f", percentage);
        }

        public String getText() {
            return text;
        }

        public int getCovered() {
            return covered;
        }

        public int getTotal() {
            return total;
        }

        public int getMissed() {
            return total - covered;
        }

        /**
         * Returns whether the value is backed by the numbers of covered and missed items.
         *
         * @return {@code true} if there are items, {@code false} otherwise
         */
        public boolean hasItems() {
            return total > 0;
        }
    }

    /**
     * The value of a software metric for the whole project and the worst value of a single element.
     */
    @SuppressWarnings("PMD.DataClass") // Value object for the Jelly view
    public static final class MetricSummary {
        private final Metric metric;
        private final String total;
        private final String worst;
        private final String aggregation;

        MetricSummary(final Metric metric, final String total, final String worst, final String aggregation) {
            this.metric = metric;
            this.total = total;
            this.worst = worst;
            this.aggregation = aggregation;
        }

        public Metric getMetric() {
            return metric;
        }

        public String getDisplayName() {
            return metric.getDisplayName();
        }

        public String getTotal() {
            return total;
        }

        public String getWorst() {
            return worst;
        }

        /**
         * Returns the localized name of the aggregation that has been used to compute the worst value.
         *
         * @return the aggregation (minimum or maximum)
         */
        public String getAggregation() {
            return aggregation;
        }
    }

    /**
     * The metrics of the files of a provider.
     */
    public static final class ProviderSummary {
        private final String displayName;
        private final List<FileMetricSummary> metrics;

        ProviderSummary(final String displayName, final List<FileMetricSummary> metrics) {
            this.displayName = displayName;
            this.metrics = List.copyOf(metrics);
        }

        public String getDisplayName() {
            return displayName;
        }

        public List<FileMetricSummary> getMetrics() {
            return metrics;
        }
    }

    /**
     * The value of a file metric for the whole project, the number of affected files, and the worst file.
     */
    @SuppressWarnings("PMD.DataClass") // Value object for the Jelly view
    public static final class FileMetricSummary {
        private final Metric metric;
        private final String total;
        private final boolean notSummable;
        private final int fileCount;
        private final String worstFile;
        private final String worstValue;

        @SuppressWarnings("checkstyle:ParameterNumber")
        FileMetricSummary(
                final Metric metric,
                final String total,
                final boolean notSummable,
                final int fileCount,
                final String worstFile,
                final String worstValue) {
            this.metric = metric;
            this.total = total;
            this.notSummable = notSummable;
            this.fileCount = fileCount;
            this.worstFile = worstFile;
            this.worstValue = worstValue;
        }

        public Metric getMetric() {
            return metric;
        }

        public String getDisplayName() {
            return metric.getDisplayName();
        }

        public String getTotal() {
            return total;
        }

        /**
         * Returns whether the value of the project is not the sum of the values of the files (see
         * {@link OverviewModel#NOT_SUMMABLE}).
         *
         * @return {@code true} if the value of the project is not the sum of the values of the files, {@code false}
         *         otherwise
         */
        public boolean isNotSummable() {
            return notSummable;
        }

        public int getFileCount() {
            return fileCount;
        }

        /**
         * Returns the path of the file with the worst value.
         *
         * @return the path, or an empty string if no file has a value
         */
        public String getWorstFile() {
            return worstFile;
        }

        /**
         * Returns the ID of the file with the worst value, see {@link FileModel#createId(String)}.
         *
         * @return the ID
         */
        public String getWorstFileId() {
            return FileModel.createId(worstFile);
        }

        public String getWorstValue() {
            return worstValue;
        }
    }

    /**
     * A value of the whole repository, e.g., the number of distinct authors.
     */
    public static final class RepositoryCount {
        private final String label;
        private final String value;

        RepositoryCount(final String label, final String value) {
            this.label = label;
            this.value = value;
        }

        public String getLabel() {
            return label;
        }

        public String getValue() {
            return value;
        }
    }
}
