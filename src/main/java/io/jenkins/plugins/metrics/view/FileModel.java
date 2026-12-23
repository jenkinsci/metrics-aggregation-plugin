package io.jenkins.plugins.metrics.view;

import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import hudson.Functions;
import hudson.model.ModelObject;
import hudson.model.Run;
import io.jenkins.plugins.datatables.DefaultAsyncTableContentProvider;
import io.jenkins.plugins.datatables.TableModel;
import io.jenkins.plugins.metrics.model.MetricsProvider;
import io.jenkins.plugins.prism.SourceCodeViewModel;
import io.jenkins.plugins.prism.SourceFile;
import io.jenkins.plugins.prism.SourceStore;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.stream.Stream;
import org.apache.commons.lang3.exception.ExceptionUtils;

/**
 * Server side model for the details of a single file of the insights tab (URL {@code insights/file/<id>}). The page
 * shows the values of all metrics of the file, a table with the metrics of the methods, and the source code. The
 * source code is available only if one of the plugins stored the file in the {@link SourceStore} of the build.
 *
 * @author Ullrich Hafner
 */
public class FileModel extends DefaultAsyncTableContentProvider implements ModelObject {
    static final String URL = "file";

    private final MetricsRunTab tab;
    private final FileNode file;
    private final List<MetricsProvider> providers;
    private final Locale locale;

    /**
     * Creates a new {@link FileModel}.
     *
     * @param tab the insights tab that owns this model
     * @param file the file to show
     * @param providers the providers of the metrics
     */
    FileModel(final MetricsRunTab tab, final FileNode file, final List<MetricsProvider> providers) {
        this(tab, file, providers, Functions.getCurrentLocale());
    }

    FileModel(
            final MetricsRunTab tab, final FileNode file, final List<MetricsProvider> providers, final Locale locale) {
        super();

        this.tab = tab;
        this.file = file;
        this.providers = List.copyOf(providers);
        this.locale = locale;
    }

    /**
     * Returns the ID of the file with the specified path. The ID is part of the URL of the details of the file. It
     * depends on the path only, so the details of a file have the same URL in all builds.
     *
     * @param path the path of the file in the aggregated tree
     * @return the ID
     */
    static String createId(final String path) {
        try {
            var hash = MessageDigest.getInstance("SHA-256").digest(path.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    @Override
    public String getDisplayName() {
        return file.getName();
    }

    public Run<?, ?> getObject() {
        return tab.getRun();
    }

    public MetricsRunTab getTab() {
        return tab;
    }

    /**
     * Returns the path of the file.
     *
     * @return the path, relative to the workspace
     */
    public String getPath() {
        return file.getRelativePath();
    }

    /**
     * Returns the values of all metrics of the file. The metrics are grouped in the same way as in the dialog to
     * select the columns of the table of files.
     *
     * @return the groups of metrics, empty groups are skipped
     */
    public List<MetricGroup> getMetricGroups() {
        var metrics = file.getMetrics();
        metrics.removeIf(Metric::isContainer);
        return new MetricGroups(metrics, providers)
                .getGroups().stream()
                        .map(group -> new MetricGroup(
                                group.getDisplayName(),
                                group.getColumns().stream()
                                        .map(option -> createValue(Metric.valueOf(option.getName())))
                                        .flatMap(Optional::stream)
                                        .toList()))
                        .toList();
    }

    private Optional<MetricValue> createValue(final Metric metric) {
        return file.getValue(metric).map(value -> new MetricValue(metric.getDisplayName(), value.asText(locale)));
    }

    /**
     * Returns whether the table of methods should be shown.
     *
     * @return {@code true} if there are methods with metrics, {@code false} otherwise
     */
    public boolean hasMethods() {
        return !createMethodsTable().getMethods().isEmpty();
    }

    @Override
    public TableModel getTableModel(final String id) {
        if (MethodsTableModel.ID.equals(id)) {
            return createMethodsTable();
        }
        throw new NoSuchElementException("No such table with id " + id);
    }

    private MethodsTableModel createMethodsTable() {
        return new MethodsTableModel(file, locale);
    }

    /**
     * Returns whether the current user has the permission to view the source code.
     *
     * @return {@code true} if the source code can be shown, {@code false} otherwise
     */
    public boolean hasPermissionToViewSourceCode() {
        return SourceCodeViewModel.hasPermissionToViewSourceCode(getObject());
    }

    /**
     * Returns whether the source code of the file has been stored in the build.
     *
     * @return {@code true} if the source code is available, {@code false} otherwise
     */
    public boolean isSourceCodeAvailable() {
        return findSourceFile().isPresent();
    }

    /**
     * Returns the view that shows the source code of the file, together with the markers of all plugins (e.g., the
     * warnings and the coverage of the lines). If the user does not have the permission to view the source code, then a
     * view with a corresponding message is returned.
     *
     * @return the view of the source code
     */
    public ModelObject getSourceCode() {
        var builder = new SourceCodeViewModel.Builder(getObject(), getPath()).withoutCollapsing();
        try {
            var lines = readLines();
            findSourceFile().ifPresent(builder::withMarkersOfProviders);
            return builder.build(lines.stream());
        } catch (IOException exception) {
            return builder.withPlainText().build(Stream.of(ExceptionUtils.getMessage(exception)));
        }
    }

    private List<String> readLines() throws IOException {
        var sourceFile = findSourceFile();
        if (sourceFile.isEmpty()) {
            throw new IOException("No source code available for " + getPath());
        }
        try (var reader = new BufferedReader(getStore().openReader(sourceFile.get()))) {
            return reader.lines().toList();
        }
    }

    // The path is relative to the source folder if no provider knows the path in the workspace
    private Optional<SourceFile> findSourceFile() {
        return getStore().findBySuffix(getPath());
    }

    private SourceStore getStore() {
        return SourceStore.of(getObject());
    }

    /**
     * The values of a group of metrics.
     *
     * @param name the display name of the group
     * @param values the values of the metrics
     */
    public record MetricGroup(String name, List<MetricValue> values) {}

    /**
     * The value of a metric.
     *
     * @param name the display name of the metric
     * @param value the formatted value
     */
    public record MetricValue(String name, String value) {}
}
