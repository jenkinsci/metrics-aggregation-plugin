package io.jenkins.plugins.metrics.providers;

import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Metric.MetricValueType;
import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.util.FilteredLog;
import hudson.model.Run;
import io.jenkins.plugins.coverage.metrics.steps.CoverageBuildAction;
import io.jenkins.plugins.metrics.model.MetricsProvider;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.jenkinsci.plugins.variant.OptionalExtension;

/**
 * Provides the metrics of the coverage plugin: the code coverage, mutation coverage, tests, and the software metrics
 * (e.g., lines of code or complexity). The files of all coverage results of a build are merged by their path into a single tree.
 *
 * @author Ullrich Hafner
 */
@OptionalExtension(requirePlugins = "coverage")
public class CoverageMetricsProvider extends MetricsProvider {
    static final String ID = "coverage";

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public String getDisplayName() {
        return Messages.Coverage_displayName();
    }

    @Override
    public Set<Metric> getProvidedMetrics() {
        return Arrays.stream(Metric.values())
                .filter(metric -> !metric.isContainer())
                .filter(metric -> metric.getType() != MetricValueType.FILE_METRIC)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(Metric.class)));
    }

    /**
     * Creates the tree with the files of all coverage results of the build. The results of different coverage steps
     * (e.g., code coverage, software metrics, and mutation coverage) usually contain the same files. Since the roots of
     * these results have different names, {@link Node#merge(List)} would not merge them but put them side by side into
     * a container. Therefore, the files of all results are merged by their path. Coverage metrics (e.g., line
     * coverage) that are reported for the same file by several results are logged as errors, for the software metrics
     * the worse value is used silently (e.g., the cyclomatic complexity is reported by JaCoCo and by the metrics
     * parser).
     *
     * @param run the run to get the coverage results from
     * @param log the logger for messages and errors
     * @return the tree with the merged files of all coverage results
     */
    @Override
    public Node createTree(final Run<?, ?> run, final FilteredLog log) {
        Map<String, FileNode> files = new TreeMap<>();
        Map<String, String> packages = new HashMap<>();
        for (CoverageBuildAction action : run.getActions(CoverageBuildAction.class)) {
            for (FileNode file : action.getResult().getAllFileNodes()) {
                var path = StringUtils.defaultIfBlank(file.getRelativePath(), file.getName());
                packages.putIfAbsent(path, file.getParentName());
                files.merge(path, (FileNode) file.copyTree(), (existing, added) -> merge(existing, added, log));
            }
        }

        var root = new ModuleNode(getDisplayName());
        files.forEach(
                (path, file) -> root.findOrCreatePackageNode(packages.get(path)).addChild(file));
        return root;
    }

    private FileNode merge(final FileNode existing, final FileNode added, final FilteredLog log) {
        var path = existing.getRelativePath();
        if (!existing.getName().equals(added.getName())) {
            log.logError(
                    "Skipping coverage of file '%s': the file names '%s' and '%s' do not match",
                    path, existing.getName(), added.getName());
            return existing;
        }
        var duplicates = getCoverageMetrics(existing);
        duplicates.retainAll(getCoverageMetrics(added));
        if (!duplicates.isEmpty()) {
            log.logError(
                    "Coverage %s of file '%s' is reported by several coverage results, using the worse values",
                    duplicates, path);
        }
        return (FileNode) existing.merge(added);
    }

    private Set<Metric> getCoverageMetrics(final FileNode file) {
        return file.getMetrics().stream()
                .filter(metric -> !metric.isContainer())
                .filter(metric -> metric.getType() == MetricValueType.COVERAGE)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(Metric.class)));
    }
}
