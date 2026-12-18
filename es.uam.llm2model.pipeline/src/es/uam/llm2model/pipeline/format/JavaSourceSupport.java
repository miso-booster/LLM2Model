package es.uam.llm2model.pipeline.format;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;

/**
 * Shared source and compiler support for the Java representation format.
 */
public final class JavaSourceSupport {

    public static final String CLASS_NAME = "ModelGen";
    public static final String METHOD_NAME = "genModel";

    /**
     * Returns generated Java source without optional Markdown fencing.
     */
    public static String normalizeSource(String text) {
        if (text == null || text.isBlank()) {
            throw new RuntimeException("Generated Java source is empty");
        }

        String source = text.trim();
        if (source.startsWith("```")) {
            int firstLineEnd = source.indexOf('\n');
            int closingFence = source.lastIndexOf("```");

            if (firstLineEnd < 0 || closingFence <= firstLineEnd) {
                throw new RuntimeException("Generated Java source has an invalid code fence");
            }

            String fenceLanguage = source.substring(3, firstLineEnd).trim();
            if (!fenceLanguage.isEmpty() && !fenceLanguage.equalsIgnoreCase("java")) {
                throw new RuntimeException(
                        "Expected a Java code fence but found: " + fenceLanguage);
            }

            if (!source.substring(closingFence + 3).isBlank()) {
                throw new RuntimeException("Unexpected text after the Java code fence");
            }

            source = source.substring(firstLineEnd + 1, closingFence).trim();
        }

        if (source.contains("```")) {
            throw new RuntimeException("Unexpected Markdown code fence in Java source");
        }
        if (source.isBlank()) {
            throw new RuntimeException("Generated Java source is empty");
        }

        return source;
    }

    /**
     * Returns the current JDK compiler or fails with a purpose-specific message.
     */
    public static JavaCompiler requireCompiler(String purpose) {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new RuntimeException(
                    purpose + " requires a JDK; no system Java compiler is available");
        }
        return compiler;
    }

    /**
     * Returns modifiable compiler options for generated code.
     */
    public static List<String> compilerOptions() {
        List<String> options = new ArrayList<>();
        options.add("-proc:none");

        String classPath = System.getProperty("java.class.path");
        if (classPath != null && !classPath.isBlank()) {
            options.add("-classpath");
            options.add(classPath);
        }

        return options;
    }

    public static void throwIfCompilationErrors(
            String message,
            DiagnosticCollector<JavaFileObject> diagnostics) {

        if (diagnostics.getDiagnostics().stream()
                .noneMatch(diagnostic -> diagnostic.getKind() == Diagnostic.Kind.ERROR)) {
            return;
        }

        throw new RuntimeException(formatCompilationErrors(message, diagnostics));
    }

    public static String formatCompilationErrors(
            String message,
            DiagnosticCollector<JavaFileObject> diagnostics) {

        StringBuilder detail = new StringBuilder(message);
        diagnostics.getDiagnostics().stream()
                .filter(diagnostic -> diagnostic.getKind() == Diagnostic.Kind.ERROR)
                .forEach(error -> detail.append(System.lineSeparator())
                        .append("- line ")
                        .append(error.getLineNumber())
                        .append(":")
                        .append(error.getColumnNumber())
                        .append(" ")
                        .append(error.getMessage(Locale.ROOT)));
        return detail.toString();
    }
}
