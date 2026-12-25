package io.jenkins.plugins.metrics.view;

import static org.assertj.core.api.Assertions.*;

import edu.hm.hafner.coverage.FileNode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.ModuleNode;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.coverage.Value;
import edu.hm.hafner.util.FilteredLog;
import hudson.ExtensionList;
import hudson.model.Run;
import hudson.model.TopLevelItem;
import io.jenkins.plugins.metrics.model.MetricsProvider;
import io.jenkins.plugins.prism.Marker.MarkerBuilder;
import io.jenkins.plugins.prism.SourceFile;
import io.jenkins.plugins.prism.SourceMarkerProvider;
import io.jenkins.plugins.prism.SourceMarkers;
import io.jenkins.plugins.util.IntegrationTestWithJenkinsPerSuite;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import org.htmlunit.html.HtmlPage;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.junit.jupiter.api.Test;
import org.xml.sax.SAXException;

/**
 * Tests the page with the details of a file, see {@link FileModel}.
 *
 * @author Ullrich Hafner
 */
class FileModelITest extends IntegrationTestWithJenkinsPerSuite {
    private static final String ENSURE = "src/main/java/edu/hm/hafner/util/Ensure.java";
    private static final String ORIGINAL_FOLDER = "/home/jenkins/test";

    @Test
    void shouldShowMetricsMethodsAndSourceCode() throws IOException, SAXException {
        var job = createPipeline();
        createFileInWorkspace(job, ENSURE, "public class Ensure { /* <b>source</b> */ }");
        var build = recordMetrics(job);

        var page = getPage(build, ENSURE);

        assertThat(page.asXml())
                .contains(ENSURE, "insights-methods", "prism-source")
                .contains("public class Ensure { /* &lt;b&gt;source&lt;/b&gt; */ }")
                .contains("insights/files");
    }

    @Test
    void shouldShowMarkersOfOtherPlugins() throws IOException, SAXException {
        var job = createPipeline();
        createFileInWorkspace(job, ENSURE, "public class Ensure { }");
        var build = recordMetrics(job);
        assertThat(getPage(build, ENSURE).asXml()).doesNotContain("insights-file__layers");

        var providers = ExtensionList.lookup(SourceMarkerProvider.class);
        var provider = new TestMarkerProvider();
        providers.add(0, provider);
        try {
            assertThat(getPage(build, ENSURE).asXml())
                    .contains("insights-file__layers", "data-layer=\"test\"", TestMarkerProvider.NAME)
                    .contains("test-marker-of-" + ENSURE, "data-marker-provider=\"test\"");
        } finally {
            providers.remove(provider);
        }
    }

    @Test
    void shouldExplainMissingSourceCode() throws IOException, SAXException {
        var build = recordMetrics(createPipeline());

        assertThat(getPage(build, ENSURE).asXml())
                .contains(ENSURE, "The source code of this file is not available")
                .doesNotContain("prism-source");
    }

    @Test
    void shouldLinkWorstFileOfOverview() throws IOException, SAXException {
        var build = recordMetrics(createPipeline());

        var providers = ExtensionList.lookup(MetricsProvider.class);
        var provider = new WarningsProvider();
        providers.add(0, provider);
        try (var client = getJenkins().createWebClient()) {
            client.getOptions().setJavaScriptEnabled(false);
            var overview = client.getPage(build, "insights");
            HtmlPage details = overview.getAnchorByText(ENSURE).click();

            assertThat(details.getUrl().getPath()).endsWith("/insights/file/" + FileModel.createId(ENSURE) + "/");
            assertThat(details.asXml()).contains(WarningsProvider.NAME);
        } finally {
            providers.remove(provider);
        }
    }

    @Test
    void shouldProvideDetailsLinkInTreeMap() throws IOException, SAXException {
        var build = recordMetrics(createPipeline());

        try (var client = getJenkins().createWebClient()) {
            client.getOptions().setJavaScriptEnabled(false);
            var treeMap = client.getPage(build, "insights/treemap");

            assertThat(treeMap.getElementById("treemap-details-hint").getTextContent())
                    .contains("Click a file");
            var link = treeMap.getElementById("treemap-details-link");
            assertThat(link.hasAttribute("hidden")).isTrue();
            assertThat(link.getTextContent()).contains("Details of");
        }
    }

    @Test
    void shouldReportUnknownFile() throws Exception {
        var build = recordMetrics(createPipeline());

        try (var client = getJenkins().createWebClient()) {
            client.assertFails(build.getUrl() + "insights/file/unknown/", HttpServletResponse.SC_NOT_FOUND);
        }
    }

    private Run<?, ?> recordMetrics(final WorkflowJob job) {
        createMetricsInWorkspace(job);
        job.setDefinition(createPipelineScript("""
                node {
                    recordMetrics()
                }
                """));
        return buildSuccessfully(job);
    }

    private void createMetricsInWorkspace(final TopLevelItem job) {
        var workspace = getWorkspace(job).getRemote();
        createFileInWorkspace(
                job,
                "target/metrics.xml",
                toString("/io/jenkins/plugins/metrics/steps/metrics.xml").replace(ORIGINAL_FOLDER, workspace));
    }

    private HtmlPage getPage(final Run<?, ?> build, final String path) throws IOException, SAXException {
        try (var client = getJenkins().createWebClient()) {
            client.getOptions().setJavaScriptEnabled(false);
            return client.getPage(build, "insights/file/" + FileModel.createId(path) + "/");
        }
    }

    /**
     * Provides the warnings of a file, since the overview shows the worst file for the metrics of files only.
     */
    private static class WarningsProvider extends MetricsProvider {
        private static final String NAME = "Warnings of test";

        @Override
        public String getId() {
            return "test";
        }

        @Override
        public String getDisplayName() {
            return NAME;
        }

        @Override
        public Set<Metric> getProvidedMetrics() {
            return Set.of(Metric.WARNINGS);
        }

        @Override
        public Node createTree(final Run<?, ?> run, final FilteredLog log) {
            var root = new ModuleNode(NAME);
            var file = new FileNode("Ensure.java", ENSURE);
            file.addValue(new Value(Metric.WARNINGS, 1));
            root.addChild(file);
            return root;
        }
    }

    /**
     * Provides a single marker for each file.
     */
    private static class TestMarkerProvider extends SourceMarkerProvider {
        private static final String NAME = "Markers of test";

        @Override
        public String getId() {
            return "test";
        }

        @Override
        public String getDisplayName() {
            return NAME;
        }

        @Override
        public SourceMarkers createMarkers(final Run<?, ?> run, final SourceFile file) {
            return new SourceMarkers(List.of(new MarkerBuilder()
                    .withId("marker-of-" + file.getPath())
                    .withLineStart(1)
                    .build()));
        }
    }
}
