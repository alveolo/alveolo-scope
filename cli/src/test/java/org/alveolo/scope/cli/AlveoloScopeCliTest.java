package org.alveolo.scope.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class AlveoloScopeCliTest {
  @TempDir Path tempDir;

  @Test
  void returnsFailureWhenDiagnosticsAreFound() throws IOException {
    Path source = tempDir.resolve("Test.java");
    Files.writeString(
        source,
        """
        class Test {
          void write(double[] input) {
            input[0] = 1.0;
          }
        }
        """);

    assertEquals(1, runQuietly(source));
  }

  @Test
  void returnsSuccessWhenNoDiagnosticsAreFound() throws IOException {
    Path source = tempDir.resolve("Test.java");
    Files.writeString(
        source,
        """
        import org.alveolo.scope.Mut;

        class Test {
          void write(double @Mut [] output) {
            output[0] = 1.0;
          }
        }
        """);

    assertEquals(0, runQuietly(source));
  }

  private static int runQuietly(Path source) {
    var originalErr = System.err;
    try {
      System.setErr(new PrintStream(new ByteArrayOutputStream()));
      return AlveoloScopeCli.run(new String[] {source.toString()});
    } finally {
      System.setErr(originalErr);
    }
  }
}
