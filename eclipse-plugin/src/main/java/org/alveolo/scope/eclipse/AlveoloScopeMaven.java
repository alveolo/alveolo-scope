package org.alveolo.scope.eclipse;

import java.util.Optional;

import org.apache.maven.model.Plugin;
import org.apache.maven.plugin.MojoExecution;
import org.apache.maven.project.MavenProject;

final class AlveoloScopeMaven {
  static final String PLUGIN_GROUP_ID = "org.alveolo.scope";
  static final String PLUGIN_ARTIFACT_ID = "alveolo-scope-maven-plugin";
  static final String CHECK_GOAL = "check";

  private AlveoloScopeMaven() {}

  static boolean hasPlugin(MavenProject project) {
    return plugin(project).isPresent();
  }

  static Optional<Plugin> plugin(MavenProject project) {
    if (project == null) return Optional.empty();

    for (var plugin : project.getBuildPlugins()) {
      if (isPlugin(plugin)) return Optional.of(plugin);
    }
    return Optional.empty();
  }

  static boolean isCheckExecution(MojoExecution execution) {
    return execution != null
        && PLUGIN_GROUP_ID.equals(execution.getGroupId())
        && PLUGIN_ARTIFACT_ID.equals(execution.getArtifactId())
        && CHECK_GOAL.equals(execution.getGoal());
  }

  private static boolean isPlugin(Plugin plugin) {
    return plugin != null
        && PLUGIN_GROUP_ID.equals(plugin.getGroupId())
        && PLUGIN_ARTIFACT_ID.equals(plugin.getArtifactId());
  }
}
