package es.uam.llm2model.pipeline.format.validator.impl;

import static es.uam.llm2model.pipeline.format.JavaSourceSupport.CLASS_NAME;
import static es.uam.llm2model.pipeline.format.JavaSourceSupport.METHOD_NAME;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

import javax.lang.model.element.Modifier;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;

import org.eclipse.emf.ecore.EPackage;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.JavacTask;

import es.uam.llm2model.pipeline.format.JavaSourceSupport;
import es.uam.llm2model.pipeline.format.validator.FormatValidator;

/**
 * Validates the Java source of a model generator: it must compile against the current classpath and
 * declare a default-package public class {@code ModelGen} with a public static method {@code genModel}
 * that takes an {@link EPackage} and returns an EMF {@code Resource}.
 * <p>
 * The code is compiled but not executed.
 */
public final class JavaFormatValidator implements FormatValidator {

    private static final String RESOURCE_SIMPLE_NAME = "Resource";
    private static final String RESOURCE_QUALIFIED_NAME =
            "org.eclipse.emf.ecore.resource.Resource";
    private static final String EPACKAGE_SIMPLE_NAME = "EPackage";
    private static final String EPACKAGE_QUALIFIED_NAME =
            "org.eclipse.emf.ecore.EPackage";

	@Override
	public void validate(String modelText, EPackage metamodel) {
		Objects.requireNonNull(metamodel, "metamodel must not be null");

        String source = JavaSourceSupport.normalizeSource(modelText);
        JavaCompiler compiler = JavaSourceSupport.requireCompiler("Java validation");

        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();

        try (StandardJavaFileManager fileManager = compiler.getStandardFileManager(
                diagnostics, Locale.ROOT, null)) {

            List<String> options = JavaSourceSupport.compilerOptions();
            JavaFileObject sourceFile = new SourceFile(source);
            JavacTask task = (JavacTask) compiler.getTask(
                    null,
                    fileManager,
                    diagnostics,
                    options,
                    null,
                    List.of(sourceFile));

            List<CompilationUnitTree> units = new ArrayList<>();
            for (CompilationUnitTree unit : task.parse()) {
                units.add(unit);
            }

            JavaSourceSupport.throwIfCompilationErrors(
                    "Java syntax validation failed", diagnostics);
            validateContract(units);

            // Resolve imports and type-check method bodies without generating or
            // loading bytecode.
            task.analyze();
            JavaSourceSupport.throwIfCompilationErrors(
                    "Java type validation failed", diagnostics);

        } catch (IOException e) {
            throw new RuntimeException("Error validating generated Java source", e);
		}
	}

	private void validateContract(List<CompilationUnitTree> units) {
        if (units.size() != 1) {
            throw new RuntimeException("Expected exactly one Java compilation unit");
        }

        CompilationUnitTree unit = units.get(0);
        if (unit.getPackageName() != null) {
            throw new RuntimeException("ModelGen must be declared in the default package");
        }

        List<ClassTree> classes = unit.getTypeDecls().stream()
                .filter(ClassTree.class::isInstance)
                .map(ClassTree.class::cast)
                .toList();

        if (classes.size() != 1 || unit.getTypeDecls().size() != 1) {
            throw new RuntimeException(
                    "Expected exactly one top-level class named " + CLASS_NAME);
        }

        ClassTree modelGen = classes.get(0);
        if (modelGen.getKind() != Tree.Kind.CLASS
                || !modelGen.getSimpleName().contentEquals(CLASS_NAME)) {
            throw new RuntimeException("Expected a class named " + CLASS_NAME);
        }

        Set<Modifier> classModifiers = modelGen.getModifiers().getFlags();
        if (!classModifiers.contains(Modifier.PUBLIC)) {
            throw new RuntimeException(CLASS_NAME + " must be public");
        }

        List<MethodTree> methods = modelGen.getMembers().stream()
                .filter(MethodTree.class::isInstance)
                .map(MethodTree.class::cast)
                .filter(method -> method.getName().contentEquals(METHOD_NAME))
                .toList();

        if (methods.size() != 1) {
            throw new RuntimeException(
                    CLASS_NAME + " must declare exactly one " + METHOD_NAME + " method");
        }

        MethodTree method = methods.get(0);
        Set<Modifier> methodModifiers = method.getModifiers().getFlags();

        if (!methodModifiers.contains(Modifier.PUBLIC)
                || !methodModifiers.contains(Modifier.STATIC)) {
            throw new RuntimeException(METHOD_NAME + " must be public and static");
        }

        if (method.getParameters().size() != 1
                || !isEPackageType(method.getParameters().get(0).getType())) {
            throw new RuntimeException(METHOD_NAME + " must accept exactly one EPackage parameter");
        }

        if (method.getReturnType() == null || !isResourceType(method.getReturnType())) {
            throw new RuntimeException(METHOD_NAME + " must return an EMF Resource");
        }

        if (method.getBody() == null) {
            throw new RuntimeException(METHOD_NAME + " must have a method body");
        }
	}

	private boolean isResourceType(Tree returnType) {
        String typeName = returnType.toString().replaceAll("\\s+", "");
        return typeName.equals(RESOURCE_SIMPLE_NAME)
                || typeName.equals(RESOURCE_QUALIFIED_NAME);
	}

	private boolean isEPackageType(Tree parameterType) {
        String typeName = parameterType.toString().replaceAll("\\s+", "");
        return typeName.equals(EPACKAGE_SIMPLE_NAME)
                || typeName.equals(EPACKAGE_QUALIFIED_NAME);
	}

	private static final class SourceFile extends SimpleJavaFileObject {

		private final String source;

		private SourceFile(String source) {
			super(URI.create("string:///" + JavaSourceSupport.CLASS_NAME
                    + Kind.SOURCE.extension), Kind.SOURCE);
			this.source = source;
		}

		@Override
		public CharSequence getCharContent(boolean ignoreEncodingErrors) {
			return source;
		}
	}
}
