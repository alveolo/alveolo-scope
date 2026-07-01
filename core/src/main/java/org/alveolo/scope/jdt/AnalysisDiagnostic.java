package org.alveolo.scope.jdt;

/**
 * A host-neutral diagnostic produced by the JDT analyzer.
 */
public record AnalysisDiagnostic(
    String code,
    String message,
    String fileName,
    int startOffset,
    int length,
    int line,
    int column) {}
