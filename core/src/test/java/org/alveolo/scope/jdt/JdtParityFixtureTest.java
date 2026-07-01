package org.alveolo.scope.jdt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class JdtParityFixtureTest {
  @TempDir Path tempDir;

  @Test
  void reportsWritesThroughReadonlyReferences() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          void write(double[] input, double[][] matrix) {
            // BUG: Diagnostic contains: Readonly array level
            input[0] = 1.0;
            // BUG: Diagnostic contains: Readonly array level
            input[0] += 1.0;
            // BUG: Diagnostic contains: Readonly array level
            input[0]++;
            // BUG: Diagnostic contains: Readonly array level
            ++input[0];
            // BUG: Diagnostic contains: Readonly array level
            matrix[0] = new double[1];
            // BUG: Diagnostic contains: Readonly array level
            matrix[0][0] = 1.0;
          }
        }
        """));
  }

  @Test
  void constructorsRejectWritesThroughReadonlyReferences() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          Test(double[] readonly) {
            // BUG: Diagnostic contains: Readonly array level
            readonly[0] = 1.0;

            double[] returned = readonlyArray();
            // BUG: Diagnostic contains: Readonly array level
            returned[0] = 1.0;

            double[] fresh = new double[1];
            // BUG: Diagnostic contains: Readonly array level
            fresh[0] = 1.0;

            var inferredFresh = new double[1];
            inferredFresh[0] = 1.0;
          }

          double[] readonlyArray() {
            return new double[1];
          }
        }
        """));
  }

  @Test
  void acceptsWritesThroughMutableArrayDimensions() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        class Test {
          void write(double @Mut [] output, double @Mut [] @Mut [] matrix) {
            output[0] = 1.0;
            output[0] += 1.0;
            output[0]++;
            ++output[0];
            matrix[0] = new double[1];
            matrix[0][0] = 1.0;
            (new double[1])[0] = 1.0;
          }
        }
        """));
  }

  @Test
  void distinguishesOuterAndInnerArrayDimensions() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        class Test {
          void outerOnly(double @Mut [] [] matrix) {
            matrix[0] = new double[1];
            // BUG: Diagnostic contains: Readonly array level
            matrix[0][0] = 1.0;
          }

          void innerOnly(double[] @Mut [] matrix) {
            // BUG: Diagnostic contains: Readonly array level
            matrix[0] = new double[1];
            matrix[0][0] = 1.0;
          }
        }
        """));
  }

  @Test
  void freshArrayAllocationsDoNotMutateExplicitReadonlyDeclarations() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        class Test {
          void arrays() {
            double[] explicit = new double[1];
            // BUG: Diagnostic contains: Readonly array level
            explicit[0] = 1.0;

            var inferred = new double[1];
            inferred[0] = 1.0;

            double @Mut [] mutable = new double[1];
            mutable[0] = 1.0;

            double[] initialized = new double[] {1.0, 2.0};
            // BUG: Diagnostic contains: Readonly array level
            initialized[0] = 3.0;

            var inferredInitialized = new double[] {1.0, 2.0};
            // BUG: Diagnostic contains: Readonly array level
            inferredInitialized[0] = 3.0;

            // BUG: Diagnostic contains: Readonly array level
            (new double[] {1.0, 2.0})[0] = 3.0;

            (new double[1])[0] = 1.0;
          }

          void matrices() {
            double[][] matrix = new double[1][1];
            // BUG: Diagnostic contains: Readonly array level
            matrix[0] = new double[1];
            // BUG: Diagnostic contains: Readonly array level
            matrix[0][0] = 1.0;

            var inferredMatrix = new double[1][1];
            inferredMatrix[0] = new double[1];
            inferredMatrix[0][0] = 1.0;

            double @Mut [] @Mut [] mutableMatrix = new double[1][1];
            mutableMatrix[0] = new double[1];
            mutableMatrix[0][0] = 1.0;
          }
        }
        """));
  }

  @Test
  void rejectsReassignmentOfReadonlyParametersAndLocals() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          void parameters(int value, double[] array) {
            // BUG: Diagnostic contains: final-like
            value = 2;
            // BUG: Diagnostic contains: final-like
            value += 1;
            // BUG: Diagnostic contains: final-like
            value++;
            // BUG: Diagnostic contains: final-like
            ++value;
            // BUG: Diagnostic contains: final-like
            array = new double[1];
          }

          void locals() {
            int value = 1;
            double[] array = new double[1];
            // BUG: Diagnostic contains: final-like
            value = 2;
            // BUG: Diagnostic contains: final-like
            value += 1;
            // BUG: Diagnostic contains: final-like
            value++;
            // BUG: Diagnostic contains: final-like
            array = new double[2];
          }
        }
        """));
  }

  @Test
  void acceptsDeclarationMutBindings() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        class Test {
          void bindings(@Mut int parameter, @Mut Object object, @Mut double[] array) {
            parameter = 2;
            parameter += 1;
            parameter++;
            ++parameter;
            object = new Object();
            array = new double[1];
          }
        }
        """));
  }

  @Test
  void declarationMutDoesNotPermitArrayElementWrites() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        class Test {
          void write(@Mut double[] output) {
            // BUG: Diagnostic contains: Readonly array level
            output[0] = 1.0;
          }
        }
        """));
  }

  @Test
  void declarationAndDimensionMutTogetherPermitRebindingAndArrayElementWrites() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        class Test {
          void both(@Mut double @Mut [] array) {
            array = new double[1];
            array[0] = 1.0;
          }
        }
        """));
  }

  @Test
  void acceptsForLoopUpdateClauseMutationsWithoutMut() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          void counters(int n) {
            for (int i = 0; i < n; i++) {}
            for (int j = 0; j < n; j += 1) {}
            for (int k = 0; k < n; ++k) {}
            for (int l = 0; l < n; l = l + 1) {}
            for (int a = 0, b = n; a < b; a++, b -= 1) {}
          }
        }
        """));
  }

  @Test
  void rejectsForLoopUpdateMutationsOfVariablesDeclaredOutsideTheLoop() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          void locals(int n) {
            int predeclared = 0;
            // BUG: Diagnostic contains: final-like
            for (; predeclared < n; predeclared = predeclared + 1) {}

            int a = 0;
            int b = n;
            // BUG: Diagnostic contains: final-like
            for (; a < b; a++) {}
            // BUG: Diagnostic contains: final-like
            for (; a < b; b -= 1) {}
          }

          void parameters(int n, int parameterIndex) {
            // BUG: Diagnostic contains: final-like
            for (; parameterIndex < n; parameterIndex++) {}
          }
        }
        """));
  }

  @Test
  void stillRejectsForLoopBodyMutationsWithoutMut() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          void body(int n) {
            for (int i = 0; i < n; i++) {
              // BUG: Diagnostic contains: final-like
              i++;
            }
          }
        }
        """));
  }

  @Test
  void acceptsDelayedSingleInitializationAndExplicitMutableFreshArrayContents() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          void delayedPrimitiveInTryCatch(String text) {
            double outputDbfs;
            try {
              outputDbfs = Double.parseDouble(text);
            } catch (NumberFormatException exception) {
              return;
            }
            use(outputDbfs);
          }

          void delayedFreshArrayReferenceWithMutableDimension(int length) {
            double @org.alveolo.scope.Mut [] values;
            values = new double[length];
            values[0] = 1.0;
          }

          int delayedIfElseInitialization(boolean enabled) {
            int value;
            if (enabled) {
              value = 1;
            } else {
              value = 2;
            }
            return value;
          }

          private static void use(double value) {}
        }
        """));
  }

  @Test
  void explicitJavaFinalLocalsAreLeftToJavacWithoutFreshArrayInference() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        class Test {
          void delayedFinalArray() {
            final double[] values;
            values = new double[1];
            // BUG: Diagnostic contains: Readonly array level
            values[0] = 1.0;

            final double @Mut [] mutable;
            mutable = new double[1];
            mutable[0] = 1.0;
          }
        }
        """));
  }

  @Test
  void rejectsNonFinalDelayedLocalsAndReadonlyReturnedArrayContents() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          int assignedTwice() {
            int value;
            // BUG: Diagnostic contains: final-like
            value = 1;
            // BUG: Diagnostic contains: final-like
            value = 2;
            return value;
          }

          void returnedArrayStillFollowsReturnType() {
            double[] values;
            values = readonlyArray();
            // BUG: Diagnostic contains: Readonly array level
            values[0] = 1.0;
          }

          void explicitReadonlyDelayedFreshArrayStaysReadonly() {
            double[] values;
            values = new double[1];
            // BUG: Diagnostic contains: Readonly array level
            values[0] = 1.0;
          }

          private static double[] readonlyArray() {
            return new double[1];
          }
        }
        """));
  }

  @Test
  void keepsEnhancedForVariablesNonReassignable() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          void scan(int[] values) {
            for (int value : values) {
              // BUG: Diagnostic contains: final-like
              value++;
            }
          }
        }
        """));
  }

  @Test
  void rejectsReadonlyReferencePassedToMutableArrayParameter() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        class Test {
          void fill(double @Mut [] array) {
            array[0] = 1.0;
          }

          void consume(double[] array) {}

          void call(double[] readonly, double @Mut [] mutable, @Mut double[] rebindOnly) {
            // BUG: Diagnostic contains: mutable array parameter
            fill(readonly);
            fill(mutable);
            // BUG: Diagnostic contains: mutable array parameter
            fill(rebindOnly);
            fill(new double[1]);
            consume(readonly);
            consume(mutable);
            consume(rebindOnly);
          }
        }
        """));
  }

  @Test
  void constructorsRejectReadonlyReferencesPassedToMutableArrayParameters() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        class Test {
          Test(double[] readonly) {
            // BUG: Diagnostic contains: mutable array parameter
            fill(readonly);

            double[] returned = readonlyArray();
            // BUG: Diagnostic contains: mutable array parameter
            fill(returned);

            double[] fresh = new double[1];
            // BUG: Diagnostic contains: mutable array parameter
            fill(fresh);
            var inferredFresh = new double[1];
            fill(inferredFresh);
            fill(new double[1]);
            // BUG: Diagnostic contains: mutable array parameter
            fill(new double[] {1.0, 2.0});
          }

          void fill(double @Mut [] array) {
            array[0] = 1.0;
          }

          double[] readonlyArray() {
            return new double[1];
          }
        }
        """));
  }

  @Test
  void checksNestedArrayArgumentDimensions() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        class Test {
          void fill(double @Mut [] row) {
            row[0] = 1.0;
          }

          void call(double[][] readonly, double[] @Mut [] mutableRows, double @Mut [] [] mutableOuterOnly) {
            // BUG: Diagnostic contains: mutable array parameter
            fill(readonly[0]);
            fill(mutableRows[0]);
            // BUG: Diagnostic contains: mutable array parameter
            fill(mutableOuterOnly[0]);
          }
        }
        """));
  }

  @Test
  void mutablePrimitiveParameterDoesNotConstrainCallSite() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        class Test {
          void scan(@Mut int index) {
            index++;
          }

          void call(int value) {
            scan(value);
          }
        }
        """));
  }

  @Test
  void methodReturnedArraysFollowReturnType() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        class Test {
          void returnedArrays() {
            // BUG: Diagnostic contains: Readonly array level
            readonlyArray()[0] = 1.0;
            writableArray()[0] = 1.0;

            var readonly = readonlyArray();
            // BUG: Diagnostic contains: Readonly array level
            readonly[0] = 1.0;

            var writable = writableArray();
            writable[0] = 1.0;

            double[] explicit = writableArray();
            // BUG: Diagnostic contains: Readonly array level
            explicit[0] = 1.0;

            double @Mut [] explicitMutable = writableArray();
            explicitMutable[0] = 1.0;
          }

          double[] readonlyArray() {
            return new double[1];
          }

          double @Mut [] writableArray() {
            return new double[1];
          }
        }
        """));
  }

  @Test
  void annotatedCastsCanIntroduceArrayDimensionPermission() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        class Test {
          void cast(double[] input) {
            var mutable = (double @Mut []) input;
            mutable[0] = 1.0;
          }
        }
        """));
  }

  @Test
  void mutableArrayTargetsRequireMutableArraySources() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        class Test {
          void assignments(double[] readonly, double @Mut [] mutable) {
            // BUG: Diagnostic contains: required @Mut dimension
            double @Mut [] fromReadonly = readonly;
            double @Mut [] fromMutable = mutable;
            double @Mut [] fromFresh = new double[1];
            double @Mut [] fromNull = null;
            // BUG: Diagnostic contains: required @Mut dimension
            double @Mut [] fromInitialized = new double[] {1.0, 2.0};

            double[] dropped = mutable;
            // BUG: Diagnostic contains: Readonly array level
            dropped[0] = 1.0;
          }

          void delayed() {
            double @Mut [] mutable;
            mutable = new double[1];
            mutable[0] = 1.0;

            double @Mut [] nullable;
            nullable = null;

            double @Mut [] invalid;
            // BUG: Diagnostic contains: required @Mut dimension
            invalid = readonlyArray();
          }

          void callNull() {
            fill(null);
          }

          double[] readonlyArray() {
            return new double[1];
          }

          void fill(double @Mut [] array) {}
        }
        """));
  }

  @Test
  void varargsBodyRequiresMutableEllipsisForElementWrites() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        class Test {
          void readonly(double... values) {
            // BUG: Diagnostic contains: Readonly array level
            values[0] = 1.0;
          }

          void rebindOnly(@Mut double... values) {
            // BUG: Diagnostic contains: Readonly array level
            values[0] = 1.0;
            values = new double[1];
            // BUG: Diagnostic contains: Readonly array level
            values[0] = 1.0;
          }

          void write(double @Mut ... values) {
            values[0] = 1.0;
          }

          void both(@Mut double @Mut ... values) {
            values = new double[1];
            values[0] = 1.0;
          }
        }
        """));
  }

  @Test
  void varargsCallSiteDistinguishesExistingArraysFromExpandedArguments() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        class Test {
          void write(double @Mut ... values) {}

          void call(double[] readonly, double @Mut [] mutable) {
            // BUG: Diagnostic contains: mutable array parameter
            write(readonly);
            write(mutable);
            write(new double[1]);
            // BUG: Diagnostic contains: mutable array parameter
            write(new double[] {1.0, 2.0});
            write(1.0, 2.0);
            write();
          }
        }
        """));
  }

  @Test
  void rejectsReadonlyReferencesPassedToBuiltInJdkMutators() {
    assertFixture(source(
        "Test.java",
        """
        import java.util.Arrays;
        import org.alveolo.scope.Mut;

        class Test {
          void mutate(double[] readonly, double @Mut [] mutable, @Mut double[] rebindOnly, double[] source) {
            // BUG: Diagnostic contains: mutable array parameter
            Arrays.fill(readonly, 1.0);
            Arrays.fill(mutable, 1.0);
            // BUG: Diagnostic contains: mutable array parameter
            Arrays.fill(rebindOnly, 1.0);
            // BUG: Diagnostic contains: mutable array parameter
            Arrays.sort(readonly);
            Arrays.sort(mutable);
            // BUG: Diagnostic contains: mutable array parameter
            Arrays.parallelSort(readonly);
            Arrays.parallelSort(mutable);
            // BUG: Diagnostic contains: mutable array parameter
            System.arraycopy(source, 0, readonly, 0, source.length);
            System.arraycopy(source, 0, mutable, 0, source.length);
          }
        }
        """));
  }

  @Test
  void appliesProjectLocalModelFile() throws IOException {
    Path model = tempDir.resolve("alveolo-scope.models");
    Files.writeString(model, "example.Mutators#wipe(*): mutableArg=0\n");

    assertFixture(
        AnalysisRequest.builder().modelFiles(List.of(model)),
        source(
            "example/Mutators.java",
            """
            package example;

            public final class Mutators {
              private Mutators() {}

              public static void wipe(double[] array) {}
            }
            """),
        source(
            "example/Test.java",
            """
            package example;

            import org.alveolo.scope.Mut;

            class Test {
              void mutate(double[] readonly, double @Mut [] mutable) {
                // BUG: Diagnostic contains: mutable array parameter
                Mutators.wipe(readonly);
                Mutators.wipe(mutable);
              }
            }
            """));
  }

  @Test
  void acceptsMutOnNonArrayBindings() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        class Test {
          void primitive(@Mut int value) {
            value++;
          }

          void object(@Mut Object value) {
            value = new Object();
          }

          void local() {
            @Mut String text = "";
            text = "next";
          }
        }
        """));
  }

  @Test
  void leafMutDoesNotPermitArrayElementWrites() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        class Test {
          void array(@Mut double[] values) {
            // BUG: Diagnostic contains: Readonly array level
            values[0] = 1.0;
          }
        }
        """));
  }

  @Test
  void requiresUnannotatedFieldsToBeInitialized() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          // BUG: Diagnostic contains: must be assigned
          int field;
        }
        """));
  }

  @Test
  void acceptsFinalLikeFieldInitializationPaths() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          int declaration = 1;
          int fromInitializer;
          int fromConstructor;
          static int staticField;

          {
            fromInitializer = 1;
          }

          static {
            staticField = 1;
          }

          Test() {
            fromConstructor = 1;
          }
        }
        """));
  }

  @Test
  void suppressWarningsOnFieldSkipsFinalLikeInitializationDiagnostic() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          @SuppressWarnings("MutationChecker")
          int externallyInitialized;
        }
        """));
  }

  @Test
  void fieldSuppressionDoesNotPermitSourceWrites() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          @SuppressWarnings("MutationChecker")
          int externallyInitialized;

          void mutate() {
            // BUG: Diagnostic contains: Field is final-like
            externallyInitialized = 1;
          }
        }
        """));
  }

  @Test
  void explicitJavaFinalFieldsAreLeftToJavac() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          final int left;
          final int right;

          Test() {
            left = right = 1;
          }
        }
        """));
  }

  @Test
  void acceptsChainedAssignmentsDuringFinalLikeFieldInitialization() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          int left;
          int right;

          Test() {
            left = right = 1;
          }
        }
        """));
  }

  @Test
  void acceptsPulseStyleConstructorInitialization() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        class Test {
          enum Plan {
            SPLIT_RADIX, MIXED_RADIX, BLUESTEIN
          }

          private final int n;
          private final int nBluestein;
          private final int nw;
          private final int nc;
          private final double[] wtable;
          private final double[] wtable_r;
          private double[] bk1;
          private double[] bk2;
          private final Plan plan;

          Test(int n) {
            this.n = n;

            if (n == 1) {
              plan = Plan.SPLIT_RADIX;
              nBluestein = 0;
              nw = 1;
              nc = 2;
              wtable = wtable_r = null;
              bk1 = bk2 = null;
            } else if (n == 2) {
              plan = Plan.BLUESTEIN;
              nBluestein = 4;
              nw = 2;
              nc = 1;
              wtable = wtable_r = null;
              double @Mut [] bk1 = new double[2];
              double @Mut [] bk2 = new double[2];
              this.bk1 = bk1;
              this.bk2 = bk2;
            } else {
              plan = Plan.MIXED_RADIX;
              nBluestein = 0;
              nw = nc = 0;
              wtable = new double[0];
              wtable_r = new double[0];
              bk1 = bk2 = null;
            }
          }
        }
        """));
  }

  @Test
  void acceptsConstructorBranchAssignmentsWhenAllPathsAssign() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          int field;

          Test(boolean enabled) {
            if (enabled) {
              field = 1;
            } else {
              field = 2;
            }
          }
        }
        """));
  }

  @Test
  void rejectsMissingConstructorBranchAssignment() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          // BUG: Diagnostic contains: must be assigned
          int field;

          Test(boolean enabled) {
            if (enabled) {
              field = 1;
            }
          }
        }
        """));
  }

  @Test
  void rejectsExplicitConstructorReturnBeforeAssignment() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          // BUG: Diagnostic contains: must be assigned
          int field;

          Test(boolean skip) {
            if (skip) {
              return;
            }
            field = 1;
          }
        }
        """));
  }

  @Test
  void acceptsConstructorChainingToAssignedConstructor() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          int field;

          Test() {
            this(1);
          }

          Test(int value) {
            field = value;
          }
        }
        """));
  }

  @Test
  void rejectsRepeatedConstructionAssignments() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          int field;

          Test() {
            field = 1;
            // BUG: Diagnostic contains: may only be assigned once
            field = 2;
          }
        }
        """));
  }

  @Test
  void rejectsPostConstructionFieldWritesWithoutDeclarationMut() {
    assertFixture(source(
        "Test.java",
        """
        class Test {
          int field = 0;

          void mutate() {
            // BUG: Diagnostic contains: Field is final-like
            field = 1;
            // BUG: Diagnostic contains: Field is final-like
            field++;
          }
        }
        """));
  }

  @Test
  void declarationMutFieldsOptOutOfBindingRestrictions() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        class Test {
          @Mut int field;

          void mutate() {
            field = 1;
            field++;
          }
        }
        """));
  }

  @Test
  void recordComponentsDoNotRequireExplicitFieldInitializationButRemainReadonly() {
    assertFixture(source(
        "Sample.java",
        """
        record Sample(double[] values, int count) {
          void write() {
            // BUG: Diagnostic contains: Readonly array level
            values[0] = 1.0;
          }
        }
        """));
  }

  @Test
  void recordComponentDimensionControlsConstructorAndAccessorMutability() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        record Sample(double @Mut [] values) {
          void writeInside() {
            values[0] = 1.0;
          }
        }

        class Test {
          void use(double[] readonly, double @Mut [] mutable) {
            // BUG: Diagnostic contains: mutable array parameter
            new Sample(readonly);

            var sample = new Sample(mutable);
            sample.values()[0] = 1.0;
          }
        }
        """));
  }

  @Test
  void declarationMutOnRecordComponentDoesNotPermitArrayElementWrites() {
    assertFixture(source(
        "Test.java",
        """
        import org.alveolo.scope.Mut;

        record Sample(@Mut double[] values) {
          void writeInside() {
            // BUG: Diagnostic contains: Readonly array level
            values[0] = 1.0;
          }
        }

        class Test {
          void use(double[] readonly) {
            new Sample(readonly);
          }
        }
        """));
  }

  private static void assertFixture(SourceFixture... sources) {
    assertFixture(AnalysisRequest.builder(), sources);
  }

  private static void assertFixture(
      AnalysisRequest.Builder builder, SourceFixture... sources) {
    var expected = expectedDiagnostics(sources);
    for (SourceFixture source : sources) {
      builder.addSource(new AnalysisSource(source.fileName(), source.source()));
    }

    var diagnostics = new JdtMutationAnalyzer().analyze(builder.build());
    assertEquals(expected.size(), diagnostics.size(), diagnostics.toString());

    var unmatched = new ArrayList<>(diagnostics);
    for (ExpectedDiagnostic expectedDiagnostic : expected) {
      int matchIndex = -1;
      for (int index = 0; index < unmatched.size(); index++) {
        if (matches(expectedDiagnostic, unmatched.get(index))) {
          matchIndex = index;
          break;
        }
      }

      if (matchIndex < 0)
        fail("Missing diagnostic " + expectedDiagnostic + " in " + diagnostics);

      unmatched.remove(matchIndex);
    }

    assertTrue(unmatched.isEmpty(), () -> "Unexpected diagnostics: " + unmatched);
  }

  private static boolean matches(ExpectedDiagnostic expected, AnalysisDiagnostic actual) {
    return actual.fileName().replace('\\', '/').equals(expected.fileName())
        && actual.line() == expected.line()
        && actual.message().contains(expected.messagePart());
  }

  private static List<ExpectedDiagnostic> expectedDiagnostics(SourceFixture... sources) {
    var expected = new ArrayList<ExpectedDiagnostic>();
    for (SourceFixture source : sources) {
      String[] lines = source.source().split("\\R", -1);
      for (int index = 0; index < lines.length; index++) {
        String line = lines[index];
        int marker = line.indexOf("// BUG: Diagnostic contains:");
        if (marker < 0)
          continue;

        expected.add(new ExpectedDiagnostic(
            source.fileName(),
            index + 2,
            line.substring(marker + "// BUG: Diagnostic contains:".length()).trim()));
      }
    }
    return expected;
  }

  private static SourceFixture source(String fileName, String source) {
    return new SourceFixture(fileName, source);
  }

  private record SourceFixture(String fileName, String source) {}

  private record ExpectedDiagnostic(String fileName, int line, String messagePart) {}
}
