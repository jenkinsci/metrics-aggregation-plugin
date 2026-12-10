package io.jenkins.plugins.metrics.providers;

import static edu.hm.hafner.coverage.assertions.Assertions.*;
import static org.mockito.Mockito.*;

import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Value;
import edu.hm.hafner.util.FilteredLog;
import hudson.model.Run;
import io.jenkins.plugins.forensics.miner.CommitDiffItem;
import io.jenkins.plugins.forensics.miner.FileStatistics;
import io.jenkins.plugins.forensics.miner.ForensicsBuildAction;
import io.jenkins.plugins.forensics.miner.RepositoryStatistics;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests the class {@link ForensicsMetricsProvider}.
 *
 * @author Ullrich Hafner
 */
class ForensicsMetricsProviderTest {
    @Test
    void shouldProvideCommitStatistics() {
        var provider = new ForensicsMetricsProvider();

        assertThat(provider.getId()).isEqualTo("forensics");
        assertThat(provider.getDisplayName()).isEqualTo(Messages.Forensics_displayName());
        assertThat(provider.getProvidedMetrics())
                .containsExactlyInAnyOrder(Metric.AUTHORS, Metric.COMMITS, Metric.CODE_CHURN);
    }

    @Test
    void shouldCreateEmptyTreeWithoutResults() {
        var tree = new ForensicsMetricsProvider().createTree(createRun(), createLog());

        assertThat(tree.getAllFileNodes()).isEmpty();
        assertThat(tree.getValues()).isEmpty();
    }

    @Test
    void shouldCountDistinctAuthorsAndCommitsOfProject() {
        var first = new CommitDiffItem("1", "alice", 0);
        var second = new CommitDiffItem("2", "bob", 0);
        var third = new CommitDiffItem("3", "alice", 0);
        var a = createStatistics("A.java", 2, 2, 0, first, second);
        var b = createStatistics("B.java", 2, 3, 0, first, second, third);
        var c = createStatistics("C.java", 1, 1, 0, third);
        var run = createRun(createAction(a, b), createAction(c));

        var tree = new ForensicsMetricsProvider().createTree(run, createLog());

        assertThat(tree.getValues())
                .containsExactlyInAnyOrder(new Value(Metric.AUTHORS, 2), new Value(Metric.COMMITS, 3));
        assertThat(tree.getValue(Metric.COMMITS)).contains(new Value(Metric.COMMITS, 3));
    }

    @Test
    void shouldCreateFileForEachFileStatistics() {
        var run = createRun(
                createAction(createStatistics("src\\main\\java\\A.java", 2, 5, 100)),
                createAction(createStatistics("./B.java", 1, 1, 10)));

        var tree = new ForensicsMetricsProvider().createTree(run, createLog());

        assertThat(tree.getAllFileNodes())
                .extracting(FileNode::getRelativePath)
                .containsExactly("src/main/java/A.java", "B.java");
        assertThat(tree.getAllFileNodes()).first().satisfies(file -> {
            assertThat(file).hasName("A.java");
            assertThat(file.getValue(Metric.AUTHORS)).contains(new Value(Metric.AUTHORS, 2));
            assertThat(file.getValue(Metric.COMMITS)).contains(new Value(Metric.COMMITS, 5));
            assertThat(file.getValue(Metric.CODE_CHURN)).contains(new Value(Metric.CODE_CHURN, 100));
        });
    }

    private FileStatistics createStatistics(
            final String fileName,
            final int authors,
            final int commits,
            final int churn,
            final CommitDiffItem... items) {
        var statistics = mock(FileStatistics.class);
        when(statistics.getCommits()).thenReturn(List.of(items));
        when(statistics.getFileName()).thenReturn(fileName);
        when(statistics.getNumberOfAuthors()).thenReturn(authors);
        when(statistics.getNumberOfCommits()).thenReturn(commits);
        when(statistics.getAbsoluteChurn()).thenReturn(churn);
        return statistics;
    }

    private ForensicsBuildAction createAction(final FileStatistics... files) {
        var statistics = mock(RepositoryStatistics.class);
        when(statistics.getFileStatistics()).thenReturn(List.of(files));
        var action = mock(ForensicsBuildAction.class);
        when(action.getResult()).thenReturn(statistics);
        return action;
    }

    private Run<?, ?> createRun(final ForensicsBuildAction... actions) {
        Run<?, ?> run = mock(Run.class);
        when(run.getActions(ForensicsBuildAction.class)).thenReturn(List.of(actions));
        return run;
    }

    private FilteredLog createLog() {
        return new FilteredLog("Errors");
    }
}
