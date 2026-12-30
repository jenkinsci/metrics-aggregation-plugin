package io.jenkins.plugins.metrics.view;

import static org.assertj.core.api.Assertions.*;

import edu.hm.hafner.coverage.Coverage;
import edu.hm.hafner.coverage.Coverage.CoverageBuilder;
import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.MethodNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Value;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests the class {@link MethodMatcher}.
 *
 * @author Ullrich Hafner
 */
class MethodMatcherTest {
    private static final String CLASS_NAME = "edu.hm.Parser";
    private static final String NO_SIGNATURE = "";

    @Test
    void shouldMatchOverloadedMethodsByLine() {
        var file = createFile();
        var first = addMethod(file, CLASS_NAME, "parse", 10);
        var second = addMethod(file, CLASS_NAME, "parse", 20);
        var matcher = new MethodMatcher(
                List.of(first, second),
                List.of(
                        addCoverage(file, CLASS_NAME, "parse", "(I)V", 21, 3, 1),
                        addCoverage(file, CLASS_NAME, "parse", "()V", 10, 1, 0)));

        assertThat(matcher.getCoverage(first, Metric.LINE)).contains(createCoverage(1, 0));
        assertThat(matcher.getCoverage(second, Metric.LINE)).contains(createCoverage(3, 1));
        assertThat(matcher.getCoverage(second, Metric.BRANCH)).isEmpty();
        assertThat(matcher.getCoverageMetrics(second)).containsExactly(Metric.LINE);
    }

    @ParameterizedTest(name = "{0} -> {2} in {1}")
    @CsvSource({
        "edu.hm.Parser, edu.hm.Parser, Parser, <init>",
        "edu.hm.Parser.Builder, edu.hm.Parser$Builder, Builder, <init>",
        "edu.hm.Parser.Builder, edu.hm.Parser$Builder, build, build",
        "edu.hm.Parser.Local, edu.hm.Parser$1Local, run, run",
        "edu.hm.Parser, edu.hm.Parser, parse, lambda$parse$0",
        "edu.hm.Parser, edu.hm.Parser, parse, lambda$0",
        "edu.hm.Parser, edu.hm.Parser, Parser, lambda$new$2",
        "edu.hm.Parser, edu.hm.Parser$1, parse, apply",
        "edu.hm.Parser.Builder, edu.hm.Parser$Builder$2$1, build, apply"
    })
    void shouldMatchNamesOfBytecode(
            final String className, final String bytecodeClass, final String methodName, final String bytecodeMethod) {
        var file = createFile();
        var method = addMethod(file, className, methodName, 10);

        var matcher = new MethodMatcher(
                List.of(method), List.of(addCoverage(file, bytecodeClass, bytecodeMethod, "()V", 12, 1, 1)));

        assertThat(matcher.getCoverage(method, Metric.LINE)).contains(createCoverage(1, 1));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"<clinit>", "<init>", "lambda$static$0", "lambda$new$0", "valueOf"})
    void shouldSkipMethodsThatAreNotPartOfTheSourceCode(final String generated) {
        var file = createFile();
        var method = addMethod(file, CLASS_NAME, "parse", 10);

        var matcher =
                new MethodMatcher(List.of(method), List.of(addCoverage(file, CLASS_NAME, generated, "()V", 30, 1, 1)));

        assertThat(matcher.getCoverageMetrics(method)).isEmpty();
        assertThat(matcher.getCoverage(method, Metric.LINE)).isEmpty();
    }

    @Test
    void shouldSkipMethodsOfOtherClassesAndPreviousLines() {
        var file = createFile();
        var method = addMethod(file, CLASS_NAME, "parse", 10);

        var matcher = new MethodMatcher(
                List.of(method),
                List.of(
                        addCoverage(file, "edu.hm.Other", "parse", "()V", 11, 1, 1),
                        addCoverage(file, CLASS_NAME, "parse", "()V", 9, 1, 1)));

        assertThat(matcher.getCoverage(method, Metric.LINE)).isEmpty();
    }

    @Test
    void shouldAddCoverageOfLambdas() {
        var file = createFile();
        var method = addMethod(file, CLASS_NAME, "parse", 10);

        var matcher = new MethodMatcher(
                List.of(method),
                List.of(
                        addCoverage(file, CLASS_NAME, "parse", "()V", 11, 4, 0),
                        addCoverage(file, CLASS_NAME, "lambda$parse$0", "()V", 13, 0, 2)));

        assertThat(matcher.getCoverage(method, Metric.LINE)).contains(createCoverage(4, 2));
    }

    @Test
    void shouldMatchConstructorsThatStartWithTheFields() {
        var file = createFile();
        var delegating = addMethod(file, CLASS_NAME, "Parser", 10);
        var initializing = addMethod(file, CLASS_NAME, "Parser", 20);

        var matcher = new MethodMatcher(
                List.of(delegating, initializing),
                List.of(
                        addCoverage(file, CLASS_NAME, "<init>", "(I)V", 5, 3, 1),
                        addCoverage(file, CLASS_NAME, "<init>", "()V", 11, 1, 0),
                        addCoverage(file, CLASS_NAME + "$1", "<init>", "()V", 6, 1, 1)));

        assertThat(matcher.getCoverage(delegating, Metric.LINE)).contains(createCoverage(1, 0));
        assertThat(matcher.getCoverage(initializing, Metric.LINE)).contains(createCoverage(3, 1));
    }

    @Test
    void shouldSkipAmbiguousConstructorsThatStartWithTheFields() {
        var file = createFile();
        var first = addMethod(file, CLASS_NAME, "Parser", 10);
        var second = addMethod(file, CLASS_NAME, "Parser", 20);
        var single = addMethod(file, "edu.hm.Single", "Single", 40);

        var matcher = new MethodMatcher(
                List.of(first, second, single),
                List.of(
                        addCoverage(file, CLASS_NAME, "<init>", "(I)V", 5, 3, 1),
                        addCoverage(file, "edu.hm.Single", "<init>", "()V", 35, 1, 0),
                        addCoverage(file, "edu.hm.Single", "<init>", "(I)V", 35, 1, 0)));

        assertThat(Stream.of(first, second, single).map(matcher::getCoverageMetrics))
                .allSatisfy(metrics -> assertThat(metrics).isEmpty());
    }

    @Test
    void shouldUseHighestCrapOfLambdas() {
        var file = createFile();
        var method = addMethod(file, CLASS_NAME, "parse", 10);
        var other = addMethod(file, CLASS_NAME, "read", 20);
        var coverage = addCoverage(file, CLASS_NAME, "parse", "()V", 11, 4, 0);
        coverage.addValue(new Value(Metric.CYCLOMATIC_COMPLEXITY, 2));
        var lambda = addCoverage(file, CLASS_NAME, "lambda$parse$0", "()V", 13, 0, 2);
        lambda.addValue(new Value(Metric.CYCLOMATIC_COMPLEXITY, 3));

        var matcher = new MethodMatcher(
                List.of(method, other),
                List.of(coverage, lambda, addCoverage(file, CLASS_NAME, "read", "()V", 21, 1, 0)));

        assertThat(matcher.getCrap(method)).contains(new Value(Metric.CRAP, 12));
        assertThat(matcher.getCrap(other))
                .as("No complexity in the coverage report")
                .isEmpty();
    }

    @Test
    void shouldMatchUniqueNamesWithoutLine() {
        var file = createFile();
        var unique = addMethod(file, CLASS_NAME, "parse", 10);
        var overloaded = addMethod(file, CLASS_NAME, "read", 20);
        var other = addMethod(file, CLASS_NAME, "read", 30);

        var matcher = new MethodMatcher(
                List.of(unique, overloaded, other),
                List.of(
                        addCoverage(file, CLASS_NAME, "parse", "()V", 0, 1, 0),
                        addCoverage(file, CLASS_NAME, "read", "()V", 0, 1, 0)));

        assertThat(matcher.getCoverage(unique, Metric.LINE)).contains(createCoverage(1, 0));
        assertThat(Stream.of(overloaded, other).map(matcher::getCoverageMetrics))
                .allSatisfy(metrics -> assertThat(metrics).isEmpty());
    }

    private FileNode createFile() {
        return new FileNode("Parser.java", "src/Parser.java");
    }

    private MethodNode addMethod(final FileNode file, final String className, final String name, final int line) {
        var method = new MethodNode(name, NO_SIGNATURE, line);
        method.addValue(new Value(Metric.CYCLOMATIC_COMPLEXITY, 1));
        file.findOrCreateClassNode(className).addChild(method);
        return method;
    }

    private MethodNode addCoverage(
            final FileNode file,
            final String className,
            final String name,
            final String signature,
            final int line,
            final int covered,
            final int missed) {
        var method = new MethodNode(name, signature, line);
        method.addValue(createCoverage(covered, missed));
        method.addValue(
                new CoverageBuilder(Metric.BRANCH).withCovered(0).withMissed(0).build());
        file.findOrCreateClassNode(className).addChild(method);
        return method;
    }

    private Coverage createCoverage(final int covered, final int missed) {
        return new CoverageBuilder(Metric.LINE)
                .withCovered(covered)
                .withMissed(missed)
                .build();
    }
}
