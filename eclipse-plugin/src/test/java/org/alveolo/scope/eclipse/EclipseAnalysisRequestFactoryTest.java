package org.alveolo.scope.eclipse;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.List;
import org.alveolo.scope.jdt.AnalysisHostConfig;
import org.eclipse.jdt.core.IClasspathAttribute;
import org.eclipse.jdt.core.IClasspathEntry;
import org.junit.jupiter.api.Test;

final class EclipseAnalysisRequestFactoryTest {
  @Test
  void includeTestsFalseSkipsJdtTestEntries() {
    var config = AnalysisHostConfig.builder()
        .includeTests(false)
        .build();

    assertFalse(EclipseAnalysisRequestFactory.includeEntry(testEntry(), config));
    assertTrue(EclipseAnalysisRequestFactory.includeEntry(mainEntry(), config));
  }

  @Test
  void includeTestsTrueKeepsJdtTestEntries() {
    var config = AnalysisHostConfig.builder()
        .includeTests(true)
        .build();

    assertTrue(EclipseAnalysisRequestFactory.includeEntry(testEntry(), config));
  }

  @Test
  void resolvedEmptyExclusionsDoNotExcludeGeneratedSources() {
    var config = AnalysisHostConfig.builder()
        .excludedPaths(List.of())
        .build();

    assertFalse(config.isExcluded(java.nio.file.Path.of(
        "target/generated-sources/annotations/example/Generated.java")));
  }

  private static IClasspathEntry mainEntry() {
    return entry();
  }

  private static IClasspathEntry testEntry() {
    return entry(attribute(IClasspathAttribute.TEST, "true"));
  }

  private static IClasspathEntry entry(IClasspathAttribute... attributes) {
    return (IClasspathEntry) Proxy.newProxyInstance(
        IClasspathEntry.class.getClassLoader(),
        new Class<?>[] { IClasspathEntry.class },
        (proxy, method, args) -> "getExtraAttributes".equals(method.getName())
            ? attributes
            : defaultValue(method.getReturnType()));
  }

  private static IClasspathAttribute attribute(String name, String value) {
    return (IClasspathAttribute) Proxy.newProxyInstance(
        IClasspathAttribute.class.getClassLoader(),
        new Class<?>[] { IClasspathAttribute.class },
        (proxy, method, args) -> switch (method.getName()) {
          case "getName" -> name;
          case "getValue" -> value;
          default -> defaultValue(method.getReturnType());
        });
  }

  private static Object defaultValue(Class<?> returnType) {
    if (returnType == boolean.class) return false;
    if (returnType == byte.class) return (byte) 0;
    if (returnType == short.class) return (short) 0;
    if (returnType == int.class) return 0;
    if (returnType == long.class) return 0L;
    if (returnType == float.class) return 0F;
    if (returnType == double.class) return 0D;
    if (returnType == char.class) return (char) 0;
    return null;
  }
}
