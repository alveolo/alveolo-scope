package org.alveolo.scope.eclipse;

import java.util.List;

import org.alveolo.scope.jdt.JdtMutationAnalyzer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.ILog;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.compiler.CompilationParticipant;
import org.eclipse.jdt.core.compiler.ReconcileContext;

public final class AlveoloScopeCompilationParticipant
    extends CompilationParticipant {
  private final JdtMutationAnalyzer analyzer = new JdtMutationAnalyzer();
  private final EclipseAnalysisRequestFactory requestFactory =
      new EclipseAnalysisRequestFactory();
  private final AlveoloScopeMarkerSupport markers =
      new AlveoloScopeMarkerSupport();

  @Override
  public boolean isActive(IJavaProject project) {
    try {
      return AlveoloScopeProject.isEnabled(project);
    } catch (CoreException exception) {
      return false;
    }
  }

  @Override
  public void reconcile(ReconcileContext context) {
    var workingCopy = context.getWorkingCopy();
    if (workingCopy == null) return;

    try {
      if (!AlveoloScopeProject.isEnabled(workingCopy.getJavaProject())) return;

      var resource = workingCopy.getResource();
      if (resource instanceof IFile file && file.exists()
          && JavaCore.isJavaLikeFileName(file.getName())) {
        if (!requestFactory.isAnalyzed(workingCopy.getJavaProject(), file)) {
          markers.replaceMarkers(List.of(file), List.of());
          return;
        }

        var request = requestFactory.forReconcile(workingCopy, file);
        var diagnostics = analyzer.analyze(request);
        markers.replaceMarkers(List.of(file), diagnostics);
      } else return;
    } catch (CoreException | RuntimeException exception) {
      log("Unable to run Alveolo Scope during Eclipse reconcile", exception);
    }
  }

  private static void log(String message, Throwable exception) {
    ILog.of(AlveoloScopeCompilationParticipant.class).error(message, exception);
  }
}
