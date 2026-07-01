# Alveolo Scope Plan

## Purpose

Build a Java mutability checker that lets projects expose arrays freely for
performance while making accidental mutation noisy in IDEs and build tooling.

The working mental model is:

```java
readonly final double[] input
```

for an unannotated array parameter, local, or field. Java has no such syntax, so
the checker supplies it as a build-time rule. Uninitialized fresh array
expressions are treated as writable at their allocated levels, but an explicitly
typed variable declaration does not inherit that permission unless its array
dimension is annotated.

## Non-Goals

- Do not attempt a full Java immutability type system.
- Do not infer arbitrary library side effects from bytecode in the first version.
- Do not require wrapping arrays in defensive view objects.
- Do not require Checker Framework-style annotated-library adoption before the
  checker is useful.

## Public Annotations

`@Mut`

Marks the source position that may be mutated. On a declaration it permits
rebinding the named local, parameter, or field. On an array dimension it permits
writes to that array level.

```java
void transform(double[] input, double @Mut [] output) {
    output[0] = input[0];
}

void scan(@Mut int index) {
    index++;
}

void resizeAndFill(@Mut double @Mut [] scratch) {
    scratch = new double[1];
    scratch[0] = 1.0;
}
```

## Artifact Split

Alveolo Scope is a host-neutral checker with JDT as the primary analyzer engine:

- `alveolo-scope-annotations` contains only source-level annotations such as
  `@Mut`.
- `alveolo-scope-core` contains the standalone JDT-based analyzer used
  by future Eclipse, IntelliJ, Maven, Gradle, and CLI integrations.
- `alveolo-scope-cli` contains a command-line runner for CI systems and build
  tools that want a post-checking pass without a native plugin.
- `alveolo-scope-maven-plugin` contains the Maven `alveolo-scope:check` goal.
- The root `alveolo-scope` artifact is a parent/aggregator POM.

## Default Semantics

- Array levels are readonly by default. Uninitialized fresh array expressions
  carry mutable permission for allocated levels, but explicitly typed variables
  only carry `@Mut` dimensions written in their declarations. `var` infers the
  initializer's internal array permissions.
- Local variables and parameters may be initialized once, including delayed
  initialization that javac still considers effectively final. They are
  non-reassignable after initialization by default.
- Fields are final-like by default. Declaration-position `@Mut` opts a field out
  of binding-write restrictions.
- A mutable array level may be passed to a readonly parameter.
- A readonly array level may not be passed to a mutable array parameter.
- Assigning to a variable with a `@Mut` array dimension requires the assigned
  expression to provide that mutable dimension.
- Mutation permission attaches to the variable or expression, not the object
  globally. This is intentionally reference-permission checking, not ownership
  checking.
- Method-returned arrays follow the method return type. Fresh arrays returned
  from a method do not make the method's return value mutable unless the return
  type says so.
- Record components follow the same placement rules. Their type-use `@Mut`
  applies to the canonical constructor parameter, backing field, and accessor
  return.

## First Checker Rules

### Direct Array Writes

Report an error when the written array level is not `@Mut`:

```java
input[i] = value;
input[i] += value;
input[i]++;
++input[i];
input[i][j] = value;
```

Nested writes check the array dimension being indexed.

### Binding Reassignment

Report an error when a local variable, parameter, or post-construction field is
reassigned without declaration-position `@Mut`:

```java
value = next;
value += delta;
value++;
++value;
```

Plain assignment to a local variable is allowed when javac still considers the
variable effectively final. This accepts delayed single-initialization patterns,
such as assigning inside a `try` whose `catch` returns before later reads.

The third section of a basic `for` loop is treated as an explicit mutation
site only for variables declared in that same loop initializer. Reassignment,
compound assignment, increment, and decrement there do not require `@Mut` for
those loop-owned variables. Predeclared locals, parameters, loop body mutations,
and enhanced-for variables stay non-reassignable without `@Mut`.

Fields follow final-like initialization. Unannotated fields must be assigned on
every normal initialization path and may only be assigned once during
construction or class initialization. Fields explicitly declared `final` are
left to javac's own definite-assignment and reassignment diagnostics.

### Calls To Project Methods

For methods and constructors compiled in checked source:

```java
void fill(double @Mut [] array) { ... }
void consume(double[] array) { ... }
```

Calls must respect the callee signature:

```java
fill(readonlyArray); // error
consume(mutArray);   // ok
```

The checker should validate method bodies against their signatures. If a method
writes to an unannotated array parameter, the fix is to add `@Mut` to that
array dimension or stop mutating it.

Records use the same method-boundary rule through their canonical constructor
and generated accessor return type.

### Varargs

Varargs are arrays. A writable varargs array uses `@Mut` on the ellipsis
dimension:

```java
void write(double @Mut ... values) { ... }
```

Passing an existing array to that parameter requires a mutable array argument.
Expanded calls such as `write(1.0, 2.0)` are accepted because the compiler
creates a fresh array.

### Built-In JDK Mutator Models

Do not start with bytecode analysis. Start with explicit method models:

- `java.util.Arrays.fill`: array argument is mutable.
- `java.util.Arrays.sort`: array argument is mutable.
- `java.util.Arrays.parallelSort`: array argument is mutable.
- `java.lang.System.arraycopy`: destination array argument is mutable.

Later models:

- `java.nio.*Buffer.wrap(array)` should be treated as an escape unless the
  resulting buffer is immediately made read-only.
- Stream factories such as `DoubleStream.of(array)` need a decision based on
  whether they copy, traverse, or retain.
- JNI/FFM calls should default to conservative escape/mutation behavior unless
  modeled explicitly.

## External Library Strategy

Use explicit model files before bytecode inference.

Proposed simple model format:

```text
java.util.Arrays#fill(*): mutableArg=0
java.lang.System#arraycopy(*): mutableArg=2
```

## JDT Analyzer Implementation Shape

Use a standalone analyzer first:

```java
new JdtMutationAnalyzer().analyze(request)
```

The analyzer should return host-neutral diagnostics with source offsets, line,
column, code, and message. IDE and build integrations should adapt those
diagnostics to their native marker or console formats.

Implement rules in this order:

1. direct array writes;
2. binding reassignment;
3. method and constructor boundaries;
4. varargs;
5. JDK mutator models;
6. field initialization;
7. records and `var`.

The JDT analyzer needs helpers for:

- parsing compilation units with JDT Core `ASTParser`;
- preserving array-level permissions from explicit type-use annotations,
  extra dimensions, fresh array expressions, and `var` inference;
- mapping diagnostics to stable source offsets;
- resolving bindings and project classpaths once method-boundary checks begin;

Current compiled integrations:

- CLI: `org.alveolo.scope.cli.AlveoloScopeCli`.
- Maven: `org.alveolo.scope:alveolo-scope-maven-plugin:check`.

Pending packaging integrations:

- Gradle native plugin.
- Eclipse plugin.
- IntelliJ plugin.

## Testing Plan

Use host-neutral fixture cases as the semantic authority. Run them against the
JDT analyzer.

The first JDT tests cover:

- readonly parameter array write;
- mutable parameter array write;
- readonly nested array write;
- independently mutable outer and inner array dimensions;
- fresh array mutability through `var` inference and direct array creation.

Each test should contain positive and negative examples. The first milestone is
compile-time diagnostics, not automatic fixes.

## Milestones

### M1: Skeleton

- Maven project builds on Java 25.
- `@Mut` annotation exists.

### M2: Direct Array Writes

- Report direct writes to readonly arrays.
- Accept writes through mutable array dimensions.
- Handle nested array accesses.

### M3: Method Boundary

- Enforce `@Mut` parameter requirements at call sites.
- Validate method bodies against their own parameter annotations.

### M4: JDK Models

- Model `Arrays.fill`, `Arrays.sort`, `Arrays.parallelSort`, and
  `System.arraycopy`.
- Add a project-local model-file option.

### M5: Binding Immutability

- Enforce non-reassignable locals and parameters.
- Enforce final-like field initialization and post-construction field writes.

## Open Design Questions

- Should array-returning methods be readonly by default, or should returning an
  internal array require an annotation such as `@ExposesMutable`?
- Should the checker provide auto-fixes for adding annotations, or only errors?
