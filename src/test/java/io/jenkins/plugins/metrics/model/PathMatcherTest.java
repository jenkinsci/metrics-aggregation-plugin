package io.jenkins.plugins.metrics.model;

import static org.assertj.core.api.Assertions.*;

import edu.hm.hafner.util.FilteredLog;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Tests the class {@link PathMatcher}.
 *
 * @author Ullrich Hafner
 */
class PathMatcherTest {
    private static final String SOURCE_ROOT_PATH = "edu/hm/Foo.java";
    private static final String WORKSPACE_PATH = "src/main/java/edu/hm/Foo.java";
    private static final String ERRORS_TITLE = "Errors";

    @Test
    void shouldMapPathRelativeToSourceRootToWorkspacePath() {
        var log = new FilteredLog(ERRORS_TITLE);
        var matcher = new PathMatcher(List.of(Set.of(SOURCE_ROOT_PATH), Set.of(WORKSPACE_PATH)));

        assertThat(matcher.match(0, SOURCE_ROOT_PATH, log)).isEqualTo(WORKSPACE_PATH);
        assertThat(matcher.match(1, WORKSPACE_PATH, log)).isEqualTo(WORKSPACE_PATH);
        assertThat(log.getErrorMessages()).isEmpty();
    }

    @Test
    void shouldNotMatchPartsOfFolderOrFileNames() {
        var log = new FilteredLog(ERRORS_TITLE);
        var matcher = new PathMatcher(List.of(Set.of(SOURCE_ROOT_PATH), Set.of("src/main/java/xedu/hm/Foo.java")));

        assertThat(matcher.match(0, SOURCE_ROOT_PATH, log)).isEqualTo(SOURCE_ROOT_PATH);
    }

    @Test
    void shouldNotMapFilesWithoutFolder() {
        var log = new FilteredLog(ERRORS_TITLE);
        var matcher = new PathMatcher(List.of(Set.of("pom.xml"), Set.of("module/pom.xml")));

        assertThat(matcher.match(0, "pom.xml", log)).isEqualTo("pom.xml");
    }

    @Test
    void shouldMapSamePathOfSeveralProviders() {
        var log = new FilteredLog(ERRORS_TITLE);
        var matcher =
                new PathMatcher(List.of(Set.of(SOURCE_ROOT_PATH), Set.of(SOURCE_ROOT_PATH), Set.of(WORKSPACE_PATH)));

        assertThat(matcher.match(0, SOURCE_ROOT_PATH, log)).isEqualTo(WORKSPACE_PATH);
        assertThat(matcher.match(1, SOURCE_ROOT_PATH, log)).isEqualTo(WORKSPACE_PATH);
        assertThat(log.getErrorMessages()).isEmpty();
    }

    @Test
    void shouldFollowMatchesTransitively() {
        var log = new FilteredLog(ERRORS_TITLE);
        var workspacePath = "repository/" + WORKSPACE_PATH;
        // coverage: JaCoCo did not find the source file, the metrics parser did
        // forensics: the repository is in a subfolder of the workspace
        var matcher = new PathMatcher(List.of(Set.of(SOURCE_ROOT_PATH, workspacePath), Set.of(WORKSPACE_PATH)));

        assertThat(matcher.match(0, SOURCE_ROOT_PATH, log))
                .as("the path of the same provider is found via the path of the other provider")
                .isEqualTo(workspacePath);
        assertThat(matcher.match(1, WORKSPACE_PATH, log)).isEqualTo(workspacePath);
        assertThat(matcher.match(0, workspacePath, log)).isEqualTo(workspacePath);
        assertThat(log.getErrorMessages()).isEmpty();
    }

    @Test
    void shouldNotUsePathsOfSameProvider() {
        var log = new FilteredLog(ERRORS_TITLE);
        var matcher = new PathMatcher(List.of(Set.of("src/pom.xml", "module/src/pom.xml")));

        assertThat(matcher.match(0, "src/pom.xml", log)).isEqualTo("src/pom.xml");
    }

    @Test
    void shouldUseLongestPathOfSameFile() {
        var log = new FilteredLog(ERRORS_TITLE);
        var repositoryPath = "repository/" + WORKSPACE_PATH;
        var matcher =
                new PathMatcher(List.of(Set.of(SOURCE_ROOT_PATH), Set.of(WORKSPACE_PATH), Set.of(repositoryPath)));

        assertThat(matcher.match(0, SOURCE_ROOT_PATH, log)).isEqualTo(repositoryPath);
        assertThat(matcher.match(1, WORKSPACE_PATH, log)).isEqualTo(repositoryPath);
        assertThat(log.getErrorMessages()).isEmpty();
    }

    @Test
    void shouldKeepPathIfSeveralFilesMatch() {
        var log = new FilteredLog(ERRORS_TITLE);
        var first = "module-a/" + WORKSPACE_PATH;
        var second = "module-b/" + WORKSPACE_PATH;
        var matcher = new PathMatcher(List.of(Set.of(SOURCE_ROOT_PATH), Set.of(first, second)));

        assertThat(matcher.match(0, SOURCE_ROOT_PATH, log)).isEqualTo(SOURCE_ROOT_PATH);
        assertThat(log.getErrorMessages())
                .containsExactly(
                        ERRORS_TITLE,
                        "Path '" + SOURCE_ROOT_PATH + "' matches several files, keeping the path: [" + first + ", "
                                + second + "]");
    }
}
