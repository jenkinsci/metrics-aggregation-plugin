package io.jenkins.plugins.metrics.providers;

import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.coverage.Rate;
import edu.hm.hafner.coverage.Value;
import edu.hm.hafner.util.FilteredLog;
import edu.hm.hafner.util.VisibleForTesting;
import hudson.model.Run;
import hudson.tasks.junit.CaseResult;
import hudson.tasks.junit.SuiteResult;
import hudson.tasks.junit.TestResult;
import hudson.tasks.junit.TestResultAction;
import io.jenkins.plugins.metrics.model.MetricsProvider;
import io.jenkins.plugins.metrics.model.PathNormalizer;
import io.jenkins.plugins.util.JenkinsFacade;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.jenkinsci.plugins.variant.OptionalExtension;

/**
 * Provides the metrics of the JUnit plugin: the number of tests and the success rate of the tests of each test class.
 * The JUnit plugin reports the names of the test classes only, so the path of the file is derived from the name of the
 * class (e.g., the tests of the class {@code edu.hm.FooTest} are reported for the file {@code edu/hm/FooTest.java}).
 * The aggregator maps this path to the
 * path relative to the workspace if another provider reports the file (e.g., the forensics plugin).
 *
 * <p>
 * If the coverage plugin already reports the tests of the build (i.e., the JUnit reports have been recorded with the
 * coverage plugin as well), the results of the JUnit plugin are skipped: otherwise, the tests would be counted twice.
 * </p>
 *
 * @author Ullrich Hafner
 */
@OptionalExtension(requirePlugins = "junit")
public class JUnitMetricsProvider extends MetricsProvider {
    static final String ID = "junit";
    private static final String COVERAGE_PLUGIN = "coverage";
    private static final String NESTED_CLASS_SEPARATOR = "$";
    private static final String DEFAULT_EXTENSION = ".java";

    private final PathNormalizer normalizer = new PathNormalizer();
    private final Predicate<Run<?, ?>> hasCoverageTests;

    /**
     * Creates a new provider.
     */
    public JUnitMetricsProvider() {
        this(JUnitMetricsProvider::isRecordedByCoverage);
    }

    @VisibleForTesting
    JUnitMetricsProvider(final Predicate<Run<?, ?>> hasCoverageTests) {
        super();

        this.hasCoverageTests = hasCoverageTests;
    }

    // the classes of the coverage plugin must not be loaded if the optional plugin is not installed
    private static boolean isRecordedByCoverage(final Run<?, ?> run) {
        return new JenkinsFacade().isPluginInstalled(COVERAGE_PLUGIN) && CoverageMetricsProvider.hasTests(run);
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public String getDisplayName() {
        return Messages.JUnit_displayName();
    }

    @Override
    public Set<Metric> getProvidedMetrics() {
        return EnumSet.of(Metric.TESTS, Metric.TEST_SUCCESS_RATE);
    }

    @Override
    public Node createTree(final Run<?, ?> run, final FilteredLog log) {
        var root = new ModuleNode(getDisplayName());
        var actions = run.getActions(TestResultAction.class);
        if (actions.isEmpty()) {
            return root;
        }
        if (hasCoverageTests.test(run)) {
            log.logInfo("Skipping the JUnit results: the tests are already reported by the coverage plugin");
            return root;
        }

        var testsByPath = actions.stream()
                .map(TestResultAction::getResult)
                .map(TestResult::getSuites)
                .flatMap(Collection::stream)
                .map(SuiteResult::getCases)
                .flatMap(Collection::stream)
                .filter(testCase -> StringUtils.isNotBlank(testCase.getClassName()))
                .collect(Collectors.groupingBy(
                        testCase -> getPath(testCase.getClassName()), TreeMap::new, Collectors.toList()));
        testsByPath.forEach((path, tests) -> root.addChild(createFile(path, tests)));
        return root;
    }

    /**
     * Returns the path of the file that contains the specified test class: nested classes (e.g., the {@code @Nested}
     * classes of JUnit 5) are part of the file of the outer class.
     *
     * @param className the fully qualified name of the test class
     * @return the path of the file, relative to the source folder
     */
    static String getPath(final String className) {
        return StringUtils.substringBefore(className, NESTED_CLASS_SEPARATOR).replace('.', '/') + DEFAULT_EXTENSION;
    }

    /**
     * Creates the file with the number of tests and the success rate of the tests. The success rate is computed in the
     * same way as in the coverage model: skipped tests are not part of the rate, so a file with skipped tests only has
     * no success rate.
     *
     * @param path the path of the file
     * @param tests the tests of the file
     * @return the file
     */
    private FileNode createFile(final String path, final List<CaseResult> tests) {
        var file = new FileNode(normalizer.getFileName(path), path);
        file.addValue(new Value(Metric.TESTS, tests.size()));
        var passed = count(tests, CaseResult::isPassed);
        var executed = passed + count(tests, CaseResult::isFailed);
        if (executed > 0) {
            file.addValue(new Rate(Metric.TEST_SUCCESS_RATE, passed, executed));
        }
        return file;
    }

    private long count(final List<CaseResult> tests, final Predicate<CaseResult> filter) {
        return tests.stream().filter(filter).count();
    }
}
