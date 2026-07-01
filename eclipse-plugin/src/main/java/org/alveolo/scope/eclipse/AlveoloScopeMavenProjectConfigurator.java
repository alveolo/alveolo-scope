package org.alveolo.scope.eclipse;

import java.util.List;

import org.alveolo.scope.jdt.AnalysisHostConfig;
import org.apache.maven.plugin.MojoExecution;
import org.apache.maven.project.MavenProject;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.m2e.core.project.configurator.AbstractProjectConfigurator;
import org.eclipse.m2e.core.project.configurator.ProjectConfigurationRequest;

public final class AlveoloScopeMavenProjectConfigurator
    extends AbstractProjectConfigurator {
  @Override
  public void configure(ProjectConfigurationRequest request,
      IProgressMonitor monitor) throws CoreException {
    var project = project(request);
    AlveoloScopeProject.enable(project, monitor);
    AlveoloScopeProjectConfiguration.storeMavenConfig(
        project, configuration(request, monitor));
  }

  @Override
  public void unconfigure(ProjectConfigurationRequest request,
      IProgressMonitor monitor) throws CoreException {
    var project = project(request);
    AlveoloScopeProjectConfiguration.clearMavenConfig(project);
    AlveoloScopeProject.disable(project, monitor);
  }

  private static IProject project(ProjectConfigurationRequest request) {
    return request.mavenProjectFacade().getProject();
  }

  private AnalysisHostConfig configuration(ProjectConfigurationRequest request,
      IProgressMonitor monitor) throws CoreException {
    for (var execution : getMojoExecutions(request, monitor)) {
      if (AlveoloScopeMaven.isCheckExecution(execution)) {
        return configuration(request.mavenProject(), execution, monitor);
      }
    }
    return AlveoloScopeMavenConfiguration.fromPluginConfiguration(
        request.mavenProject());
  }

  private AnalysisHostConfig configuration(MavenProject project,
      MojoExecution execution, IProgressMonitor monitor) throws CoreException {
    Boolean includeTests = getParameterValue(
        project, "includeTests", Boolean.class, execution, monitor);
    String sourceLevel = getParameterValue(
        project, "sourceLevel", String.class, execution, monitor);
    List<?> modelFiles = getParameterValue(
        project, "modelFiles", List.class, execution, monitor);
    List<?> excludedPaths = getParameterValue(
        project, "excludedPaths", List.class, execution, monitor);

    return AlveoloScopeMavenConfiguration.fromMojoParameters(project,
        includeTests, sourceLevel, modelFiles, excludedPaths);
  }
}
