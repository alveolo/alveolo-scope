package org.alveolo.scope.eclipse;

import java.util.Arrays;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jdt.core.IJavaProject;

final class AlveoloScopeProject {
  private AlveoloScopeProject() {}

  static boolean isEnabled(IJavaProject javaProject) throws CoreException {
    return javaProject != null && isEnabled(javaProject.getProject());
  }

  static boolean isEnabled(IProject project) throws CoreException {
    return project != null && project.isAccessible()
        && project.hasNature(AlveoloScopeEclipse.NATURE_ID);
  }

  static void enable(IProject project, IProgressMonitor monitor)
      throws CoreException {
    if (project == null || !project.isAccessible() || isEnabled(project)) {
      return;
    }

    var description = project.getDescription();
    var natureIds = description.getNatureIds();
    var updated = Arrays.copyOf(natureIds, natureIds.length + 1);
    updated[natureIds.length] = AlveoloScopeEclipse.NATURE_ID;
    description.setNatureIds(updated);
    project.setDescription(description, monitor);
  }

  static void disable(IProject project, IProgressMonitor monitor)
      throws CoreException {
    if (!isEnabled(project)) return;

    var description = project.getDescription();
    var natureIds = Arrays.stream(description.getNatureIds())
        .filter(natureId -> !AlveoloScopeEclipse.NATURE_ID.equals(natureId))
        .toArray(String[]::new);
    description.setNatureIds(natureIds);
    project.setDescription(description, monitor);
  }
}
