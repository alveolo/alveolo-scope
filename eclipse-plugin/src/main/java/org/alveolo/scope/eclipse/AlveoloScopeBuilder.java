package org.alveolo.scope.eclipse;

import java.io.IOException;
import java.util.Map;

import org.alveolo.scope.jdt.JdtMutationAnalyzer;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IncrementalProjectBuilder;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jdt.core.JavaCore;

public final class AlveoloScopeBuilder extends IncrementalProjectBuilder {
  private final JdtMutationAnalyzer analyzer = new JdtMutationAnalyzer();
  private final EclipseAnalysisRequestFactory requestFactory =
      new EclipseAnalysisRequestFactory();
  private final AlveoloScopeMarkerSupport markers =
      new AlveoloScopeMarkerSupport();

  @Override
  protected IProject[] build(int kind, Map<String, String> args,
      IProgressMonitor monitor) throws CoreException {
    var project = getProject();
    if (!AlveoloScopeProject.isEnabled(project))
      return null;

    var javaProject = JavaCore.create(project);
    if (javaProject == null || !javaProject.exists())
      return null;

    try {
      var request = requestFactory.forProject(javaProject);
      if (monitor != null && monitor.isCanceled())
        return null;

      var diagnostics = analyzer.analyze(request);
      markers.replaceProjectMarkers(project, diagnostics);
    } catch (CoreException exception) {
      throw exception;
    } catch (IOException | RuntimeException exception) {
      log("Unable to run Alveolo Scope builder", exception);
    }
    return null;
  }

  @Override
  protected void clean(IProgressMonitor monitor) throws CoreException {
    markers.clearProjectMarkers(getProject());
  }

  private static void log(String message, Throwable exception) {
    ILog.of(AlveoloScopeBuilder.class).error(message, exception);
  }
}
