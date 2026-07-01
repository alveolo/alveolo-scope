package org.alveolo.scope.jdt;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Host-side analysis settings shared by build tools and IDE integrations.
 */
public record AnalysisHostConfig(
    boolean includeTests,
    String sourceLevel,
    List<Path> modelFiles,
    List<String> excludedPaths) {
  public AnalysisHostConfig {
    sourceLevel = blankToNull(sourceLevel);
    modelFiles = copyPaths(modelFiles);
    excludedPaths = copyStrings(excludedPaths);
  }

  public static AnalysisHostConfig defaults() {
    return builder().build();
  }

  public static Builder builder() {
    return new Builder();
  }

  public boolean hasSourceLevel() {
    return sourceLevel != null && !sourceLevel.isBlank();
  }

  public boolean isExcluded(Path path) {
    return isExcluded(path, excludedPaths);
  }

  public static boolean isExcluded(Path path, List<String> excludedPaths) {
    if (path == null || excludedPaths == null || excludedPaths.isEmpty())
      return false;

    String normalized = path.toAbsolutePath().normalize().toString()
        .replace(File.separatorChar, '/');
    for (String excludedPath : excludedPaths) {
      if (excludedPath != null
          && !excludedPath.isBlank()
          && normalized.matches(excludedPath))
        return true;
    }
    return false;
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value;
  }

  private static List<Path> copyPaths(List<Path> values) {
    if (values == null) return List.of();

    return values.stream()
        .filter(Objects::nonNull)
        .toList();
  }

  private static List<String> copyStrings(List<String> values) {
    if (values == null) return List.of();

    return values.stream()
        .filter(Objects::nonNull)
        .toList();
  }

  public static final class Builder {
    private boolean includeTests = true;
    private String sourceLevel;
    private List<Path> modelFiles = List.of();
    private List<String> excludedPaths = List.of();

    public Builder includeTests(boolean includeTests) {
      this.includeTests = includeTests;
      return this;
    }

    public Builder sourceLevel(String sourceLevel) {
      this.sourceLevel = sourceLevel;
      return this;
    }

    public Builder modelFiles(List<Path> modelFiles) {
      this.modelFiles = modelFiles;
      return this;
    }

    public Builder excludedPaths(List<String> excludedPaths) {
      this.excludedPaths = excludedPaths;
      return this;
    }

    public AnalysisHostConfig build() {
      return new AnalysisHostConfig(
          includeTests, sourceLevel, modelFiles, excludedPaths);
    }
  }
}
