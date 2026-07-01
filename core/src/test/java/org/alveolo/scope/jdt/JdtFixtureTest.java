package org.alveolo.scope.jdt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;

final class JdtFixtureTest {
  @TempDir Path tempDir;

  @Test
  void checksMethodBoundariesAndReturnedArrays() {
    assertFixture(
        """
        import org.alveolo.scope.Mut;

        class Test {
          void fill(double @Mut [] array) {
            array[0] = 1.0;
          }

          void call(double[] readonly, double @Mut [] mutable, @Mut double[] rebindOnly) {
            // BUG: Diagnostic contains: mutable array parameter
            fill(readonly);
            fill(mutable);
            // BUG: Diagnostic contains: mutable array parameter
            fill(rebindOnly);
            fill(new double[1]);
          }

          void returnedArrays() {
            // BUG: Diagnostic contains: Readonly array level
            readonlyArray()[0] = 1.0;
            writableArray()[0] = 1.0;
          }

          double[] readonlyArray() {
            return new double[1];
          }

          double @Mut [] writableArray() {
            return new double[1];
          }
        }
        """);
  }

  @Test
  void checksBuiltInAndProjectModels() throws IOException {
    var model = tempDir.resolve("alveolo-scope.models");
    Files.writeString(model, "example.Mutators#wipe(*): mutableArg=0\n");

    assertFixture(
        AnalysisRequest.builder().modelFiles(List.of(model)),
        """
        package example;

        import java.util.Arrays;
        import org.alveolo.scope.Mut;

        final class Mutators {
          static void wipe(double[] array) {}
        }

        class Test {
          void mutate(double[] readonly, double @Mut [] mutable, double[] source) {
            // BUG: Diagnostic contains: mutable array parameter
            Arrays.fill(readonly, 1.0);
            Arrays.fill(mutable, 1.0);
            // BUG: Diagnostic contains: mutable array parameter
            System.arraycopy(source, 0, readonly, 0, source.length);
            System.arraycopy(source, 0, mutable, 0, source.length);
            // BUG: Diagnostic contains: mutable array parameter
            Mutators.wipe(readonly);
            Mutators.wipe(mutable);
          }
        }
        """);
  }

  @Test
  void checksBindingReassignmentAndAssignmentCompatibility() {
    assertFixture(
        """
        import org.alveolo.scope.Mut;

        class Test {
          void bindings(int value, @Mut int mutable, double[] readonly, double @Mut [] writable) {
            // BUG: Diagnostic contains: final-like
            value++;
            mutable++;
            // BUG: Diagnostic contains: final-like
            readonly = new double[1];
            // BUG: Diagnostic contains: required @Mut dimension
            double @Mut [] invalid = readonly;
            double @Mut [] valid = writable;
            double @Mut [] fresh = new double[1];
          }
        }
        """);
  }

  @Test
  void checksFieldInitializationAndPostConstructionWrites() {
    assertFixture(
        """
        class Test {
          // BUG: Diagnostic contains: must be assigned
          int missing;
          int assigned;
          int mutableLater = 0;

          Test() {
            assigned = 1;
          }

          void mutate() {
            // BUG: Diagnostic contains: Field is final-like
            mutableLater = 1;
          }
        }
        """);
  }

  private static void assertFixture(String source) {
    assertFixture(AnalysisRequest.builder(), source);
  }

  private static void assertFixture(AnalysisRequest.Builder builder, String source) {
    var expected = expectedDiagnostics(source);
    var diagnostics = new JdtMutationAnalyzer()
        .analyze(builder
            .addSource(new AnalysisSource("Test.java", source))
            .build());

    assertEquals(expected.size(), diagnostics.size(), diagnostics.toString());
    for (int index = 0; index < expected.size(); index++) {
      var expectedDiagnostic = expected.get(index);
      var actual = diagnostics.get(index);
      assertEquals(expectedDiagnostic.line(), actual.line(), actual.toString());
      assertTrue(
          actual.message().contains(expectedDiagnostic.messagePart()),
          () -> actual.message() + " does not contain " + expectedDiagnostic.messagePart());
    }
  }

  private static List<ExpectedDiagnostic> expectedDiagnostics(String source) {
    var expected = new ArrayList<ExpectedDiagnostic>();
    String[] lines = source.split("\\R");
    for (int index = 0; index < lines.length; index++) {
      String line = lines[index];
      int marker = line.indexOf("// BUG: Diagnostic contains:");
      if (marker < 0)
        continue;

      expected.add(new ExpectedDiagnostic(
          index + 2,
          line.substring(marker + "// BUG: Diagnostic contains:".length()).trim()));
    }

    return expected;
  }

  private record ExpectedDiagnostic(int line, String messagePart) {}
}
