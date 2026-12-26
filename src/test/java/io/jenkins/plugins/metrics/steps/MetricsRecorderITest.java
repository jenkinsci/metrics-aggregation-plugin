package io.jenkins.plugins.metrics.steps;

import static org.assertj.core.api.Assertions.*;

import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.echarts.ChartModelConfiguration;
import edu.hm.hafner.util.FilteredLog;
import hudson.model.Node.Mode;
import hudson.model.Result;
import hudson.model.Run;
import hudson.model.TopLevelItem;
import io.jenkins.plugins.metrics.model.TrendChartDefinition;
import io.jenkins.plugins.prism.SourceStore;
import io.jenkins.plugins.util.IntegrationTestWithJenkinsPerSuite;
import java.io.IOException;
import java.io.UncheckedIOException;
import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.Test;

/**
 * Tests the step {@code recordMetrics} in pipelines and freestyle jobs.
 *
 * @author Ullrich Hafner
 */
class MetricsRecorderITest extends IntegrationTestWithJenkinsPerSuite {
    private static final String METRICS_FILE = "metrics.xml";
    private static final String ORIGINAL_FOLDER = "/home/jenkins/test";
    private static final String ENSURE = "src/main/java/edu/hm/hafner/util/Ensure.java";
    private static final String FILTERED_LOG = "src/main/java/edu/hm/hafner/util/FilteredLog.java";
    private static final String ENSURE_CONTENT = "public class Ensure {}";
    private static final String FILTERED_LOG_CONTENT = "public class FilteredLog {}";

    @Test
    void shouldRecordMetricsInPipeline() {
        var job = createPipeline();
        createMetricsInWorkspace(job);
        job.setDefinition(createPipelineScript("""
                node {
                    recordMetrics()
                }
                """));

        var build = buildSuccessfully(job);

        assertThat(getConsoleLog(build))
                .contains("[Metrics] Recorded software metrics of 2 files")
                .contains("[Metrics] Made the paths of 2 files relative to the workspace");
        assertThat(getPaths(getResult(build))).containsExactlyInAnyOrder(ENSURE, FILTERED_LOG);
    }

    @Test
    void shouldRecordMetricsOnAgent() {
        var agent = createAgent("metrics-agent");
        agent.setMode(Mode.EXCLUSIVE); // the other tests run on the controller
        var job = createPipeline();
        var workspace = getAgentWorkspace(agent, job).getRemote();
        createFileInAgentWorkspace(
                agent, job, "target/" + METRICS_FILE, toString(METRICS_FILE).replace(ORIGINAL_FOLDER, workspace));
        job.setDefinition(createPipelineScript("""
                node('metrics-agent') {
                    recordMetrics()
                }
                """));

        var build = buildSuccessfully(job);

        assertThat(getPaths(getResult(build))).containsExactlyInAnyOrder(ENSURE, FILTERED_LOG);
    }

    @Test
    void shouldStoreSourceFilesInPipeline() {
        var job = createPipeline();
        createMetricsInWorkspace(job);
        createSourceFilesInWorkspace(job);
        job.setDefinition(createPipelineScript("""
                node {
                    recordMetrics()
                }
                """));

        var build = buildSuccessfully(job);

        assertThat(getConsoleLog(build)).contains("Storing 2 source code files for 'metrics'");
        assertThat(getPaths(getResult(build))).containsExactlyInAnyOrder(ENSURE, FILTERED_LOG);
        assertThatFilesAreStored(build);
    }

    @Test
    void shouldStoreSourceFilesOnAgent() {
        var agent = createAgent("metrics-store-agent");
        agent.setMode(Mode.EXCLUSIVE); // the other tests run on the controller
        var job = createPipeline();
        var workspace = getAgentWorkspace(agent, job).getRemote();
        createFileInAgentWorkspace(
                agent, job, "target/" + METRICS_FILE, toString(METRICS_FILE).replace(ORIGINAL_FOLDER, workspace));
        createFileInAgentWorkspace(agent, job, ENSURE, ENSURE_CONTENT);
        createFileInAgentWorkspace(agent, job, FILTERED_LOG, FILTERED_LOG_CONTENT);
        job.setDefinition(createPipelineScript("""
                node('metrics-store-agent') {
                    recordMetrics()
                }
                """));

        var build = buildSuccessfully(job);

        assertThat(getPaths(getResult(build))).containsExactlyInAnyOrder(ENSURE, FILTERED_LOG);
        assertThatFilesAreStored(build);
    }

    @Test
    void shouldResolveRelativePathsWithSourceDirectories() {
        var job = createPipeline();
        createFileInWorkspace(
                job, "target/" + METRICS_FILE, toString(METRICS_FILE).replace(ORIGINAL_FOLDER + "/src/main/java/", ""));
        createSourceFilesInWorkspace(job);
        job.setDefinition(createPipelineScript("""
                node {
                    recordMetrics sourceDirectories: [[path: 'src/main/java']]
                }
                """));

        var build = buildSuccessfully(job);

        assertThat(getPaths(getResult(build))).containsExactlyInAnyOrder(ENSURE, FILTERED_LOG);
        assertThatFilesAreStored(build);
    }

    @Test
    void shouldNotStoreSourceFilesIfRetentionIsNever() {
        var job = createPipeline();
        createMetricsInWorkspace(job);
        createSourceFilesInWorkspace(job);
        job.setDefinition(createPipelineScript("""
                node {
                    recordMetrics sourceCodeRetention: 'NEVER'
                }
                """));

        var build = buildSuccessfully(job);

        assertThat(getConsoleLog(build)).contains("Skipping the storage of source code files (retention is NEVER)");
        assertThat(getPaths(getResult(build))).containsExactlyInAnyOrder(ENSURE, FILTERED_LOG);
        assertThat(SourceStore.of(build).find(ENSURE)).isEmpty();
    }

    @Test
    void shouldRecordMetricsInFreestyleJob() {
        var job = createFreeStyleProject();
        createMetricsInWorkspace(job);
        job.getPublishersList().add(new MetricsRecorder());

        var build = buildSuccessfully(job);

        assertThat(getPaths(getResult(build))).containsExactlyInAnyOrder(ENSURE, FILTERED_LOG);
    }

    @Test
    void shouldKeepPathsOutsideOfWorkspace() {
        var job = createPipeline();
        createFileInWorkspace(job, "target/" + METRICS_FILE, toString(METRICS_FILE));
        job.setDefinition(createPipelineScript("""
                node {
                    recordMetrics pattern: '**/target/metrics.xml'
                }
                """));

        var build = buildSuccessfully(job);

        assertThat(getConsoleLog(build)).doesNotContain("relative to the workspace");
        assertThat(getPaths(getResult(build)))
                .containsExactlyInAnyOrder(ORIGINAL_FOLDER + "/" + ENSURE, ORIGINAL_FOLDER + "/" + FILTERED_LOG);
    }

    @Test
    void shouldProvideMetricsForAggregation() {
        var job = createPipeline();
        createMetricsInWorkspace(job);
        job.setDefinition(createPipelineScript("""
                node {
                    recordMetrics()
                }
                """));

        var build = buildSuccessfully(job);

        var provider = new SoftwareMetricsProvider();
        assertThat(provider.reportsMetric(build, Metric.NCSS)).isTrue();
        assertThat(provider.reportsMetric(build, Metric.TESTS)).isFalse();

        var tree = provider.createTree(build, new FilteredLog("Errors"));
        assertThat(getPaths(tree)).containsExactlyInAnyOrder(ENSURE, FILTERED_LOG);
        assertThat(tree.getAllFileNodes())
                .allSatisfy(file -> assertThat(file.getParentName()).isEqualTo("edu.hm.hafner.util"));
        assertThat(tree.getValue(Metric.NCSS)).isPresent();
    }

    @Test
    void shouldStoreProjectValuesAndCreateTrendCharts() {
        var job = createPipeline();
        createMetricsInWorkspace(job);
        job.setDefinition(createPipelineScript("""
                node {
                    recordMetrics()
                }
                """));

        var first = buildSuccessfully(job);
        assertThat(first.getAction(MetricsBuildAction.class)).isNotNull();
        assertThat(new SoftwareMetricsTrendChartProvider().createCharts(first)).isEmpty();

        var build = buildSuccessfully(job);

        var action = build.getAction(MetricsBuildAction.class);
        assertThat(action).isNotNull();
        assertThat(action.getProjectValue(Metric.NCSS))
                .isEqualTo(action.getResult().getValue(Metric.NCSS));
        assertThat(action.getProjectValue(Metric.TESTS)).isEmpty();

        var charts = new SoftwareMetricsTrendChartProvider().createCharts(build);
        assertThat(charts)
                .extracting(TrendChartDefinition::getId)
                .contains(Metric.NCSS.name(), Metric.CYCLOMATIC_COMPLEXITY.name())
                .doesNotContain(Metric.TESTS.name());
        assertThat(charts)
                .filteredOn(TrendChartDefinition::isVisibleByDefault)
                .extracting(TrendChartDefinition::getId)
                .containsExactly(Metric.CYCLOMATIC_COMPLEXITY.name());
        assertThat(charts).allSatisfy(chart -> assertThat(chart.getUrl()).contains("insights"));

        var ncss = charts.stream()
                .filter(chart -> Metric.NCSS.name().equals(chart.getId()))
                .findFirst()
                .orElseThrow();
        var value = action.getProjectValue(Metric.NCSS).orElseThrow().asDouble();
        assertThat(ncss.createModel(new ChartModelConfiguration()))
                .contains("\"buildNumbers\":[1,2]")
                .contains("\"data\":[%s,%s]".formatted(value, value));
    }

    @Test
    void shouldReportMissingFiles() {
        var job = createPipeline();
        job.setDefinition(createPipelineScript("""
                node {
                    recordMetrics()
                }
                """));

        var success = buildSuccessfully(job);

        assertThat(getConsoleLog(success)).contains("No software metrics found for pattern '**/metrics.xml'");
        assertThat(success.getAction(MetricsBuildAction.class)).isNull();

        job.setDefinition(createPipelineScript("""
                node {
                    recordMetrics failOnError: true
                }
                """));

        var failure = buildWithResult(job, Result.FAILURE);

        assertThat(getConsoleLog(failure)).contains("Failing build because errors have been reported");
    }

    private void createMetricsInWorkspace(final TopLevelItem job) {
        var workspace = getWorkspace(job).getRemote();
        createFileInWorkspace(
                job, "target/" + METRICS_FILE, toString(METRICS_FILE).replace(ORIGINAL_FOLDER, workspace));
    }

    private void createSourceFilesInWorkspace(final TopLevelItem job) {
        createFileInWorkspace(job, ENSURE, ENSURE_CONTENT);
        createFileInWorkspace(job, FILTERED_LOG, FILTERED_LOG_CONTENT);
    }

    private void assertThatFilesAreStored(final Run<?, ?> build) {
        var store = SourceStore.of(build);
        assertThat(readStoredFile(store, ENSURE)).isEqualTo(ENSURE_CONTENT);
        assertThat(readStoredFile(store, FILTERED_LOG)).isEqualTo(FILTERED_LOG_CONTENT);
        assertThat(store.find(ENSURE))
                .hasValueSatisfying(
                        file -> assertThat(file.getConsumers()).containsExactly(MetricsRecorder.SOURCE_STORE_CONSUMER));
    }

    private String readStoredFile(final SourceStore store, final String path) {
        var file = store.find(path).orElseThrow();
        try (var reader = store.openReader(file)) {
            return IOUtils.toString(reader);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private Node getResult(final Run<?, ?> build) {
        var action = build.getAction(MetricsBuildAction.class);
        assertThat(action).isNotNull();

        return action.getResult();
    }

    private String[] getPaths(final Node tree) {
        return tree.getAllFileNodes().stream().map(FileNode::getRelativePath).toArray(String[]::new);
    }
}
