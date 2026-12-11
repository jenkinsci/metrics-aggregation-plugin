package io.jenkins.plugins.metrics.providers;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import edu.hm.hafner.echarts.BuildResult;
import hudson.model.Run;
import io.jenkins.plugins.analysis.core.model.AnalysisResult;
import io.jenkins.plugins.analysis.core.model.ResultAction;
import io.jenkins.plugins.analysis.core.util.AnalysisBuildResult;
import io.jenkins.plugins.analysis.core.util.IssuesStatisticsBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.Test;

/**
 * Tests the class {@link CompositeWarningsHistory}.
 *
 * @author Ullrich Hafner
 */
class CompositeWarningsHistoryTest {
    @Test
    void shouldSumUpResultsOfAllToolsPerBuildAndSkipBuildsWithoutResults() {
        var first = createRun(1, List.of(createAction(3)));
        var second = createRun(2, List.of());
        var third = createRun(3, List.of(createAction(1), createAction(2)));
        doReturn(second).when(third).getPreviousBuild();
        doReturn(first).when(second).getPreviousBuild();

        List<BuildResult<AnalysisBuildResult>> results = new ArrayList<>();
        new CompositeWarningsHistory(third).forEach(results::add);

        assertThat(results).extracting(result -> result.getBuild().getNumber()).containsExactly(3, 1);
        assertThat(results)
                .extracting(result -> result.getResult().getTotalSize())
                .containsExactly(3, 3);
    }

    @Test
    void shouldBeEmptyWithoutResults() {
        var iterator = new CompositeWarningsHistory(createRun(1, List.of())).iterator();

        assertThat(iterator.hasNext()).isFalse();
        assertThatThrownBy(iterator::next).isInstanceOf(NoSuchElementException.class);
    }

    private Run<?, ?> createRun(final int number, final List<ResultAction> actions) {
        Run<?, ?> run = mock(Run.class);
        when(run.getNumber()).thenReturn(number);
        when(run.getDisplayName()).thenReturn("#" + number);
        when(run.getActions(ResultAction.class)).thenReturn(actions);
        return run;
    }

    private ResultAction createAction(final int size) {
        var result = mock(AnalysisResult.class);
        when(result.getTotals())
                .thenReturn(
                        new IssuesStatisticsBuilder().setTotalNormalSize(size).build());
        when(result.getSizePerOrigin()).thenReturn(Map.of());
        var action = mock(ResultAction.class);
        when(action.getResult()).thenReturn(result);
        return action;
    }
}
