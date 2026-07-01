package org.alveolo.scope.eclipse;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.alveolo.scope.jdt.AnalysisHostConfig;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.ProjectScope;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.jdt.core.IJavaProject;
import org.osgi.service.prefs.BackingStoreException;

final class AlveoloScopeProjectConfiguration {
  private static final String KEY_MAVEN_CONFIGURED = "mavenConfigured";
  private static final String KEY_INCLUDE_TESTS = "includeTests";
  private static final String KEY_SOURCE_LEVEL = "sourceLevel";
  private static final String KEY_MODEL_FILES = "modelFiles";
  private static final String KEY_EXCLUDED_PATHS = "excludedPaths";

  private AlveoloScopeProjectConfiguration() {}

  static AnalysisHostConfig forProject(IJavaProject javaProject) {
    return javaProject == null
        ? AnalysisHostConfig.defaults()
        : forProject(javaProject.getProject());
  }

  static AnalysisHostConfig forProject(IProject project) {
    return isAccessible(project)
        ? readProjectConfig(project)
        : AnalysisHostConfig.defaults();
  }

  static void storeMavenConfig(IProject project, AnalysisHostConfig config)
      throws CoreException {
    if (!isAccessible(project)) return;

    var node = node(project);
    node.putBoolean(KEY_MAVEN_CONFIGURED, true);
    node.putBoolean(KEY_INCLUDE_TESTS, config.includeTests());
    putNullable(node, KEY_SOURCE_LEVEL, config.sourceLevel());
    putPathList(node, KEY_MODEL_FILES, config.modelFiles());
    putStringList(node, KEY_EXCLUDED_PATHS, config.excludedPaths());
    flush(node);
  }

  static void clearMavenConfig(IProject project) throws CoreException {
    if (!isAccessible(project)) return;

    var node = node(project);
    node.remove(KEY_MAVEN_CONFIGURED);
    node.remove(KEY_INCLUDE_TESTS);
    node.remove(KEY_SOURCE_LEVEL);
    node.remove(KEY_MODEL_FILES);
    node.remove(KEY_EXCLUDED_PATHS);
    flush(node);
  }

  private static AnalysisHostConfig readProjectConfig(IProject project) {
    var node = node(project);
    return AnalysisHostConfig.builder()
        .includeTests(node.getBoolean(KEY_INCLUDE_TESTS, true))
        .sourceLevel(node.get(KEY_SOURCE_LEVEL, null))
        .modelFiles(readPathList(
            node.get(KEY_MODEL_FILES, null), defaultModelFiles(project)))
        .excludedPaths(readStringList(
            node.get(KEY_EXCLUDED_PATHS, null), List.of()))
        .build();
  }

  private static List<Path> defaultModelFiles(IProject project) {
    var modelFiles = new ArrayList<Path>();
    addProjectFile(modelFiles, project, "alveolo-scope.models");
    addProjectFile(modelFiles, project, "config/alveolo-scope.models");
    return List.copyOf(modelFiles);
  }

  private static void addProjectFile(
      List<Path> paths, IProject project, String projectRelativePath) {
    if (!isAccessible(project)) return;

    var file = project.getFile(projectRelativePath);
    if (file.exists() && file.getLocation() != null) {
      paths.add(file.getLocation().toFile().toPath());
    }
  }

  private static void putNullable(
      IEclipsePreferences node, String key, String value) {
    if (value == null || value.isBlank()) {
      node.remove(key);
    } else {
      node.put(key, value);
    }
  }

  private static void putPathList(
      IEclipsePreferences node, String key, List<Path> values) {
    putStringList(node, key, values.stream().map(Path::toString).toList());
  }

  private static void putStringList(
      IEclipsePreferences node, String key, List<String> values) {
    node.put(key, values == null ? "" : String.join("\n", values));
  }

  private static List<Path> readPathList(
      String value, List<Path> defaultValue) {
    var defaultStrings = defaultValue.stream()
        .map(Path::toString)
        .toList();
    return readStringList(value, defaultStrings).stream()
        .map(Path::of)
        .toList();
  }

  private static List<String> readStringList(
      String value, List<String> defaultValue) {
    if (value == null) return defaultValue;
    if (value.isEmpty()) return List.of();

    return value.lines()
        .filter(line -> !line.isBlank())
        .toList();
  }

  private static IEclipsePreferences node(IProject project) {
    return new ProjectScope(project).getNode(AlveoloScopeEclipse.PLUGIN_ID);
  }

  private static boolean isAccessible(IProject project) {
    return project != null && project.isAccessible();
  }

  private static void flush(IEclipsePreferences node) throws CoreException {
    try {
      node.flush();
    } catch (BackingStoreException exception) {
      throw new CoreException(new Status(IStatus.ERROR,
          AlveoloScopeEclipse.PLUGIN_ID,
          "Unable to store Alveolo Scope project configuration", exception));
    }
  }
}
