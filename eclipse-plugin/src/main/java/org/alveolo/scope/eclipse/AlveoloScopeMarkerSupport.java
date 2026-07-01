package org.alveolo.scope.eclipse;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;

import org.alveolo.scope.jdt.AnalysisDiagnostic;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;

final class AlveoloScopeMarkerSupport {
  void replaceProjectMarkers(IProject project,
      List<AnalysisDiagnostic> diagnostics) throws CoreException {
    clearProjectMarkers(project);
    for (var diagnostic : diagnostics) {
      var file = fileFor(diagnostic.fileName());
      if (file != null && file.exists() && project.equals(file.getProject())) {
        createMarker(file, diagnostic);
      }
    }
  }

  void replaceMarkers(List<IFile> files, List<AnalysisDiagnostic> diagnostics)
      throws CoreException {
    for (var file : files) {
      file.deleteMarkers(AlveoloScopeEclipse.MARKER_TYPE,
          false, IResource.DEPTH_ZERO);
    }

    for (var diagnostic : diagnostics) {
      var file = fileFor(diagnostic.fileName());
      if (file != null && file.exists()) {
        createMarker(file, diagnostic);
      }
    }
  }

  void clearProjectMarkers(IProject project) throws CoreException {
    if (project != null && project.isAccessible()) {
      project.deleteMarkers(AlveoloScopeEclipse.MARKER_TYPE,
          false, IResource.DEPTH_INFINITE);
    }
  }

  private static void createMarker(IFile file, AnalysisDiagnostic diagnostic)
      throws CoreException {
    var attributes = new HashMap<String, Object>();
    attributes.put(IMarker.SEVERITY, IMarker.SEVERITY_ERROR);
    attributes.put(IMarker.MESSAGE, diagnostic.message());
    attributes.put(IMarker.CHAR_START, diagnostic.startOffset());
    attributes.put(IMarker.CHAR_END,
        diagnostic.startOffset() + diagnostic.length());
    attributes.put(IMarker.LINE_NUMBER, diagnostic.line());
    attributes.put(IMarker.LOCATION, "line " + diagnostic.line());
    attributes.put(IMarker.SOURCE_ID, AlveoloScopeEclipse.SOURCE_ID);
    attributes.put(AlveoloScopeEclipse.MARKER_CODE, diagnostic.code());

    file.createMarker(AlveoloScopeEclipse.MARKER_TYPE, attributes);
  }

  private static IFile fileFor(String fileName) {
    var location = Path.of(fileName).toUri();
    var workspaceRoot = ResourcesPlugin.getWorkspace().getRoot();

    var matches = workspaceRoot.findFilesForLocationURI(location);
    return matches.length == 0 ? null : matches[0];
  }
}
