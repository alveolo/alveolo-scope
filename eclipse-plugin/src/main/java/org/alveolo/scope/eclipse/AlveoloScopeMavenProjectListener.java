package org.alveolo.scope.eclipse;

import java.util.List;

import org.alveolo.scope.jdt.AnalysisHostConfig;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.m2e.core.project.IMavenProjectFacade;
import org.eclipse.m2e.core.project.IMavenProjectChangedListener;
import org.eclipse.m2e.core.project.MavenProjectChangedEvent;

public final class AlveoloScopeMavenProjectListener
    implements IMavenProjectChangedListener {
  @Override
  public void mavenProjectChanged(List<MavenProjectChangedEvent> events,
      IProgressMonitor monitor) {
    for (var event : events) {
      try {
        synchronizeNature(event.getMavenProject(), monitor);
      } catch (CoreException | RuntimeException exception) {
        log("Unable to synchronize Alveolo Scope nature from Maven project",
            exception);
      }
    }
  }

  private static void synchronizeNature(IMavenProjectFacade facade,
      IProgressMonitor monitor) throws CoreException {
    if (facade == null) return;

    var project = facade.getProject();
    if (!isAccessible(project)) return;

    if (AlveoloScopeMaven.hasPlugin(facade.getMavenProject(monitor))) {
      AlveoloScopeProject.enable(project, monitor);
      AlveoloScopeProjectConfiguration.storeMavenConfig(
          project, configuration(facade, monitor));
    } else {
      AlveoloScopeProjectConfiguration.clearMavenConfig(project);
      AlveoloScopeProject.disable(project, monitor);
    }
  }

  private static AnalysisHostConfig configuration(IMavenProjectFacade facade,
      IProgressMonitor monitor) throws CoreException {
    var project = facade.getMavenProject(monitor);
    for (var execution : facade.getMojoExecutions(
        AlveoloScopeMaven.PLUGIN_GROUP_ID,
        AlveoloScopeMaven.PLUGIN_ARTIFACT_ID,
        monitor,
        AlveoloScopeMaven.CHECK_GOAL)) {
      if (AlveoloScopeMaven.isCheckExecution(execution)) {
        return AlveoloScopeMavenConfiguration.fromMojoExecution(
            project, execution);
      }
    }
    return AlveoloScopeMavenConfiguration.fromPluginConfiguration(project);
  }

  private static boolean isAccessible(IProject project) {
    return project != null && project.isAccessible();
  }

  private static void log(String message, Throwable exception) {
    ILog.of(AlveoloScopeMavenProjectListener.class).error(message, exception);
  }
}
