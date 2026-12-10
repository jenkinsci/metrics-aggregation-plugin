package io.jenkins.plugins.metrics.providers;

import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.coverage.Value;
import edu.hm.hafner.util.FilteredLog;
import hudson.model.Run;
import io.jenkins.plugins.forensics.miner.CommitStatistics;
import io.jenkins.plugins.forensics.miner.FileStatistics;
import io.jenkins.plugins.forensics.miner.ForensicsBuildAction;
import io.jenkins.plugins.metrics.model.MetricsProvider;
import io.jenkins.plugins.metrics.model.PathNormalizer;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.jenkinsci.plugins.variant.OptionalExtension;

/**
 * Provides the metrics of the forensics plugins: the number of authors and commits and the code churn of each file.
 * The root of the tree contains the number of distinct authors and commits of the project.
 * The paths of the files are relative to the root of the repository, so the repository needs to be checked out into
 * the root of the workspace.
 *
 * @author Ullrich Hafner
 */
@OptionalExtension(requirePlugins = "forensics-api")
public class ForensicsMetricsProvider extends MetricsProvider {
    static final String ID = "forensics";

    private final PathNormalizer normalizer = new PathNormalizer();

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public String getDisplayName() {
        return Messages.Forensics_displayName();
    }

    @Override
    public Set<Metric> getProvidedMetrics() {
        return EnumSet.of(Metric.AUTHORS, Metric.COMMITS, Metric.CODE_CHURN);
    }

    @Override
    public Node createTree(final Run<?, ?> run, final FilteredLog log) {
        var root = new ModuleNode(getDisplayName());
        var files = run.getActions(ForensicsBuildAction.class).stream()
                .map(ForensicsBuildAction::getResult)
                .flatMap(statistics -> statistics.getFileStatistics().stream())
                .toList();
        files.stream().map(this::createFile).forEach(root::addChild);
        if (!files.isEmpty()) {
            addProjectValues(root, files);
        }
        return root;
    }

    // A commit or author is part of the statistics of every changed file, so the values of the project are computed
    // from the distinct commits of all files
    private void addProjectValues(final ModuleNode root, final List<FileStatistics> files) {
        var commits = files.stream()
                .map(FileStatistics::getCommits)
                .flatMap(Collection::stream)
                .toList();
        var statistics = new CommitStatistics(commits);
        root.addValue(new Value(Metric.AUTHORS, statistics.getAuthorCount()));
        root.addValue(new Value(Metric.COMMITS, statistics.getCommitCount()));
    }

    private FileNode createFile(final FileStatistics statistics) {
        var path = normalizer.normalize(statistics.getFileName());
        var file = new FileNode(normalizer.getFileName(path), path);
        file.addValue(new Value(Metric.AUTHORS, statistics.getNumberOfAuthors()));
        file.addValue(new Value(Metric.COMMITS, statistics.getNumberOfCommits()));
        file.addValue(new Value(Metric.CODE_CHURN, statistics.getAbsoluteChurn()));
        return file;
    }
}
