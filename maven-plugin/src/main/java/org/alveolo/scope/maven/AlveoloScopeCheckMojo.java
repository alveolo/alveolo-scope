package org.alveolo.scope.maven;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.alveolo.scope.jdt.AnalysisDiagnostic;
import org.alveolo.scope.jdt.AnalysisHostConfig;
import org.alveolo.scope.jdt.AnalysisRequest;
import org.alveolo.scope.jdt.AnalysisSource;
import org.alveolo.scope.jdt.JdtMutationAnalyzer;
import org.apache.maven.artifact.DependencyResolutionRequiredException;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.project.MavenProject;

@Mojo(
    name = "check",
    defaultPhase = LifecyclePhase.VERIFY,
    threadSafe = true,
    requiresDependencyResolution = ResolutionScope.TEST)
public final class AlveoloScopeCheckMojo extends AbstractMojo {
  static final List<String> DEFAULT_EXCLUDED_PATHS = List.of(
      ".*/target/generated-sources(/.*)?",
      ".*/target/generated-test-sources(/.*)?");

  @Parameter(defaultValue = "${project}", readonly = true, required = true)
  private MavenProject project;

  @Parameter(property = "alveoloScope.includeTests", defaultValue = "true")
  private boolean includeTests;

  @Parameter(property = "alveoloScope.sourceLevel")
  private String sourceLevel;

  @Parameter(property = "alveoloScope.modelFiles")
  private List<File> modelFiles = List.of();

  @Parameter
  private List<String> excludedPaths = DEFAULT_EXCLUDED_PATHS;

  @Override
  public void execute() throws MojoExecutionException, MojoFailureException {
    try {
      var config = analysisConfig();
      var request = AnalysisRequest.builder()
          .sourceLevel(config.sourceLevel())
          .classpath(classpath(config))
          .sourcePath(sourceRoots(config))
          .modelFiles(config.modelFiles())
          .sources(sources(config))
          .build();

      var diagnostics = new JdtMutationAnalyzer().analyze(request);
      for (AnalysisDiagnostic diagnostic : diagnostics) {
        getLog().error(diagnostic.fileName()
            + ":" + diagnostic.line()
            + ":" + diagnostic.column()
            + ": " + diagnostic.message());
      }

      if (!diagnostics.isEmpty())
        throw new MojoFailureException("Alveolo Scope found "
            + diagnostics.size() + " mutation error(s)");
    } catch (IOException exception) {
      throw new MojoExecutionException("Unable to read Java sources", exception);
    } catch (DependencyResolutionRequiredException exception) {
      throw new MojoExecutionException("Unable to resolve project classpath", exception);
    }
  }

  AnalysisHostConfig analysisConfig() {
    return AnalysisHostConfig.builder()
        .includeTests(includeTests)
        .sourceLevel(effectiveSourceLevel())
        .modelFiles(modelFiles.stream().map(File::toPath).toList())
        .excludedPaths(excludedPaths)
        .build();
  }

  private String effectiveSourceLevel() {
    if (sourceLevel != null && !sourceLevel.isBlank())
      return sourceLevel;

    var properties = project.getProperties();
    String release = properties.getProperty("maven.compiler.release");
    if (release != null && !release.isBlank())
      return release;

    String source = properties.getProperty("maven.compiler.source");
    return source == null || source.isBlank() ? "25" : source;
  }

  private List<Path> classpath(AnalysisHostConfig config)
      throws DependencyResolutionRequiredException {
    var classpath = new ArrayList<Path>();
    for (String element : project.getCompileClasspathElements()) {
      classpath.add(Path.of(element));
    }
    if (config.includeTests()) {
      for (String element : project.getTestClasspathElements()) {
        classpath.add(Path.of(element));
      }
    }
    return List.copyOf(classpath);
  }

  private List<Path> sourceRoots(AnalysisHostConfig config) {
    var roots = new ArrayList<Path>();
    project.getCompileSourceRoots().stream().map(Path::of).forEach(roots::add);
    if (config.includeTests())
      project.getTestCompileSourceRoots().stream().map(Path::of).forEach(roots::add);
    return roots.stream()
        .filter(Files::isDirectory)
        .filter(root -> !config.isExcluded(root))
        .toList();
  }

  private List<AnalysisSource> sources(AnalysisHostConfig config)
      throws IOException {
    var sources = new ArrayList<AnalysisSource>();
    for (Path root : sourceRoots(config)) {
      try (var stream = Files.walk(root)) {
        var files = stream
            .filter(Files::isRegularFile)
            .filter(path -> path.toString().endsWith(".java"))
            .filter(path -> !config.isExcluded(path))
            .sorted()
            .toList();
        for (Path file : files) {
          sources.add(new AnalysisSource(file.toString(), Files.readString(file)));
        }
      }
    }
    return List.copyOf(sources);
  }
}
