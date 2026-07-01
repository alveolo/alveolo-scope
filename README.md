# Alveolo Scope

Alveolo Scope is a Java mutability checker for code that wants readonly array
references by default and explicit mutability where performance requires
exposing raw arrays.

The first checker target is deliberately narrow:

- unannotated array levels are readonly; uninitialized fresh array expressions
  may be used directly where a mutable array level is required;
- unannotated local variables and parameters may be initialized once, but are
  not reassignable afterward;
- unannotated fields follow final-like initialization rules;
- explicit Java `final` remains owned by javac, not duplicated by this checker;
- declaration-position `@Mut` marks a binding or field that may be reassigned;
- array-dimension `@Mut` marks that array level as writable.

See [PLAN.md](PLAN.md) for the implementation plan and rule semantics.

## Use From The CLI

Install or publish the Alveolo Scope reactor first:

```sh
mvn install
```

Then run the CLI over source files or source directories:

```sh
java -cp "alveolo-scope-cli.jar:alveolo-scope-core.jar:alveolo-scope-annotations.jar:<jdt-deps>" \
  org.alveolo.scope.cli.AlveoloScopeCli \
  --source-level 25 \
  --classpath target/classes \
  --source-path src/main/java \
  src/main/java
```

Diagnostics are printed as `file:line:column: error: message`; the process exits
with `1` when diagnostics are found.

## Use In A Maven Project

Install or publish the Alveolo Scope reactor first:

```sh
mvn install
```

Then add the annotation artifact to the project being checked. Use `provided`
for applications, or normal compile scope if `@Mut` appears in a published API.

```xml
<properties>
  <alveolo-scope.version>0.0.1-SNAPSHOT</alveolo-scope.version>
</properties>

<dependencies>
  <dependency>
    <groupId>org.alveolo.scope</groupId>
    <artifactId>alveolo-scope-annotations</artifactId>
    <version>${alveolo-scope.version}</version>
    <scope>provided</scope>
  </dependency>
</dependencies>

<build>
  <plugins>
    <plugin>
      <groupId>org.alveolo.scope</groupId>
      <artifactId>alveolo-scope-maven-plugin</artifactId>
      <version>${alveolo-scope.version}</version>
      <executions>
        <execution>
          <goals>
            <goal>check</goal>
          </goals>
        </execution>
      </executions>
      <configuration>
        <sourceLevel>25</sourceLevel>
      </configuration>
    </plugin>
  </plugins>
</build>
```

The Maven plugin runs as a post-checking pass.

By default, the Maven plugin skips Maven generated source roots under
`target/generated-sources` and `target/generated-test-sources`. Override
`excludedPaths` only when a project intentionally wants to check generated
sources or has additional generated-source locations.

Optional project-local mutator models can be added with:

```xml
<modelFiles>
  <modelFile>${project.basedir}/config/alveolo-scope.models</modelFile>
</modelFiles>
```

## Use In A Gradle Project

Install or publish the Alveolo Scope reactor first:

```sh
mvn install
```

Until the native Gradle plugin is added, invoke the CLI from a verification
task and wire it into `check`.

```kotlin
plugins {
  java
}

dependencies {
  compileOnly("org.alveolo.scope:alveolo-scope-annotations:0.0.1-SNAPSHOT")
}

val alveoloScope by configurations.creating

dependencies {
  alveoloScope("org.alveolo.scope:alveolo-scope-cli:0.0.1-SNAPSHOT")
}

tasks.register<JavaExec>("alveoloScopeCheck") {
  group = "verification"
  classpath = alveoloScope
  mainClass.set("org.alveolo.scope.cli.AlveoloScopeCli")
  args(
    "--source-level", "25",
    "--classpath", sourceSets.main.get().compileClasspath.asPath,
    "--source-path", "src/main/java",
    "src/main/java"
  )
}

tasks.check {
  dependsOn("alveoloScopeCheck")
}
```

Use `implementation` or `api` instead of `compileOnly` when `@Mut` is part of a
published API that downstream projects compile against.

For JPMS projects, the annotations jar declares the stable module name
`org.alveolo.scope.annotations`, so module descriptors can use:

```java
requires static org.alveolo.scope.annotations;
```

## Mutation Syntax

Use declaration-position `@Mut` when the variable binding itself is
intentionally reassigned:

```java
void scan(@Mut int index) {
  index++;
}
```

Use array-dimension `@Mut` when an array level may be written:

```java
void transform(double[] input, double @Mut [] output) {
  output[0] = input[0];
}
```

Use both positions when both permissions are intended:

```java
void resizeAndFill(@Mut double @Mut [] scratch) {
  scratch = new double[1];
  scratch[0] = 1.0;
}
```

For multidimensional arrays, the annotation belongs to the array level that may
be written:

```java
void replaceRows(double @Mut [] [] matrix) {
  matrix[0] = new double[128];
}

void writeCells(double[] @Mut [] matrix) {
  matrix[0][0] = 1.0;
}
```

Uninitialized fresh array expressions may be written directly or used where a
mutable array level is required. Explicit declarations do not inherit that
permission unless the array dimension is annotated; `var` may infer it:

```java
double[] input = new double[128];
input[0] = 1.0; // rejected

double @Mut [] output = new double[128];
output[0] = 1.0;

var scratch = new double[128];
scratch[0] = 1.0;

fill(new double[128]);
fill(new double[] {1.0, 2.0}); // rejected
```

Arrays returned from methods follow the return type:

```java
double[] readonlyArray();
double @Mut [] writableArray();
```

Varargs are arrays. Put `@Mut` on the ellipsis dimension when the method writes
the varargs array:

```java
void write(double @Mut ... values) {
  values[0] = 1.0;
}
```

Record components follow the same placement rules. The component type controls
the canonical constructor, backing field, and accessor return:

```java
record Samples(double @Mut [] values) {}
```

## Model Files

Project-local model files use one mutator per line:

```text
com.example.NativeArrays#fill(*): mutableArg=0
com.example.NativeArrays#copy(*): mutableArg=2
```

Argument indexes are zero-based. Built-in models already cover
`Arrays.fill`, `Arrays.sort`, `Arrays.parallelSort`, and `System.arraycopy`.

## Build

```sh
mvn clean test
```

The initial project targets Java 25 to match the surrounding Alveolo workspace.

## Release

Releases are published to Maven Central through the manual GitHub Actions
`Release` workflow. See [docs/release.md](docs/release.md) for the Central
Portal namespace, token, GPG signing, dry-run, and publish steps.
