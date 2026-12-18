package org.acme.shop.validation.processor;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.PackageElement;
import javax.lang.model.element.RecordComponentElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.tools.Diagnostic;
import java.io.IOException;
import java.io.Writer;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * PROTOTYPE (tta#59), throwaway. For each {@code @DomainValue} record {@code Xxx} it generates, in the record's
 * package:
 * <ul>
 *   <li>{@code ParsedXxx}: the sealed interface with {@code Invalid} and the static {@code parse(...)} methods;</li>
 *   <li>{@code XxxConstraints}: package-private, the constructor lookups and the calls to
 *       {@code ConstructorValidation.validateParameters}.</li>
 * </ul>
 * A processor cannot change the record itself, so the record keeps its compact constructor (one call) and its
 * {@code @TextForm} constructor (its {@code @Pattern}s are the record's own).
 */
@SupportedAnnotationTypes(DomainValueProcessor.DOMAIN_VALUE)
public final class DomainValueProcessor extends AbstractProcessor {

	static final String DOMAIN_VALUE = "org.acme.shop.cross.validation.DomainValue";
	private static final String TEXT_FORM = "org.acme.shop.cross.validation.TextForm";
	private static final String CONSTRUCTOR_VALIDATION = "org.acme.shop.cross.validation.ConstructorValidation";

	/** How a text argument becomes the component's type; a type missing here is a compile error. */
	private static final Map<String, String> FROM_TEXT = Map.of(
		"java.lang.String", "%s",
		"int", "Integer.parseInt(%s.trim())",
		"long", "Long.parseLong(%s.trim())"
	);

	@Override
	public SourceVersion getSupportedSourceVersion() {
		return SourceVersion.latestSupported();
	}

	@Override
	public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment round) {
		for (TypeElement annotation : annotations) {
			for (Element element : round.getElementsAnnotatedWith(annotation)) {
				if (element.getKind() != ElementKind.RECORD) {
					error(element, "@DomainValue goes on a record");
					continue;
				}
				generate((TypeElement) element);
			}
		}
		return true;
	}

	private void generate(TypeElement record) {
		List<? extends RecordComponentElement> components = record.getRecordComponents();
		ExecutableElement textForm = textForm(record, components);
		if (textForm == null && hasError) {
			return;
		}
		String pkg = ((PackageElement) record.getEnclosingElement()).getQualifiedName().toString();
		String name = record.getSimpleName().toString();
		write(pkg, "Parsed" + name, parsedInterface(pkg, name, components, textForm != null), record);
		write(pkg, name + "Constraints", constraints(pkg, name, components, textForm != null), record);
	}

	private boolean hasError;

	/** The {@code @TextForm} constructor, checked against the components; null if there is none or it is wrong. */
	private ExecutableElement textForm(TypeElement record, List<? extends RecordComponentElement> components) {
		hasError = false;
		List<ExecutableElement> marked = ElementFilter.constructorsIn(record.getEnclosedElements()).stream()
			.filter(c -> c.getAnnotationMirrors().stream()
				.anyMatch(m -> m.getAnnotationType().toString().equals(TEXT_FORM)))
			.toList();
		if (marked.isEmpty()) {
			return null;
		}
		hasError = true;
		if (marked.size() > 1) {
			error(marked.get(1), "only one @TextForm constructor per record");
			return null;
		}
		ExecutableElement constructor = marked.getFirst();
		List<? extends VariableElement> params = constructor.getParameters();
		if (params.size() != components.size()) {
			error(constructor, "@TextForm needs one String per component (" + components.size() + "), found " + params.size());
			return null;
		}
		for (int i = 0; i < params.size(); i++) {
			VariableElement param = params.get(i);
			RecordComponentElement component = components.get(i);
			if (!typeName(param.asType()).equals("java.lang.String")) {
				error(param, "@TextForm parameter '" + param.getSimpleName() + "' must be a String");
				return null;
			}
			if (!param.getSimpleName().contentEquals(component.getSimpleName())) {
				error(param, "@TextForm parameter " + i + " is '" + param.getSimpleName() + "', the component is '"
					+ component.getSimpleName() + "'");
				return null;
			}
			if (!FROM_TEXT.containsKey(typeName(component.asType()))) {
				error(component, "no text conversion for " + typeName(component.asType()) + "; supported: " + FROM_TEXT.keySet());
				return null;
			}
		}
		hasError = false;
		return constructor;
	}

	private String parsedInterface(String pkg, String name, List<? extends RecordComponentElement> components, boolean text) {
		String parsed = "Parsed" + name;
		String args = names(components);
		StringBuilder out = new StringBuilder();
		out.append("package ").append(pkg).append(";\n\n")
			.append("import jakarta.validation.ConstraintViolation;\n\n")
			.append("import java.util.Set;\n\n")
			.append("/**\n * GENERATED by validation-processor from {@link ").append(name).append("}: do not edit.\n")
			.append(" * The result of {@link #parse}: the {@link ").append(name).append("} itself, or {@link Invalid} with every violation.\n */\n")
			.append("@javax.annotation.processing.Generated(\"").append(getClass().getName()).append("\")\n")
			.append("public sealed interface ").append(parsed).append(" permits ").append(name).append(", ").append(parsed).append(".Invalid {\n\n")
			.append("    record Invalid(Set<ConstraintViolation<").append(name).append(">> violations) implements ").append(parsed).append(" {\n    }\n\n");
		if (text) {
			out.append("    /** For text input, e.g. a form field or a JSON string: the {@code @TextForm} constraints first, then those of the components. */\n")
				.append("    static ").append(parsed).append(" parse(").append(params(components, true)).append(") {\n")
				.append("        Set<ConstraintViolation<").append(name).append(">> violations = ").append(name).append("Constraints.validateText(").append(args).append(");\n")
				.append("        return violations.isEmpty()\n")
				.append("            ? parse(").append(converted(components)).append(")\n")
				.append("            : new Invalid(violations);\n")
				.append("    }\n\n");
		}
		out.append("    static ").append(parsed).append(" parse(").append(params(components, false)).append(") {\n")
			.append("        Set<ConstraintViolation<").append(name).append(">> violations = ").append(name).append("Constraints.validate(").append(args).append(");\n")
			.append("        return violations.isEmpty()\n")
			.append("            ? new ").append(name).append("(").append(args).append(")\n")
			.append("            : new Invalid(violations);\n")
			.append("    }\n}\n");
		return out.toString();
	}

	private String constraints(String pkg, String name, List<? extends RecordComponentElement> components, boolean text) {
		String types = components.stream().map(c -> erasure(c.asType()) + ".class").collect(Collectors.joining(", "));
		String textTypes = components.stream().map(c -> "String.class").collect(Collectors.joining(", "));
		String args = names(components);
		StringBuilder out = new StringBuilder();
		out.append("package ").append(pkg).append(";\n\n")
			.append("import jakarta.validation.ConstraintViolation;\n\n")
			.append("import java.lang.reflect.Constructor;\n")
			.append("import java.util.Set;\n\n")
			.append("import static ").append(CONSTRUCTOR_VALIDATION).append(".declaredConstructor;\n")
			.append("import static ").append(CONSTRUCTOR_VALIDATION).append(".validateParameters;\n\n")
			.append("/** GENERATED by validation-processor from {@link ").append(name).append("}: do not edit. */\n")
			.append("@javax.annotation.processing.Generated(\"").append(getClass().getName()).append("\")\n")
			.append("final class ").append(name).append("Constraints {\n\n")
			.append("    private static final Constructor<").append(name).append("> CANONICAL_CONSTRUCTOR = declaredConstructor(")
			.append(name).append(".class, ").append(types).append(");\n");
		if (text) {
			out.append("    private static final Constructor<").append(name).append("> TEXT_CONSTRUCTOR = declaredConstructor(")
				.append(name).append(".class, ").append(textTypes).append(");\n");
		}
		out.append("\n    private ").append(name).append("Constraints() {}\n\n")
			.append("    /** For the compact constructor: throws {@link IllegalArgumentException} on a violation. */\n")
			.append("    static void requireValid(").append(params(components, false)).append(") {\n")
			.append("        Set<ConstraintViolation<").append(name).append(">> violations = validate(").append(args).append(");\n")
			.append("        if (!violations.isEmpty()) {\n")
			.append("            throw new IllegalArgumentException(violations.iterator().next().getMessage());\n")
			.append("        }\n    }\n\n")
			.append("    static Set<ConstraintViolation<").append(name).append(">> validate(").append(params(components, false)).append(") {\n")
			.append("        return validateParameters(CANONICAL_CONSTRUCTOR, ").append(args).append(");\n    }\n");
		if (text) {
			out.append("\n    static Set<ConstraintViolation<").append(name).append(">> validateText(").append(params(components, true)).append(") {\n")
				.append("        return validateParameters(TEXT_CONSTRUCTOR, ").append(args).append(");\n    }\n");
		}
		return out.append("}\n").toString();
	}

	private static String names(List<? extends RecordComponentElement> components) {
		return components.stream().map(c -> c.getSimpleName().toString()).collect(Collectors.joining(", "));
	}

	private static String params(List<? extends RecordComponentElement> components, boolean text) {
		return components.stream()
			.map(c -> (text ? "String" : typeName(c.asType())) + " " + c.getSimpleName())
			.collect(Collectors.joining(", "));
	}

	private static String converted(List<? extends RecordComponentElement> components) {
		return IntStream.range(0, components.size())
			.mapToObj(i -> FROM_TEXT.get(typeName(components.get(i).asType())).formatted(components.get(i).getSimpleName()))
			.collect(Collectors.joining(", "));
	}

	private String erasure(TypeMirror type) {
		return typeName(processingEnv.getTypeUtils().erasure(type));
	}

	/**
	 * The type's name without its type-use annotations: {@code TypeMirror.toString()} gives
	 * {@code @jakarta.validation.constraints.NotBlank java.lang.String} for a constrained component.
	 */
	private static String typeName(TypeMirror type) {
		if (type.getKind().isPrimitive()) {
			return type.getKind().name().toLowerCase(java.util.Locale.ROOT);
		}
		if (type instanceof javax.lang.model.type.DeclaredType declared) {
			String raw = ((TypeElement) declared.asElement()).getQualifiedName().toString();
			if (declared.getTypeArguments().isEmpty()) {
				return raw;
			}
			return raw + declared.getTypeArguments().stream().map(DomainValueProcessor::typeName)
				.collect(Collectors.joining(", ", "<", ">"));
		}
		return type.toString();
	}

	private void write(String pkg, String simpleName, String source, TypeElement origin) {
		try (Writer writer = processingEnv.getFiler().createSourceFile(pkg + "." + simpleName, origin).openWriter()) {
			writer.write(source);
		} catch (IOException e) {
			error(origin, "cannot write " + simpleName + ": " + e.getMessage());
		}
	}

	private void error(Element element, String message) {
		processingEnv.getMessager().printMessage(Diagnostic.Kind.ERROR, message, element);
	}
}
