package io.jenkins.plugins.metrics.model;

import java.util.Locale;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

/**
 * Normalizes the paths of the files that are reported by the different {@link MetricsProvider providers}, so that the
 * files of the providers can be matched. The normalization only uses the strings of the paths since the files
 * typically reside on an agent and are not available on the controller.
 *
 * @author Ullrich Hafner
 */
public class PathNormalizer {
    private static final String SLASH = "/";
    private static final String BACK_SLASH = "\\";
    private static final String DRIVE_LETTER_PREFIX = "^[a-zA-Z]:/.*";

    /**
     * Normalizes the specified path: backslashes are replaced with slashes, the segments {@code .} and {@code ..} are
     * resolved, and the drive letter of Windows paths is converted to upper case.
     *
     * @param path the path to normalize
     * @return the normalized path
     */
    public String normalize(final String path) {
        var unixPath = path.replace(BACK_SLASH, SLASH);
        var normalized = FilenameUtils.normalizeNoEndSeparator(unixPath, true);
        if (normalized == null) { // the path refers to a parent of the root
            return capitalizeDriveLetter(unixPath);
        }
        return capitalizeDriveLetter(normalized);
    }

    /**
     * Returns the path of the specified file relative to the given base directory (typically the workspace). If the
     * file is not located within the base directory, then the normalized path is returned.
     *
     * @param path the path of the file, either absolute or relative
     * @param base the base directory
     * @return the normalized path, relative to the base directory if possible
     */
    public String relativize(final String path, final String base) {
        var normalizedPath = normalize(path);
        var normalizedBase = Strings.CS.removeEnd(normalize(base), SLASH);
        if (normalizedBase.isEmpty()) {
            return normalizedPath;
        }

        var prefix = normalizedBase + SLASH;
        var ignoreCase = isWindowsPath(normalizedBase);
        if (normalizedPath.regionMatches(ignoreCase, 0, prefix, 0, prefix.length())) {
            return normalizedPath.substring(prefix.length());
        }
        return normalizedPath;
    }

    /**
     * Returns the file name of the specified path, i.e., the last segment of the normalized path.
     *
     * @param path the path of the file
     * @return the file name
     */
    public String getFileName(final String path) {
        var normalized = normalize(path);
        if (normalized.contains(SLASH)) {
            return StringUtils.substringAfterLast(normalized, SLASH);
        }
        return normalized;
    }

    private boolean isWindowsPath(final String path) {
        return path.matches(DRIVE_LETTER_PREFIX);
    }

    private String capitalizeDriveLetter(final String path) {
        if (isWindowsPath(path)) {
            return path.substring(0, 1).toUpperCase(Locale.ENGLISH) + path.substring(1);
        }
        return path;
    }
}
