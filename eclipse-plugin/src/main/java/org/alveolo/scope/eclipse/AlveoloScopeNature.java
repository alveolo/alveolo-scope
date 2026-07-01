package org.alveolo.scope.eclipse;

import java.util.Arrays;
import java.util.stream.Stream;

import org.eclipse.core.resources.ICommand;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectNature;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.jdt.core.JavaCore;

public final class AlveoloScopeNature implements IProjectNature {
  private IProject project;

  @Override
  public void configure() throws CoreException {
    var description = project.getDescription();

    var commands = description.getBuildSpec();
    if (hasBuilder(commands)) return;

    ICommand builder = description.newCommand();
    builder.setBuilderName(AlveoloScopeEclipse.BUILDER_ID);

    ICommand[] updated = Arrays.copyOf(commands, commands.length + 1);
    int index = insertionIndex(commands);

    System.arraycopy(commands, index,
        updated, index + 1, commands.length - index);

    updated[index] = builder;

    description.setBuildSpec(updated);
    project.setDescription(description, null);
  }

  @Override
  public void deconfigure() throws CoreException {
    var description = project.getDescription();
    ICommand[] commands = description.getBuildSpec();
    ICommand[] updated = Arrays.stream(commands)
        .filter(command -> !AlveoloScopeEclipse.BUILDER_ID
            .equals(command.getBuilderName()))
        .toArray(ICommand[]::new);

    if (updated.length != commands.length) {
      description.setBuildSpec(updated);
      project.setDescription(description, null);
    }

    project.deleteMarkers(AlveoloScopeEclipse.MARKER_TYPE,
        false, IResource.DEPTH_INFINITE);
  }

  @Override
  public IProject getProject() {
    return project;
  }

  @Override
  public void setProject(IProject project) {
    this.project = project;
  }

  private static boolean hasBuilder(ICommand[] commands) {
    return Stream.of(commands).anyMatch(
        cmd -> AlveoloScopeEclipse.BUILDER_ID.equals(cmd.getBuilderName()));
  }

  private static int insertionIndex(ICommand[] commands) {
    for (int index = 0; index < commands.length; index++) {
      if (JavaCore.BUILDER_ID.equals(commands[index].getBuilderName()))
        return index + 1;
    }
    return commands.length;
  }
}
