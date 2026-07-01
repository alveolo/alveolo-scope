package org.alveolo.scope.eclipse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Path;
import java.util.List;

import org.apache.maven.model.Build;
import org.apache.maven.model.Plugin;
import org.apache.maven.plugin.MojoExecution;
import org.apache.maven.project.MavenProject;
import org.junit.jupiter.api.Test;
import org.codehaus.plexus.util.xml.Xpp3Dom;

final class AlveoloScopeMavenConfigurationTest {
  @Test
  void pluginConfigurationUsesMavenDefaultsWhenParametersAreAbsent() {
    var project = project(plugin(config()));
    project.getProperties().setProperty("maven.compiler.release", "24");

    var config = AlveoloScopeMavenConfiguration.fromPluginConfiguration(project);

    assertTrue(config.includeTests());
    assertEquals("24", config.sourceLevel());
    assertTrue(config.isExcluded(Path.of(
        "target/generated-sources/annotations/example/Generated.java")));
  }

  @Test
  void pluginConfigurationHonorsOverrides() {
    var project = project(plugin(config(
        child("includeTests", "false"),
        child("sourceLevel", "23"),
        list("modelFiles", "models/arrays.models"),
        list("excludedPaths", ".*/custom-generated(/.*)?"))));

    var config = AlveoloScopeMavenConfiguration.fromPluginConfiguration(project);

    assertFalse(config.includeTests());
    assertEquals("23", config.sourceLevel());
    assertEquals(List.of(project.getBasedir().toPath()
        .resolve("models/arrays.models")), config.modelFiles());
    assertTrue(config.isExcluded(Path.of("custom-generated/example/Source.java")));
    assertFalse(config.isExcluded(Path.of(
        "target/generated-sources/annotations/example/Generated.java")));
  }

  @Test
  void pluginConfigurationHonorsEmptyExcludedPaths() {
    var project = project(plugin(config(emptyList("excludedPaths"))));

    var config = AlveoloScopeMavenConfiguration.fromPluginConfiguration(project);

    assertEquals(List.of(), config.excludedPaths());
    assertFalse(config.isExcluded(Path.of(
        "target/generated-test-sources/test-annotations/example/Generated.java")));
  }

  @Test
  void mojoExecutionConfigurationHonorsOverrides() {
    var plugin = plugin(config());
    var execution = new MojoExecution(plugin, AlveoloScopeMaven.CHECK_GOAL,
        "alveolo-scope");
    execution.setConfiguration(config(
        child("includeTests", "false"),
        list("excludedPaths", ".*/generated-from-execution(/.*)?")));

    var config = AlveoloScopeMavenConfiguration.fromMojoExecution(
        project(plugin), execution);

    assertFalse(config.includeTests());
    assertTrue(config.isExcluded(
        Path.of("generated-from-execution/example/Generated.java")));
  }

  @Test
  void mojoParametersPreserveEmptyExcludedPaths() {
    var project = project(plugin(config()));
    var modelFile = new File(project.getBasedir(), "models/arrays.models");

    var config = AlveoloScopeMavenConfiguration.fromMojoParameters(project,
        false, "22", List.of(modelFile), List.of());

    assertFalse(config.includeTests());
    assertEquals("22", config.sourceLevel());
    assertEquals(List.of(modelFile.toPath()), config.modelFiles());
    assertEquals(List.of(), config.excludedPaths());
  }

  @Test
  void mojoParametersUseMavenDefaultsWhenExcludedPathsAreAbsent() {
    var config = AlveoloScopeMavenConfiguration.fromMojoParameters(
        project(plugin(config())), true, null, List.of(), null);

    assertTrue(config.isExcluded(Path.of(
        "target/generated-sources/annotations/example/Generated.java")));
  }

  private static MavenProject project(Plugin plugin) {
    var project = new MavenProject();
    project.setFile(Path.of("target/test-project/pom.xml")
        .toAbsolutePath().toFile());

    var build = new Build();
    build.addPlugin(plugin);
    project.setBuild(build);
    return project;
  }

  private static Plugin plugin(Xpp3Dom configuration) {
    var plugin = new Plugin();
    plugin.setGroupId(AlveoloScopeMaven.PLUGIN_GROUP_ID);
    plugin.setArtifactId(AlveoloScopeMaven.PLUGIN_ARTIFACT_ID);
    plugin.setConfiguration(configuration);
    return plugin;
  }

  private static Xpp3Dom config(Xpp3Dom... children) {
    var config = new Xpp3Dom("configuration");
    for (var child : children) {
      config.addChild(child);
    }
    return config;
  }

  private static Xpp3Dom child(String name, String value) {
    var child = new Xpp3Dom(name);
    child.setValue(value);
    return child;
  }

  private static Xpp3Dom list(String name, String... values) {
    var list = new Xpp3Dom(name);
    for (String value : values) {
      list.addChild(child(name.substring(0, name.length() - 1), value));
    }
    return list;
  }

  private static Xpp3Dom emptyList(String name) {
    return new Xpp3Dom(name);
  }
}
