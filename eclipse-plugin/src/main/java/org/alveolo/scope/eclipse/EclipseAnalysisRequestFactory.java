package org.alveolo.scope.eclipse;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.alveolo.scope.jdt.AnalysisHostConfig;
import org.alveolo.scope.jdt.AnalysisRequest;
import org.alveolo.scope.jdt.AnalysisSource;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.jdt.core.IClasspathAttribute;
import org.eclipse.jdt.core.IClasspathEntry;
import org.eclipse.jdt.core.ICompilationUnit;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.JavaModelException;

final class EclipseAnalysisRequestFactory {
  AnalysisRequest forProject(IJavaProject javaProject)
      throws CoreException, IOException {
    var config = AlveoloScopeProjectConfiguration.forProject(javaProject);
    var builder = baseRequest(javaProject, config);

    for (var file : sourceFiles(javaProject, config)) {
      String fileName = fileName(file);
      if (fileName != null) {
        builder.addSource(new AnalysisSource(fileName, readSource(file)));
      }
    }

    return builder.build();
  }

  AnalysisRequest forReconcile(ICompilationUnit workingCopy, IFile file)
      throws CoreException {
    var javaProject = workingCopy.getJavaProject();
    var config = AlveoloScopeProjectConfiguration.forProject(javaProject);
    var builder = baseRequest(javaProject, config);
    String fileName = fileName(file);
    if (fileName != null) {
      builder.addSource(new AnalysisSource(fileName, workingCopy.getSource()));
    }
    return builder.build();
  }

  boolean isAnalyzed(IJavaProject javaProject, IFile file)
      throws JavaModelException {
    return isAnalyzed(javaProject, file,
        AlveoloScopeProjectConfiguration.forProject(javaProject));
  }

  private AnalysisRequest.Builder baseRequest(
      IJavaProject javaProject, AnalysisHostConfig config)
      throws JavaModelException {
    var classpath = new ArrayList<Path>();
    var modulePath = new ArrayList<Path>();
    var sourcePath = new ArrayList<Path>();
    collectPaths(javaProject, config, classpath, modulePath, sourcePath);

    return AnalysisRequest.builder()
        .sourceLevel(sourceLevel(javaProject, config))
        .classpath(classpath)
        .modulePath(modulePath)
        .sourcePath(sourcePath)
        .modelFiles(config.modelFiles());
  }

  private static List<IFile> sourceFiles(
      IJavaProject javaProject, AnalysisHostConfig config)
      throws CoreException {
    var files = new ArrayList<IFile>();
    for (var entry : javaProject.getResolvedClasspath(true)) {
      if (entry.getEntryKind() != IClasspathEntry.CPE_SOURCE
          || !includeEntry(entry, config)) {
        continue;
      }

      var resource = ResourcesPlugin.getWorkspace()
          .getRoot().findMember(entry.getPath());
      if (isExcluded(resource, config)) {
        continue;
      }

      if (resource instanceof IContainer container) {
        collectJavaFiles(container, config, files);
      } else if (resource instanceof IFile file
          && JavaCore.isJavaLikeFileName(file.getName())) {
        files.add(file);
      }
    }

    files.sort(Comparator.comparing(file -> file.getFullPath().toString()));
    return List.copyOf(files);
  }

  private static void collectJavaFiles(
      IContainer container, AnalysisHostConfig config, List<IFile> files)
      throws CoreException {
    container.accept(resource -> {
      if (isExcluded(resource, config)) {
        return false;
      }
      if (resource instanceof IFile file
          && JavaCore.isJavaLikeFileName(file.getName())) {
        files.add(file);
      }
      return true;
    });
  }

  private static void collectPaths(IJavaProject javaProject,
      AnalysisHostConfig config,
      List<Path> classpath, List<Path> modulePath, List<Path> sourcePath)
      throws JavaModelException {
    for (var entry : javaProject.getResolvedClasspath(true)) {
      if (!includeEntry(entry, config)) {
        continue;
      }

      switch (entry.getEntryKind()) {
        case IClasspathEntry.CPE_SOURCE -> {
          var sourceRoot = workspacePath(entry.getPath());
          if (!config.isExcluded(sourceRoot)) {
            addPath(sourcePath, sourceRoot);
          }
          IPath outputLocation = entry.getOutputLocation() != null
              ? entry.getOutputLocation()
              : javaProject.getOutputLocation();
          addPath(classpath, workspacePath(outputLocation));
        }
        case IClasspathEntry.CPE_LIBRARY -> {
          var target = isModulePathEntry(entry) ? modulePath : classpath;
          addPath(target, filesystemPath(entry.getPath()));
        }
        case IClasspathEntry.CPE_PROJECT -> addPath(classpath,
            workspacePath(entry.getPath()));
        default -> {
        }
      }
    }
  }

  private static boolean isAnalyzed(
      IJavaProject javaProject, IFile file, AnalysisHostConfig config)
      throws JavaModelException {
    if (file == null || config.isExcluded(resourcePath(file))) {
      return false;
    }

    var sourceEntry = sourceEntry(javaProject, file);
    return sourceEntry == null || includeEntry(sourceEntry, config);
  }

  private static IClasspathEntry sourceEntry(
      IJavaProject javaProject, IResource resource)
      throws JavaModelException {
    if (javaProject == null || resource == null) return null;

    var resourcePath = resource.getFullPath();
    for (var entry : javaProject.getResolvedClasspath(true)) {
      if (entry.getEntryKind() == IClasspathEntry.CPE_SOURCE
          && entry.getPath().isPrefixOf(resourcePath)) {
        return entry;
      }
    }
    return null;
  }

  static boolean includeEntry(IClasspathEntry entry, AnalysisHostConfig config) {
    return config.includeTests() || !isTestEntry(entry);
  }

  private static boolean isTestEntry(IClasspathEntry entry) {
    for (IClasspathAttribute attribute : entry.getExtraAttributes()) {
      if (IClasspathAttribute.TEST.equals(attribute.getName())
          && Boolean.parseBoolean(attribute.getValue())) {
        return true;
      }
    }
    return false;
  }

  private static boolean isModulePathEntry(IClasspathEntry entry) {
    for (IClasspathAttribute attribute : entry.getExtraAttributes()) {
      if (IClasspathAttribute.MODULE.equals(attribute.getName())
          && Boolean.parseBoolean(attribute.getValue()))
        return true;
    }
    return false;
  }

  private static String sourceLevel(
      IJavaProject javaProject, AnalysisHostConfig config) {
    if (config.hasSourceLevel()) {
      return config.sourceLevel();
    }

    String source = javaProject.getOption(JavaCore.COMPILER_SOURCE, true);
    return source == null || source.isBlank()
        ? JavaCore.latestSupportedJavaVersion() : source;
  }

  private static String readSource(IFile file)
      throws CoreException, IOException {
    try (InputStream contents = file.getContents()) {
      return new String(contents.readAllBytes(), charset(file));
    }
  }

  private static Charset charset(IFile file) throws CoreException {
    try {
      return Charset.forName(file.getCharset());
    } catch (IllegalArgumentException exception) {
      return StandardCharsets.UTF_8;
    }
  }

  private static String fileName(IFile file) {
    Path path = resourcePath(file);
    return path == null ? null : path.toString();
  }

  private static Path resourcePath(IResource resource) {
    return (resource == null || resource.getLocation() == null) ? null
        : resource.getLocation().toFile().toPath();
  }

  private static boolean isExcluded(
      IResource resource, AnalysisHostConfig config) {
    return config.isExcluded(resourcePath(resource));
  }

  private static Path workspacePath(IPath path) {
    if (path == null) return null;

    var resource = ResourcesPlugin.getWorkspace().getRoot().findMember(path);
    return resource == null ? filesystemPath(path) : resourcePath(resource);
  }

  private static Path filesystemPath(IPath path) {
    if (path == null) return null;

    var file = path.toFile();
    return file == null ? null : file.toPath();
  }

  private static void addPath(List<Path> paths, Path path) {
    if (path != null) {
      paths.add(path);
    }
  }
}
