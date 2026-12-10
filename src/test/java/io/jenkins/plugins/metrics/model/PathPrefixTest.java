package io.jenkins.plugins.metrics.model;

import static org.assertj.core.api.Assertions.*;

import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Tests the class {@link PathPrefix}.
 *
 * @author Ullrich Hafner
 */
class PathPrefixTest {
    private static final String PREFIX = "module/";

    @Test
    void shouldFindCommonPrefix() {
        assertThat(PathPrefix.find(Map.of(
                        "src/A.java", PREFIX + "src/A.java",
                        "src/B.java", PREFIX + "src/B.java",
                        "test/C.java", PREFIX + "test/C.java")))
                .contains(PREFIX);
    }

    @Test
    void shouldRequireMinimumNumberOfMappings() {
        assertThat(PathPrefix.find(Map.of(
                        "src/A.java", PREFIX + "src/A.java",
                        "src/B.java", PREFIX + "src/B.java")))
                .isEmpty();
    }

    @Test
    void shouldIgnoreDifferentPrefixes() {
        assertThat(PathPrefix.find(Map.of(
                        "src/A.java", PREFIX + "src/A.java",
                        "src/B.java", PREFIX + "src/B.java",
                        "src/C.java", "other/src/C.java")))
                .isEmpty();
    }
}
