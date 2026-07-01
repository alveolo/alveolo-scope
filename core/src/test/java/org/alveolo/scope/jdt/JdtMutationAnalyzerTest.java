package org.alveolo.scope.jdt;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

final class JdtMutationAnalyzerTest {
  @Test
  void reportsReadonlyParameterArrayWrite() {
    var diagnostics = analyze(
        """
        class Test {
          void write(double[] input) {
            input[0] = 1.0;
          }
        }
        """);

    assertCodes(diagnostics, "ReadonlyArrayLevel");
  }

  @Test
  void acceptsMutableParameterArrayWrite() {
    var diagnostics = analyze(
        """
        import org.alveolo.scope.Mut;

        class Test {
          void write(double @Mut [] output) {
            output[0] = 1.0;
          }
        }
        """);

    assertCodes(diagnostics);
  }

  @Test
  void reportsReadonlyNestedArrayDimensionWrite() {
    var diagnostics = analyze(
        """
        class Test {
          void write(double[][] matrix) {
            matrix[0][0] = 1.0;
          }
        }
        """);

    assertCodes(diagnostics, "ReadonlyArrayLevel");
  }

  @Test
  void distinguishesOuterAndInnerArrayDimensions() {
    var diagnostics = analyze(
        """
        import org.alveolo.scope.Mut;

        class Test {
          void outerOnly(double @Mut [] [] matrix) {
            matrix[0] = new double[1];
            matrix[0][0] = 1.0;
          }

          void innerOnly(double[] @Mut [] matrix) {
            matrix[0] = new double[1];
            matrix[0][0] = 1.0;
          }
        }
        """);

    assertCodes(diagnostics, "ReadonlyArrayLevel", "ReadonlyArrayLevel");
  }

  @Test
  void preservesFreshArrayMutabilityForVarInference() {
    var diagnostics = analyze(
        """
        class Test {
          void write() {
            double[] explicit = new double[1];
            explicit[0] = 1.0;

            var inferred = new double[1];
            inferred[0] = 1.0;

            (new double[1])[0] = 1.0;
          }
        }
        """);

    assertCodes(diagnostics, "ReadonlyArrayLevel");
  }

  @Test
  void acceptsDelayedInitializationInIfElseBranches() {
    var diagnostics = analyze(
        """
        class Test {
          int choose(boolean flag) {
            int value;
            if (flag) {
              value = 1;
            } else {
              value = 2;
            }
            return value;
          }
        }
        """);

    assertCodes(diagnostics);
  }

  @Test
  void reportsBothAssignmentsWhenSingleIfBranchAssignmentBreaksEffectiveFinality() {
    var diagnostics = analyze(
        """
        class Test {
          int choose(boolean flag) {
            int value;
            if (flag) {
              value = 1;
            }
            value = 2;
            return value;
          }
        }
        """);

    assertCodes(diagnostics, "FinalLikeBinding", "FinalLikeBinding");
  }

  @Test
  void honorsMutationCheckerSuppressionOnLocalAndMethodScopes() {
    var diagnostics = analyze(
        """
        import org.alveolo.scope.Mut;

        class Test {
          void local(double[] readonly) {
            @SuppressWarnings("MutationChecker")
            double @Mut [] writable = readonly;
          }

          @SuppressWarnings("MutationChecker")
          void method(double[] readonly) {
            double @Mut [] writable = readonly;
          }
        }
        """);

    assertCodes(diagnostics);
  }

  private static List<AnalysisDiagnostic> analyze(String source) {
    return new JdtMutationAnalyzer()
        .analyze(AnalysisRequest.of(new AnalysisSource("Test.java", source)));
  }

  private static void assertCodes(
      List<AnalysisDiagnostic> diagnostics, String... expectedCodes) {
    assertEquals(
        List.of(expectedCodes),
        diagnostics.stream().map(AnalysisDiagnostic::code).toList());
  }
}
