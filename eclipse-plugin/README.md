# Alveolo Scope Eclipse Plugin

The Eclipse integration is project opt-in. Add the Alveolo Scope nature and
builder to a Java project to enable build markers and editor reconcile markers.

```xml
<buildSpec>
  <buildCommand>
    <name>org.eclipse.jdt.core.javabuilder</name>
    <arguments>
    </arguments>
  </buildCommand>
  <buildCommand>
    <name>org.alveolo.scope.eclipse.builder</name>
    <arguments>
    </arguments>
  </buildCommand>
</buildSpec>
<natures>
  <nature>org.alveolo.scope.eclipse.nature</nature>
  <nature>org.eclipse.jdt.core.javanature</nature>
</natures>
```

The builder should run after the JDT builder. The nature implementation also
installs the builder after the JDT builder when the nature is added through
Eclipse APIs.

For Maven projects, `Maven -> Update Project...` also adds the nature when the
project has an active execution of `org.alveolo.scope:alveolo-scope-maven-plugin`
goal `check`.

## Configuration

The Eclipse builder and editor reconcile participant read project-scoped Eclipse
preferences from `.settings/org.alveolo.scope.eclipse.prefs`. The supported
keys are:

```properties
includeTests=true
sourceLevel=25
excludedPaths=.*/some/generated/path(/.*)?
modelFiles=/absolute/models/file
```

`excludedPaths` and `modelFiles` are newline-separated lists. Missing
`excludedPaths` means no excluded paths. Missing `modelFiles` keeps the pure
Eclipse fallback of checking `alveolo-scope.models` and
`config/alveolo-scope.models` when present.

For Maven projects, m2e is responsible for writing those preferences. During
`Maven -> Update Project...`, the plugin reads the effective
`alveolo-scope-maven-plugin:check` configuration and stores the equivalent
Eclipse configuration. That includes Maven-owned defaults such as ignoring
`target/generated-sources` and `target/generated-test-sources`, unless the POM
overrides `excludedPaths`.

For pure Eclipse projects, no Maven or Gradle path policy is assumed. The
fallback configuration is neutral: include test source entries, use the JDT
compiler source level, use no excluded paths, and load local model files from
`alveolo-scope.models` or `config/alveolo-scope.models` when present.
