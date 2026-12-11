package io.jenkins.plugins.metrics.providers;

import edu.hm.hafner.echarts.BuildResult;
import edu.umd.cs.findbugs.annotations.NonNull;
import hudson.model.Run;
import io.jenkins.plugins.analysis.core.charts.CompositeBuildResult;
import io.jenkins.plugins.analysis.core.charts.JenkinsBuild;
import io.jenkins.plugins.analysis.core.model.ResultAction;
import io.jenkins.plugins.analysis.core.util.AnalysisBuildResult;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Optional;

/**
 * The history of the warnings of all static analysis tools of a job. Starting with a given build, each build of the
 * history is mapped to a {@link CompositeBuildResult} that sums up the results of all {@link ResultAction actions} of
 * that build. Builds without any results are skipped. In contrast to aggregating the histories of the individual tools,
 * the builds are kept, so the chart can show the build numbers on the x-axis.
 *
 * <p>
 * The warnings plugin has the same class, but it is not public (see {@code CompositeBuildResultsIterable}).
 * </p>
 *
 * @author Ullrich Hafner
 */
class CompositeWarningsHistory implements Iterable<BuildResult<AnalysisBuildResult>> {
    private final Run<?, ?> start;

    /**
     * Creates a new history that starts with the specified build.
     *
     * @param start
     *         the first (i.e., latest) build of the history
     */
    CompositeWarningsHistory(final Run<?, ?> start) {
        this.start = start;
    }

    @Override
    @NonNull
    public Iterator<BuildResult<AnalysisBuildResult>> iterator() {
        return new CompositeIterator(start);
    }

    @SuppressWarnings("OptionalUsedAsFieldOrParameterType")
    private static class CompositeIterator implements Iterator<BuildResult<AnalysisBuildResult>> {
        private Optional<Run<?, ?>> cursor;

        CompositeIterator(final Run<?, ?> current) {
            cursor = findRunWithResults(Optional.of(current));
        }

        private static Optional<Run<?, ?>> findRunWithResults(final Optional<Run<?, ?>> start) {
            var run = start;
            while (run.isPresent() && run.get().getActions(ResultAction.class).isEmpty()) {
                run = Optional.ofNullable(run.get().getPreviousBuild());
            }
            return run;
        }

        @Override
        public boolean hasNext() {
            return cursor.isPresent();
        }

        @Override
        public BuildResult<AnalysisBuildResult> next() {
            if (cursor.isEmpty()) {
                throw new NoSuchElementException("No more build results available");
            }
            Run<?, ?> run = cursor.get();
            cursor = findRunWithResults(Optional.ofNullable(run.getPreviousBuild()));

            var results = run.getActions(ResultAction.class).stream()
                    .map(ResultAction::getResult)
                    .toList();
            return new BuildResult<>(new JenkinsBuild(run), new CompositeBuildResult(results));
        }
    }
}
