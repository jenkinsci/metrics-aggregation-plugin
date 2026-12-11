package io.jenkins.plugins.metrics.providers;

import static edu.hm.hafner.coverage.assertions.Assertions.*;
import static org.mockito.Mockito.*;

import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Rate;
import edu.hm.hafner.coverage.Value;
import edu.hm.hafner.util.FilteredLog;
import hudson.model.Run;
import hudson.tasks.junit.CaseResult;
import hudson.tasks.junit.CaseResult.Status;
import hudson.tasks.junit.SuiteResult;
import hudson.tasks.junit.TestResult;
import hudson.tasks.junit.TestResultAction;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests the class {@link JUnitMetricsProvider}.
 *
 * @author Ullrich Hafner
 */
class JUnitMetricsProviderTest {
    private static final String FOO_TEST = "edu.hm.hafner.FooTest";
    private static final String BAR_TEST = "edu.hm.hafner.BarTest";

    @Test
    void shouldProvideTests() {
        var provider = new JUnitMetricsProvider();

        assertThat(provider.getId()).isEqualTo("junit");
        assertThat(provider.getDisplayName()).isEqualTo(Messages.JUnit_displayName());
        assertThat(provider.getProvidedMetrics()).containsExactly(Metric.TESTS, Metric.TEST_SUCCESS_RATE);
    }

    @Test
    void shouldCreateEmptyTreeWithoutResults() {
        var tree = createProvider(false).createTree(createRun(), createLog());

        assertThat(tree.getAllFileNodes()).isEmpty();
    }

    @Test
    void shouldCountTestsOfEachTestClass() {
        var first = createAction(createSuite(FOO_TEST, FOO_TEST, FOO_TEST + "$NestedTest"), createSuite(BAR_TEST));
        var second = createAction(createSuite(FOO_TEST));

        var tree = createProvider(false).createTree(createRun(first, second), createLog());

        assertThat(tree.getAllFileNodes())
                .extracting(FileNode::getRelativePath)
                .containsExactly("edu/hm/hafner/BarTest.java", "edu/hm/hafner/FooTest.java");
        assertThat(tree.getAllFileNodes()).first().satisfies(file -> {
            assertThat(file).hasName("BarTest.java");
            assertThat(file.getValue(Metric.TESTS)).contains(new Value(Metric.TESTS, 1));
        });
        assertThat(tree.getAllFileNodes()).last().satisfies(file -> {
            assertThat(file).hasName("FooTest.java");
            assertThat(file.getValue(Metric.TESTS)).contains(new Value(Metric.TESTS, 4));
        });
    }

    @Test
    void shouldComputeSuccessRateWithoutSkippedTests() {
        var suite = createSuite(
                createCase(FOO_TEST, Status.PASSED),
                createCase(FOO_TEST, Status.PASSED),
                createCase(FOO_TEST, Status.PASSED),
                createCase(FOO_TEST, Status.FAILED),
                createCase(FOO_TEST, Status.SKIPPED),
                createCase(BAR_TEST, Status.SKIPPED));

        var tree = createProvider(false).createTree(createRun(createAction(suite)), createLog());

        assertThat(tree.getAllFileNodes()).first().satisfies(file -> {
            assertThat(file).hasName("BarTest.java");
            assertThat(file.getValue(Metric.TESTS)).contains(new Value(Metric.TESTS, 1));
            assertThat(file.getValue(Metric.TEST_SUCCESS_RATE)).isEmpty();
        });
        assertThat(tree.getAllFileNodes()).last().satisfies(file -> {
            assertThat(file).hasName("FooTest.java");
            assertThat(file.getValue(Metric.TESTS)).contains(new Value(Metric.TESTS, 5));
            assertThat(file.getValue(Metric.TEST_SUCCESS_RATE)).contains(new Rate(Metric.TEST_SUCCESS_RATE, 3, 4));
        });
        assertThat(tree.getValue(Metric.TEST_SUCCESS_RATE)).contains(new Rate(Metric.TEST_SUCCESS_RATE, 3, 4));
    }

    @Test
    void shouldSkipTestsWithoutClassName() {
        var tree = createProvider(false).createTree(createRun(createAction(createSuite(""))), createLog());

        assertThat(tree.getAllFileNodes()).isEmpty();
    }

    @Test
    void shouldSkipResultsIfCoveragePluginReportsTests() {
        var log = createLog();

        var tree = createProvider(true).createTree(createRun(createAction(createSuite(FOO_TEST))), log);

        assertThat(tree.getAllFileNodes()).isEmpty();
        assertThat(log.getInfoMessages()).singleElement().asString().contains("coverage plugin");
    }

    @Test
    void shouldCreatePathOfTestClass() {
        assertThat(JUnitMetricsProvider.getPath(FOO_TEST)).isEqualTo("edu/hm/hafner/FooTest.java");
        assertThat(JUnitMetricsProvider.getPath(FOO_TEST + "$Inner$Deeper")).isEqualTo("edu/hm/hafner/FooTest.java");
        assertThat(JUnitMetricsProvider.getPath("FooTest")).isEqualTo("FooTest.java");
    }

    private JUnitMetricsProvider createProvider(final boolean hasCoverageTests) {
        return new JUnitMetricsProvider(run -> hasCoverageTests);
    }

    private Run<?, ?> createRun(final TestResultAction... actions) {
        Run<?, ?> run = mock(Run.class);
        when(run.getActions(TestResultAction.class)).thenReturn(List.of(actions));
        return run;
    }

    private TestResultAction createAction(final SuiteResult... suites) {
        var result = mock(TestResult.class);
        when(result.getSuites()).thenReturn(List.of(suites));
        var action = mock(TestResultAction.class);
        when(action.getResult()).thenReturn(result);
        return action;
    }

    private SuiteResult createSuite(final String... classNames) {
        return createSuite(Arrays.stream(classNames)
                .map(className -> createCase(className, Status.PASSED))
                .toArray(CaseResult[]::new));
    }

    private SuiteResult createSuite(final CaseResult... cases) {
        var suite = mock(SuiteResult.class);
        when(suite.getCases()).thenReturn(List.of(cases));
        return suite;
    }

    private CaseResult createCase(final String className, final Status status) {
        var testCase = mock(CaseResult.class);
        when(testCase.getClassName()).thenReturn(className);
        when(testCase.isPassed()).thenReturn(status == Status.PASSED);
        when(testCase.isFailed()).thenReturn(status == Status.FAILED);
        return testCase;
    }

    private FilteredLog createLog() {
        return new FilteredLog("Errors");
    }
}
