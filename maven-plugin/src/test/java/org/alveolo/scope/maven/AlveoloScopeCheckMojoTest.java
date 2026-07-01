package org.alveolo.scope.maven;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import org.apache.maven.project.MavenProject;
import org.junit.jupiter.api.Test;

final class AlveoloScopeCheckMojoTest {
  @Test
  void analysisConfigUsesMavenDefaultExclusions() throws Exception {
    var config = mojo().analysisConfig();

    assertTrue(config.isExcluded(Path.of(
        "target/generated-sources/annotations/example/Generated.java")));
    assertTrue(config.isExcluded(Path.of(
        "target/generated-test-sources/test-annotations/example/Generated.java")));
    assertFalse(config.isExcluded(Path.of("src/main/java/example/Source.java")));
  }

  @Test
  void analysisConfigHonorsOverriddenExclusions() throws Exception {
    var mojo = mojo();
    setField(mojo, "excludedPaths", List.of(".*/custom-generated(/.*)?"));

    var config = mojo.analysisConfig();

    assertTrue(config.isExcluded(Path.of("custom-generated/example/Source.java")));
    assertFalse(config.isExcluded(Path.of(
        "target/generated-sources/annotations/example/Generated.java")));
  }

  @Test
  void analysisConfigHonorsEmptyExclusions() throws Exception {
    var mojo = mojo();
    setField(mojo, "excludedPaths", List.of());

    var config = mojo.analysisConfig();

    assertFalse(config.isExcluded(Path.of(
        "target/generated-test-sources/test-annotations/example/Generated.java")));
  }

  private static AlveoloScopeCheckMojo mojo() throws Exception {
    var mojo = new AlveoloScopeCheckMojo();
    var project = new MavenProject();
    project.getProperties().setProperty("maven.compiler.source", "25");

    setField(mojo, "project", project);
    setBooleanField(mojo, "includeTests", true);
    return mojo;
  }

  private static void setField(Object target, String name, Object value)
      throws Exception {
    Field field = target.getClass().getDeclaredField(name);
    field.setAccessible(true);
    field.set(target, value);
  }

  private static void setBooleanField(Object target, String name, boolean value)
      throws Exception {
    Field field = target.getClass().getDeclaredField(name);
    field.setAccessible(true);
    field.setBoolean(target, value);
  }
}
