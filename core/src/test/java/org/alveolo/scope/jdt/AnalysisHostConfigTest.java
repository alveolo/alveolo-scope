package org.alveolo.scope.jdt;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

final class AnalysisHostConfigTest {
  @Test
  void defaultsDoNotExcludeToolSpecificGeneratedSources() {
    var config = AnalysisHostConfig.defaults();

    assertFalse(config.isExcluded(Path.of(
        "target/generated-sources/annotations/example/Generated.java")));
    assertFalse(config.isExcluded(Path.of(
        "build/generated/sources/annotationProcessor/java/main/Generated.java")));
    assertFalse(config.isExcluded(Path.of("bin/example/Generated.class")));
    assertFalse(config.isExcluded(Path.of(
        "target/generated-test-sources/test-annotations/example/Generated.java")));
  }

  @Test
  void customExclusionsAreApplied() {
    var config = AnalysisHostConfig.builder()
        .excludedPaths(List.of(".*/build/generated(/.*)?"))
        .build();

    assertTrue(config.isExcluded(Path.of("build/generated/example/Generated.java")));
    assertFalse(config.isExcluded(Path.of(
        "target/generated-sources/annotations/example/Generated.java")));
  }

  @Test
  void explicitEmptyExclusionsDoNotExclude() {
    var config = AnalysisHostConfig.builder()
        .excludedPaths(List.of())
        .build();

    assertFalse(config.isExcluded(Path.of(
        "target/generated-test-sources/test-annotations/example/Generated.java")));
  }
}
