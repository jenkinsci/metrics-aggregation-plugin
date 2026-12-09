package io.jenkins.plugins.metrics.model;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Tests the class {@link PathNormalizer}.
 *
 * @author Ullrich Hafner
 */
class PathNormalizerTest {
    /**
     * Verifies the normalization of paths.
     *
     * @param path the path to normalize
     * @param expected the expected normalized path
     */
    @ParameterizedTest(name = "[{index}] ''{0}'' -> ''{1}''")
    @CsvSource({
        "src/main/java/A.java, src/main/java/A.java",
        "src\\main\\java\\A.java, src/main/java/A.java",
        "./src/A.java, src/A.java",
        "src/main/../test/A.java, src/test/A.java",
        "src/./A.java, src/A.java",
        "/workspace/src/A.java, /workspace/src/A.java",
        "c:\\workspace\\A.java, C:/workspace/A.java",
        "C:/workspace/A.java, C:/workspace/A.java",
        "../A.java, ../A.java",
        "A.java, A.java",
        "src/, src"
    })
    void shouldNormalizePath(final String path, final String expected) {
        assertThat(new PathNormalizer().normalize(path)).isEqualTo(expected);
    }

    /**
     * Verifies that paths are made relative to the base directory.
     *
     * @param path the path to make relative
     * @param base the base directory
     * @param expected the expected relative path
     */
    @ParameterizedTest(name = "[{index}] ''{0}'' in ''{1}'' -> ''{2}''")
    @CsvSource({
        "/workspace/job/src/A.java, /workspace/job, src/A.java",
        "/workspace/job/src/A.java, /workspace/job/, src/A.java",
        "/workspace/job/src/../src/A.java, /workspace/./job, src/A.java",
        "C:\\workspace\\job\\src\\A.java, c:/workspace/job, src/A.java",
        "c:/Workspace/Job/src/A.java, C:\\workspace\\job\\, src/A.java",
        "src/A.java, /workspace/job, src/A.java",
        "/other/src/A.java, /workspace/job, /other/src/A.java",
        "/workspace/job2/src/A.java, /workspace/job, /workspace/job2/src/A.java",
        "/Workspace/job/src/A.java, /workspace/job, /Workspace/job/src/A.java"
    })
    void shouldMakePathRelativeToBase(final String path, final String base, final String expected) {
        assertThat(new PathNormalizer().relativize(path, base)).isEqualTo(expected);
    }

    /**
     * Verifies that the normalized path is returned if the base directory is empty.
     *
     * @param base the empty base directory
     */
    @ParameterizedTest(name = "[{index}] base ''{0}''")
    @CsvSource(
            value = {"''", "/"},
            quoteCharacter = '\'')
    void shouldReturnNormalizedPathForEmptyBase(final String base) {
        assertThat(new PathNormalizer().relativize("./src/A.java", base)).isEqualTo("src/A.java");
    }

    /**
     * Verifies that the file name is the last segment of the path.
     *
     * @param path the path of the file
     * @param expected the expected file name
     */
    @ParameterizedTest(name = "[{index}] ''{0}'' -> ''{1}''")
    @CsvSource({
        "src/main/java/A.java, A.java",
        "src\\main\\java\\A.java, A.java",
        "/workspace/A.java, A.java",
        "C:\\workspace\\A.java, A.java",
        "A.java, A.java"
    })
    void shouldExtractFileName(final String path, final String expected) {
        assertThat(new PathNormalizer().getFileName(path)).isEqualTo(expected);
    }
}
