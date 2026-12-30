package io.jenkins.plugins.metrics.view;

import edu.hm.hafner.coverage.Coverage;
import edu.hm.hafner.coverage.MethodNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Value;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Assigns the methods of the coverage reports to the methods of the software metrics of the same file. The software
 * metrics are obtained from the source code, while the coverage is usually measured in the bytecode. So both sources use
 * different names, signatures, and lines for the same method: the software metrics report the line of the method head,
 * the coverage reports contain the line of the first statement.
 *
 * <p>
 * A method of a coverage report belongs to the last method of the same class that starts in or before its line. The name
 * must be the same, so methods that are not part of the source code (e.g., implicit constructors or static
 * initializers) are not assigned. Lambdas and methods of anonymous classes are part of the method that contains them.
 * If there is no line, then a method is assigned only if its name is unique in the class.
 * </p>
 *
 * <p>
 * The initializers of the fields are part of the constructors in the bytecode, so the line of a constructor might be the
 * line of a field. If there is exactly one such constructor in a class, then it belongs to the only constructor of the
 * software metrics that has no coverage yet.
 * </p>
 *
 * @author Ullrich Hafner
 */
class MethodMatcher {
    private static final String CONSTRUCTOR = "<init>";
    private static final Pattern LAMBDA = Pattern.compile("lambda\\$(?:(?<method>.+)\\$)?\\d+");
    private static final String LAMBDA_OF_CONSTRUCTOR = "new";
    private static final Pattern ANONYMOUS_CLASS = Pattern.compile("(?:\\$\\d+)+$");
    /** Separator of nested classes, the names of local classes start with a number. */
    private static final Pattern NESTED_CLASS = Pattern.compile("\\$\\d*");

    private final Map<MethodNode, List<MethodNode>> coverageOfMethods = new IdentityHashMap<>();

    /**
     * Creates a new {@link MethodMatcher}.
     *
     * @param methods the methods of the software metrics
     * @param coverageMethods the methods of the coverage reports
     */
    MethodMatcher(final Collection<MethodNode> methods, final Collection<MethodNode> coverageMethods) {
        var methodsOfClasses =
                methods.stream().collect(Collectors.groupingBy(method -> getClassName(method.getParentName())));
        List<MethodNode> remainingConstructors = new ArrayList<>();
        for (MethodNode coverageMethod : coverageMethods) {
            var candidates = methodsOfClasses.getOrDefault(getClassName(coverageMethod.getParentName()), List.of());
            var match = find(coverageMethod, candidates);
            if (match.isPresent()) {
                assign(coverageMethod, match.get());
            } else if (isConstructor(coverageMethod)) {
                remainingConstructors.add(coverageMethod);
            }
        }
        assignRemainingConstructors(remainingConstructors, methodsOfClasses);
    }

    private void assign(final MethodNode coverageMethod, final MethodNode method) {
        coverageOfMethods.computeIfAbsent(method, key -> new ArrayList<>()).add(coverageMethod);
    }

    private void assignRemainingConstructors(
            final List<MethodNode> constructors, final Map<String, List<MethodNode>> methodsOfClasses) {
        constructors.stream()
                .collect(Collectors.groupingBy(constructor -> getClassName(constructor.getParentName())))
                .forEach((className, constructorsOfClass) -> {
                    var constructor = constructorsOfClass.get(0);
                    var candidates = methodsOfClasses.getOrDefault(className, List.of()).stream()
                            .filter(method -> hasSameName(constructor, method))
                            .filter(method -> !coverageOfMethods.containsKey(method))
                            .toList();
                    if (constructorsOfClass.size() == 1 && candidates.size() == 1) {
                        assign(constructor, candidates.get(0));
                    }
                });
    }

    // The constructors of anonymous classes are not part of the source code
    private boolean isConstructor(final MethodNode coverageMethod) {
        return CONSTRUCTOR.equals(coverageMethod.getMethodName()) && !isInAnonymousClass(coverageMethod);
    }

    private boolean isInAnonymousClass(final MethodNode coverageMethod) {
        return ANONYMOUS_CLASS.matcher(coverageMethod.getParentName()).find();
    }

    private Optional<MethodNode> find(final MethodNode coverageMethod, final List<MethodNode> candidates) {
        if (coverageMethod.hasValidLineNumber()) {
            return candidates.stream()
                    .filter(method ->
                            method.hasValidLineNumber() && method.getLineNumber() <= coverageMethod.getLineNumber())
                    .max(Comparator.comparingInt(MethodNode::getLineNumber))
                    .filter(method -> isPartOf(coverageMethod, method));
        }
        var methodsWithSameName = candidates.stream()
                .filter(method -> hasSameName(coverageMethod, method))
                .toList();
        return methodsWithSameName.size() == 1 ? Optional.of(methodsWithSameName.get(0)) : Optional.empty();
    }

    private boolean isPartOf(final MethodNode coverageMethod, final MethodNode method) {
        return isInAnonymousClass(coverageMethod)
                || isLambdaWithoutMethod(coverageMethod)
                || hasSameName(coverageMethod, method);
    }

    // Some compilers do not add the name of the method to the name of the lambda
    private boolean isLambdaWithoutMethod(final MethodNode coverageMethod) {
        var lambda = LAMBDA.matcher(coverageMethod.getMethodName());
        return lambda.matches() && lambda.group("method") == null;
    }

    private boolean hasSameName(final MethodNode coverageMethod, final MethodNode method) {
        return getSourceName(coverageMethod).equals(method.getMethodName());
    }

    // The name of the method in the source code
    private String getSourceName(final MethodNode coverageMethod) {
        var name = coverageMethod.getMethodName();
        var lambda = LAMBDA.matcher(name);
        if (lambda.matches() && lambda.group("method") != null) {
            name = lambda.group("method");
            if (LAMBDA_OF_CONSTRUCTOR.equals(name)) {
                name = CONSTRUCTOR;
            }
        }
        if (CONSTRUCTOR.equals(name)) {
            var className = getClassName(coverageMethod.getParentName());
            return className.substring(className.lastIndexOf('.') + 1);
        }
        return name;
    }

    // The name of the class in the source code: nested classes are separated by a dot, anonymous classes are skipped
    private static String getClassName(final String name) {
        return NESTED_CLASS
                .matcher(ANONYMOUS_CLASS.matcher(name).replaceFirst(""))
                .replaceAll(".");
    }

    /**
     * Returns the coverage metrics that are available for the specified method. Metrics that count the covered elements
     * (e.g., the covered methods) are skipped, they have no meaning for a single method.
     *
     * @param method a method of the software metrics
     * @return the coverage metrics
     */
    NavigableSet<Metric> getCoverageMetrics(final MethodNode method) {
        return getCoverageMethods(method).stream()
                .flatMap(coverageMethod -> coverageMethod.getMetrics().stream())
                .filter(metric -> metric.isCoverage() && !metric.isContainer())
                .filter(metric -> getCoverage(method, metric).isPresent())
                .collect(Collectors.toCollection(TreeSet::new));
    }

    /**
     * Returns the coverage of the specified method. The coverage of the lambdas and anonymous classes is part of the
     * coverage of the method.
     *
     * @param method a method of the software metrics
     * @param metric the coverage metric
     * @return the coverage, or an empty result if there is no coverage for this method
     */
    Optional<Coverage> getCoverage(final MethodNode method, final Metric metric) {
        return getCoverageMethods(method).stream()
                .flatMap(coverageMethod -> coverageMethod.getValue(metric).stream())
                .filter(Coverage.class::isInstance)
                .map(Coverage.class::cast)
                .reduce(Coverage::add)
                .filter(Coverage::isSet);
    }

    /**
     * Returns the CRAP score of the specified method. The score is computed by the coverage model from the complexity and
     * the line coverage of the coverage report. If the method contains lambdas or anonymous classes, then the highest
     * score is used.
     *
     * @param method a method of the software metrics
     * @return the score, or an empty result if there is no score for this method
     */
    Optional<Value> getCrap(final MethodNode method) {
        return getCoverageMethods(method).stream()
                .flatMap(coverageMethod -> coverageMethod.getValue(Metric.CRAP).stream())
                .reduce(Value::max);
    }

    private List<MethodNode> getCoverageMethods(final MethodNode method) {
        return coverageOfMethods.getOrDefault(method, List.of());
    }
}
