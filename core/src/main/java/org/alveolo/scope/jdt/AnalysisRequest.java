package org.alveolo.scope.jdt;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Source files and options for one analyzer pass.
 */
public record AnalysisRequest(
    List<AnalysisSource> sources,
    String sourceLevel,
    List<Path> classpath,
    List<Path> modulePath,
    List<Path> sourcePath,
    List<Path> modelFiles) {
  public AnalysisRequest {
    sources = List.copyOf(sources);
    sourceLevel = sourceLevel == null || sourceLevel.isBlank() ? "25" : sourceLevel;
    classpath = copyOrEmpty(classpath);
    modulePath = copyOrEmpty(modulePath);
    sourcePath = copyOrEmpty(sourcePath);
    modelFiles = copyOrEmpty(modelFiles);
  }

  public AnalysisRequest(List<AnalysisSource> sources) {
    this(sources, "25", List.of(), List.of(), List.of(), List.of());
  }

  public static AnalysisRequest of(AnalysisSource... sources) {
    return new AnalysisRequest(List.of(sources));
  }

  public static Builder builder() {
    return new Builder();
  }

  private static List<Path> copyOrEmpty(List<Path> paths) {
    return paths == null ? List.of() : List.copyOf(paths);
  }

  public static final class Builder {
    private final List<AnalysisSource> sources = new ArrayList<>();
    private String sourceLevel = "25";
    private List<Path> classpath = List.of();
    private List<Path> modulePath = List.of();
    private List<Path> sourcePath = List.of();
    private List<Path> modelFiles = List.of();

    public Builder addSource(AnalysisSource source) {
      sources.add(source);
      return this;
    }

    public Builder sources(List<AnalysisSource> sources) {
      this.sources.clear();
      this.sources.addAll(sources);
      return this;
    }

    public Builder sourceLevel(String sourceLevel) {
      this.sourceLevel = sourceLevel;
      return this;
    }

    public Builder classpath(List<Path> classpath) {
      this.classpath = List.copyOf(classpath);
      return this;
    }

    public Builder modulePath(List<Path> modulePath) {
      this.modulePath = List.copyOf(modulePath);
      return this;
    }

    public Builder sourcePath(List<Path> sourcePath) {
      this.sourcePath = List.copyOf(sourcePath);
      return this;
    }

    public Builder modelFiles(List<Path> modelFiles) {
      this.modelFiles = List.copyOf(modelFiles);
      return this;
    }

    public AnalysisRequest build() {
      return new AnalysisRequest(
          sources, sourceLevel, classpath, modulePath, sourcePath, modelFiles);
    }
  }
}
