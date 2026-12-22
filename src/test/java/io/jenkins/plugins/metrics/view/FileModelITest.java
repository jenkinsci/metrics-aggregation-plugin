package io.jenkins.plugins.metrics.view;

import static org.assertj.core.api.Assertions.*;

import hudson.model.Run;
import hudson.model.TopLevelItem;
import io.jenkins.plugins.util.IntegrationTestWithJenkinsPerSuite;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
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
    void shouldExplainMissingSourceCode() throws IOException, SAXException {
        var build = recordMetrics(createPipeline());

        assertThat(getPage(build, ENSURE).asXml())
                .contains(ENSURE, "The source code of this file is not available")
                .doesNotContain("prism-source");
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
}
