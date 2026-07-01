package org.alveolo.scope.eclipse;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.maven.model.Build;
import org.apache.maven.model.Plugin;
import org.apache.maven.project.MavenProject;
import org.junit.jupiter.api.Test;

final class AlveoloScopeMavenTest {
  @Test
  void detectsConfiguredMavenPlugin() {
    var project = projectWith(plugin(
        AlveoloScopeMaven.PLUGIN_GROUP_ID,
        AlveoloScopeMaven.PLUGIN_ARTIFACT_ID));

    assertTrue(AlveoloScopeMaven.hasPlugin(project));
  }

  @Test
  void ignoresOtherMavenPlugins() {
    var project = projectWith(plugin(
        "org.apache.maven.plugins",
        "maven-compiler-plugin"));

    assertFalse(AlveoloScopeMaven.hasPlugin(project));
  }

  private static MavenProject projectWith(Plugin plugin) {
    var build = new Build();
    build.addPlugin(plugin);
    var project = new MavenProject();
    project.setBuild(build);
    return project;
  }

  private static Plugin plugin(String groupId, String artifactId) {
    var plugin = new Plugin();
    plugin.setGroupId(groupId);
    plugin.setArtifactId(artifactId);
    return plugin;
  }
}
