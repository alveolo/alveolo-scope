package org.alveolo.scope.jdt;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

final class ArrayApiLister {
  private ArrayApiLister() {}

  public static void main(String[] args) throws IOException {
    var outputDirectory = args.length == 0
        ? Path.of("target", "list-arrays")
        : Path.of(args[0]);

    var apisByModule = findPrimitiveArrayApis();
    Files.createDirectories(outputDirectory);
    clearExistingListings(outputDirectory);
    for (var moduleApis : apisByModule.entrySet()) {
      var lines = new ArrayList<String>();
      lines.add("# " + moduleApis.getKey());
      lines.add("");
      lines.addAll(moduleApis.getValue());
      Files.write(
          outputDirectory.resolve(moduleApis.getKey() + ".txt"),
          lines,
          StandardCharsets.UTF_8);
    }
  }

  private static void clearExistingListings(Path outputDirectory)
      throws IOException {
    try (var paths = Files.list(outputDirectory)) {
      for (var iterator = paths.iterator(); iterator.hasNext();) {
        var path = iterator.next();
        if (Files.isRegularFile(path)
            && path.getFileName().toString().endsWith(".txt")) {
          Files.delete(path);
        }
      }
    }
  }

  private static Map<String, TreeSet<String>> findPrimitiveArrayApis()
      throws IOException {
    var apisByModule = new TreeMap<String, TreeSet<String>>();
    FileSystem jrt = FileSystems.getFileSystem(URI.create("jrt:/"));

    try (var paths = Files.walk(jrt.getPath("/modules"))) {
      for (var iterator = paths.iterator(); iterator.hasNext();) {
        inspectClass(iterator.next(), apisByModule);
      }
    }
    return apisByModule;
  }

  private static void inspectClass(Path path,
      Map<String, TreeSet<String>> apisByModule) {
    var pathName = path.toString();
    if (!pathName.endsWith(".class") || pathName.contains("$")) return;

    var parts = pathName.split("/", 4);
    if (parts.length < 4) return;

    var moduleName = parts[2];
    var className = parts[3]
        .substring(0, parts[3].length() - ".class".length())
        .replace('/', '.');
    if (className.endsWith(".module-info")
        || className.endsWith(".package-info"))
      return;

    try {
      var type = Class.forName(className, false,
          ClassLoader.getPlatformClassLoader());
      if (!Modifier.isPublic(type.getModifiers())
          || !type.getModule().isExported(type.getPackageName()))
        return;

      for (var method : type.getMethods()) {
        if (isPublicPrimitiveArrayApi(method)) {
          addApi(apisByModule, moduleName, signature(type, method));
        }
      }
      for (var constructor : type.getConstructors()) {
        if (isPublicPrimitiveArrayApi(constructor)) {
          addApi(apisByModule, moduleName, signature(type, constructor));
        }
      }
    } catch (LinkageError
        | ClassNotFoundException
        | SecurityException ignored) {
      // Some platform classes require optional providers
      // or native peers to load.
    }
  }

  private static boolean isPublicPrimitiveArrayApi(Method method) {
    return Modifier.isPublic(method.getModifiers())
        && (isPrimitiveArray(method.getReturnType())
            || Arrays.stream(method.getParameterTypes())
                .anyMatch(ArrayApiLister::isPrimitiveArray));
  }

  private static boolean isPublicPrimitiveArrayApi(Constructor<?> constructor) {
    return Modifier.isPublic(constructor.getModifiers())
        && Arrays.stream(constructor.getParameterTypes())
            .anyMatch(ArrayApiLister::isPrimitiveArray);
  }

  private static void addApi(Map<String, TreeSet<String>> apisByModule,
      String moduleName, String api) {
    apisByModule.computeIfAbsent(moduleName, ignored -> new TreeSet<>())
        .add(api);
  }

  private static String signature(Class<?> declaringClass, Method method) {
    return declaringClass.getCanonicalName()
        + "."
        + method.getName()
        + "("
        + parameters(method.getParameterTypes())
        + ") -> "
        + typeName(method.getReturnType());
  }

  private static String signature(Class<?> declaringClass,
      Constructor<?> constructor) {
    return declaringClass.getCanonicalName()
        + ".<init>("
        + parameters(constructor.getParameterTypes())
        + ")";
  }

  private static String parameters(Class<?>[] parameterTypes) {
    return Arrays.stream(parameterTypes)
        .map(ArrayApiLister::typeName)
        .reduce((left, right) -> left + ", " + right)
        .orElse("");
  }

  private static boolean isPrimitiveArray(Class<?> type) {
    if (!type.isArray()) return false;
    while (type.isArray()) {
      type = type.componentType();
    }
    return type.isPrimitive();
  }

  private static String typeName(Class<?> type) {
    if (!type.isArray()) return type.getCanonicalName();

    var dimensions = 0;
    var component = type;
    while (component.isArray()) {
      dimensions++;
      component = component.componentType();
    }

    var name = component.getCanonicalName();
    return name + "[]".repeat(dimensions);
  }
}
