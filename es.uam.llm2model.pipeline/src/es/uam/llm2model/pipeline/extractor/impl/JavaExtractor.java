package es.uam.llm2model.pipeline.extractor.impl;

import es.uam.llm2model.pipeline.MetamodelPackages;

import static es.uam.llm2model.pipeline.format.JavaSourceSupport.CLASS_NAME;
import static es.uam.llm2model.pipeline.format.JavaSourceSupport.METHOD_NAME;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;

import es.uam.llm2model.pipeline.extractor.Extractor;
import es.uam.llm2model.pipeline.format.JavaSourceSupport;
import es.uam.llm2model.pipeline.format.RepresentationFormat;

/**
 * Compiles and runs a Java model generator that uses the reflective EMF API.
 * <p>
 * The source declares a default-package {@code ModelGen} class with a
 * {@code public static Resource genModel(EPackage)} method, whose resource has one root object.
 * <p>
 * <strong>Security:</strong> the generated code runs in the current JVM, so it must only be used
 * with trusted output.
 */
public final class JavaExtractor implements Extractor {

    @Override
    public EObject extract(String text, EPackage metamodel) {
        if (metamodel == null) {
            throw new RuntimeException("metamodel must not be null");
        }

        String source = JavaSourceSupport.normalizeSource(text);
        Path compilationDirectory = null;

        try {
            compilationDirectory = Files.createTempDirectory("model2llm-java-");
            compile(source, compilationDirectory);
            return invokeGenerator(compilationDirectory, metamodel);
        } catch (IOException e) {
            throw new RuntimeException("Error compiling generated Java model", e);
        } finally {
            deleteRecursively(compilationDirectory);
        }
    }

    private void compile(String source, Path compilationDirectory) throws IOException {
        JavaCompiler compiler = JavaSourceSupport.requireCompiler("Java extraction");

        Path sourceFile = compilationDirectory.resolve(CLASS_NAME + ".java");
        Files.writeString(sourceFile, source, StandardCharsets.UTF_8);

        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager fileManager = compiler.getStandardFileManager(
                diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {

            List<String> options = JavaSourceSupport.compilerOptions();
            options.add("-d");
            options.add(compilationDirectory.toString());

            Iterable<? extends JavaFileObject> units =
                    fileManager.getJavaFileObjects(sourceFile.toFile());
            boolean success = Boolean.TRUE.equals(compiler.getTask(
                    null, fileManager, diagnostics, options, null, units).call());

            if (!success) {
                throw new RuntimeException(JavaSourceSupport.formatCompilationErrors(
                        "Generated Java compilation failed", diagnostics));
            }
        }
    }

    private EObject invokeGenerator(Path compilationDirectory, EPackage metamodel) {
        URL[] urls;
        try {
            urls = new URL[] { compilationDirectory.toUri().toURL() };
        } catch (IOException e) {
            throw new RuntimeException("Could not create the generated-code classpath", e);
        }

        try (URLClassLoader classLoader = new URLClassLoader(urls, getClass().getClassLoader())) {
            Class<?> generatorClass = Class.forName(CLASS_NAME, true, classLoader);
            Method method = generatorClass.getMethod(METHOD_NAME, EPackage.class);

            if (!Modifier.isStatic(method.getModifiers())) {
                throw new RuntimeException(METHOD_NAME + " must be static");
            }

            // the prompt only asks for an in-memory Resource: createResource returns null for any
            // URI without a factory, so its extension ("model.uml", "http://...") must not matter
            Resource.Factory.Registry.INSTANCE.getExtensionToFactoryMap()
                    .putIfAbsent(Resource.Factory.Registry.DEFAULT_EXTENSION, new XMIResourceFactoryImpl());

            // the generated code looks classes up in the root package: give it a view that also
            // finds the classes of the subpackages
            Object result = method.invoke(null, MetamodelPackages.flatView(metamodel));
            if (!(result instanceof Resource resource)) {
                throw new RuntimeException(METHOD_NAME + " did not return an EMF Resource");
            }

            if (resource.getContents().size() != 1) {
                throw new RuntimeException(
                        METHOD_NAME + " must return a Resource containing exactly one root EObject");
            }

            return resource.getContents().get(0);

        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            throw new RuntimeException("Generated " + METHOD_NAME + " method failed", cause);
        } catch (ReflectiveOperationException | IOException e) {
            throw new RuntimeException("Could not execute generated Java model", e);
        }
    }

    private void deleteRecursively(Path directory) {
        if (directory == null || !Files.exists(directory)) {
            return;
        }

        try (var paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    path.toFile().deleteOnExit();
                }
            });
        } catch (IOException ignored) {
            directory.toFile().deleteOnExit();
        }
    }

    @Override
    public RepresentationFormat getFormat() {
        return RepresentationFormat.JAVA;
    }
}
