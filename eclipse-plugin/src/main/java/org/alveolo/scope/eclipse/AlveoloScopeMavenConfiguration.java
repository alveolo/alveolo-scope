package org.alveolo.scope.eclipse;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.alveolo.scope.jdt.AnalysisHostConfig;
import org.apache.maven.plugin.MojoExecution;
import org.apache.maven.project.MavenProject;
import org.codehaus.plexus.util.xml.Xpp3Dom;

final class AlveoloScopeMavenConfiguration {
  static final List<String> MAVEN_DEFAULT_EXCLUDED_PATHS = List.of(
      ".*/target/generated-sources(/.*)?",
      ".*/target/generated-test-sources(/.*)?");

  private AlveoloScopeMavenConfiguration() {}

  static AnalysisHostConfig fromMojoParameters(MavenProject project,
      Boolean includeTests, String sourceLevel, List<?> modelFiles,
      List<?> excludedPaths) {
    var builder = AnalysisHostConfig.builder()
        .includeTests(includeTests == null || includeTests)
        .sourceLevel(effectiveSourceLevel(project, sourceLevel))
        .modelFiles(pathsFromObjects(project, modelFiles))
        .excludedPaths(excludedPaths == null
            ? MAVEN_DEFAULT_EXCLUDED_PATHS
            : stringsFromObjects(excludedPaths));

    return builder.build();
  }

  static AnalysisHostConfig fromMojoExecution(
      MavenProject project, MojoExecution execution) {
    if (execution == null) return fromPluginConfiguration(project);

    return fromConfiguration(project, execution.getConfiguration());
  }

  static AnalysisHostConfig fromPluginConfiguration(MavenProject project) {
    var plugin = AlveoloScopeMaven.plugin(project);
    if (plugin.isEmpty()) {
      return defaultConfig(project);
    }

    return fromConfiguration(project, plugin.get().getConfiguration());
  }

  private static AnalysisHostConfig fromConfiguration(
      MavenProject project, Object configuration) {
    if (!(configuration instanceof Xpp3Dom dom)) {
      return defaultConfig(project);
    }

    var builder = AnalysisHostConfig.builder()
        .includeTests(booleanValue(dom, "includeTests").orElse(true))
        .sourceLevel(effectiveSourceLevel(project, value(dom, "sourceLevel")))
        .modelFiles(pathList(project, dom, "modelFiles").orElse(List.of()))
        .excludedPaths(stringList(dom, "excludedPaths")
            .orElse(MAVEN_DEFAULT_EXCLUDED_PATHS));

    return builder.build();
  }

  private static AnalysisHostConfig defaultConfig(MavenProject project) {
    return AnalysisHostConfig.builder()
        .sourceLevel(effectiveSourceLevel(project, null))
        .excludedPaths(MAVEN_DEFAULT_EXCLUDED_PATHS)
        .build();
  }

  private static String effectiveSourceLevel(
      MavenProject project, String configuredSourceLevel) {
    if (configuredSourceLevel != null && !configuredSourceLevel.isBlank())
      return configuredSourceLevel;
    if (project == null)
      return "25";

    var properties = project.getProperties();
    String release = properties.getProperty("maven.compiler.release");
    if (release != null && !release.isBlank())
      return release;

    String source = properties.getProperty("maven.compiler.source");
    return source == null || source.isBlank() ? "25" : source;
  }

  private static Optional<Boolean> booleanValue(Xpp3Dom dom, String name) {
    String value = value(dom, name);
    return value == null || value.isBlank()
        ? Optional.empty()
        : Optional.of(Boolean.parseBoolean(value));
  }

  private static String value(Xpp3Dom dom, String name) {
    var child = child(dom, name);
    if (child == null) return null;

    String value = child.getValue();
    return value == null || value.isBlank() ? null : value.trim();
  }

  private static Optional<List<Path>> pathList(
      MavenProject project, Xpp3Dom dom, String name) {
    return stringList(dom, name)
        .map(values -> values.stream()
            .map(value -> path(project, value))
            .toList());
  }

  private static Optional<List<String>> stringList(Xpp3Dom dom, String name) {
    var child = child(dom, name);
    if (child == null) return Optional.empty();

    var values = new ArrayList<String>();
    if (child.getChildCount() == 0) {
      String value = child.getValue();
      if (value != null && !value.isBlank()) {
        values.add(value.trim());
      }
    } else {
      for (Xpp3Dom item : child.getChildren()) {
        String value = item.getValue();
        if (value != null && !value.isBlank()) {
          values.add(value.trim());
        }
      }
    }
    return Optional.of(List.copyOf(values));
  }

  private static Xpp3Dom child(Xpp3Dom dom, String name) {
    return dom == null ? null : dom.getChild(name);
  }

  private static List<Path> pathsFromObjects(
      MavenProject project, List<?> values) {
    if (values == null) return List.of();

    return values.stream()
        .map(value -> path(project, value))
        .filter(Objects::nonNull)
        .toList();
  }

  private static Path path(MavenProject project, Object value) {
    if (value == null) return null;
    if (value instanceof Path path) return path;
    if (value instanceof File file) return file.toPath();

    return path(project, String.valueOf(value));
  }

  private static Path path(MavenProject project, String value) {
    if (value == null || value.isBlank()) return null;

    var path = Path.of(value);
    if (path.isAbsolute() || project == null || project.getBasedir() == null) {
      return path;
    }
    return project.getBasedir().toPath().resolve(path);
  }

  private static List<String> stringsFromObjects(List<?> values) {
    return values.stream()
        .filter(Objects::nonNull)
        .map(String::valueOf)
        .filter(value -> !value.isBlank())
        .toList();
  }
}
