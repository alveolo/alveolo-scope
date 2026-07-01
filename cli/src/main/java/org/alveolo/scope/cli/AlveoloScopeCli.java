package org.alveolo.scope.cli;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.alveolo.scope.jdt.AnalysisRequest;
import org.alveolo.scope.jdt.AnalysisSource;
import org.alveolo.scope.jdt.JdtMutationAnalyzer;

public final class AlveoloScopeCli {
  private AlveoloScopeCli() {}

  public static void main(String[] args) {
    System.exit(run(args));
  }

  static int run(String[] args) {
    try {
      var parsed = parse(args);
      if (parsed.sources().isEmpty()) {
        usage();
        return 2;
      }

      var diagnostics = new JdtMutationAnalyzer().analyze(parsed);
      for (var diagnostic : diagnostics) {
        System.err.println(diagnostic.fileName()
            + ":" + diagnostic.line()
            + ":" + diagnostic.column()
            + ": error: " + diagnostic.message());
      }

      return diagnostics.isEmpty() ? 0 : 1;
    } catch (IllegalArgumentException exception) {
      System.err.println(exception.getMessage());
      usage();
      return 2;
    } catch (IOException exception) {
      System.err.println(exception.getMessage());
      return 2;
    }
  }

  private static AnalysisRequest parse(String[] args) throws IOException {
    var builder = AnalysisRequest.builder();
    var sourceFiles = new ArrayList<Path>();
    for (int index = 0; index < args.length; index++) {
      String arg = args[index];
      switch (arg) {
        case "--source-level" -> builder.sourceLevel(requireValue(args, ++index, arg));
        case "--classpath", "-cp" -> builder.classpath(splitPaths(requireValue(args, ++index, arg)));
        case "--module-path" -> builder.modulePath(splitPaths(requireValue(args, ++index, arg)));
        case "--source-path" -> builder.sourcePath(splitPaths(requireValue(args, ++index, arg)));
        case "--models" -> builder.modelFiles(splitPaths(requireValue(args, ++index, arg)));
        case "--help", "-h" -> throw new IllegalArgumentException("");
        default -> sourceFiles.add(Path.of(arg));
      }
    }

    for (Path sourceFile : expandSources(sourceFiles)) {
      builder.addSource(new AnalysisSource(sourceFile.toString(), Files.readString(sourceFile)));
    }

    return builder.build();
  }

  private static String requireValue(String[] args, int index, String option) {
    if (index >= args.length)
      throw new IllegalArgumentException(option + " requires a value");

    return args[index];
  }

  private static List<Path> splitPaths(String value) {
    if (value.isBlank())
      return List.of();

    var paths = new ArrayList<Path>();
    for (String entry : value.split(File.pathSeparator)) {
      if (!entry.isBlank())
        paths.add(Path.of(entry));
    }

    return List.copyOf(paths);
  }

  private static List<Path> expandSources(List<Path> paths) throws IOException {
    var sources = new ArrayList<Path>();
    for (Path path : paths) {
      if (Files.isDirectory(path)) {
        try (var stream = Files.walk(path)) {
          stream
              .filter(Files::isRegularFile)
              .filter(candidate -> candidate.toString().endsWith(".java"))
              .forEach(sources::add);
        }
      } else {
        sources.add(path);
      }
    }

    return List.copyOf(sources);
  }

  private static void usage() {
    System.err.println("Usage: alveolo-scope [options] <source-file-or-directory>...");
    System.err.println("Options:");
    System.err.println("  --source-level <level>");
    System.err.println("  --classpath|-cp <path" + File.pathSeparator + "...>");
    System.err.println("  --module-path <path" + File.pathSeparator + "...>");
    System.err.println("  --source-path <path" + File.pathSeparator + "...>");
    System.err.println("  --models <path" + File.pathSeparator + "...>");
  }
}
