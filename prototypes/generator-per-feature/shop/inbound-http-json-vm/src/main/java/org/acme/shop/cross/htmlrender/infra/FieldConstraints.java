package org.acme.shop.cross.htmlrender.infra;

import org.acme.shop.cross.validation.ConstructorValidation;
import jakarta.validation.metadata.ConstraintDescriptor;
import jakarta.validation.metadata.ConstructorDescriptor;
import jakarta.validation.metadata.ParameterDescriptor;

import java.lang.reflect.Array;
import java.lang.reflect.RecordComponent;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The Field constraints of a form: the Bean Validation constraints on a domain record's canonical constructor, as the
 * input attributes the browser checks before a request is sent. A form view model builds them once,
 * {@code FieldConstraints.of(Reservation.class)}, and its template spreads them with {@code attrs(...)}; the server
 * still checks everything through {@code parse()}.
 * <table>
 *   <caption>The mapping</caption>
 *   <tr><th>Constraint or type</th><th>Attributes</th></tr>
 *   <tr><td>integral type (int, long, Integer, Long)</td><td>type=number, inputmode=numeric, step=1</td></tr>
 *   <tr><td>LocalDate</td><td>type=date</td></tr>
 *   <tr><td>@NotNull, @NotBlank, @NotEmpty</td><td>required</td></tr>
 *   <tr><td>@Min, @Max</td><td>min, max</td></tr>
 *   <tr><td>@Positive, @PositiveOrZero on an integral type</td><td>min=1, min=0</td></tr>
 *   <tr><td>@Size</td><td>minlength, maxlength</td></tr>
 *   <tr><td>@Email</td><td>type=email</td></tr>
 *   <tr><td>@Pattern</td><td>pattern, only if the regex means the same in Java and the browser</td></tr>
 * </table>
 * Other constraints are checked on the server only, and so are those of a record's other constructors (the text
 * constructor that {@code parse(String, ...)} validates). Constraints are recognised by their annotation's name: an
 * inbound module declares none and imports none ({@code ValidationArchitectureTest}).
 */
public final class FieldConstraints {

	private static final String CONSTRAINTS = "jakarta.validation.constraints.";
	private static final Set<Class<?>> INTEGRAL = Set.of(int.class, long.class, Integer.class, Long.class);

	/**
	 * The regexes a browser reads as Java does: literals, the escapes \d \w \s and of syntax characters, simple
	 * character classes, groups that are not special ({@code (?...)}), alternation, greedy or lazy quantifiers, and
	 * ^ and $ only at the ends. Both anchor the whole value. Anything else (flags, \p{...}, possessive quantifiers,
	 * lookarounds, nested or intersected classes) stays on the server.
	 */
	private static final Pattern BROWSER_SAFE_REGEX;
	static {
		String atom = "(?:[A-Za-z0-9 _,@-]"
			+ "|\\\\[dwsDWS.+*?()\\[\\]{}|^$\\\\/]"
			+ "|\\[\\^?(?:[A-Za-z0-9_]-[A-Za-z0-9_]|[A-Za-z0-9_ ]|\\\\[dws.\\-])+\\]"
			+ "|[.|)]|\\((?!\\?))";
		String quantifier = "(?:[*+?]|\\{\\d+(?:,\\d*)?\\})\\??";
		BROWSER_SAFE_REGEX = Pattern.compile("\\^?(?:" + atom + "(?:" + quantifier + ")?)*\\$?");
	}

	private FieldConstraints() {}

	/** Per component name, in declaration order, its input attributes; every component is present, unmodifiable. */
	public static Map<String, Map<String, String>> of(Class<? extends Record> type) {
		RecordComponent[] components = type.getRecordComponents();
		Class<?>[] types = Arrays.stream(components).map(RecordComponent::getType).toArray(Class<?>[]::new);
		ConstructorDescriptor constructor = ConstructorValidation.describe(ConstructorValidation.declaredConstructor(type, types));
		List<ParameterDescriptor> parameters = constructor == null ? List.of() : constructor.getParameterDescriptors();

		Map<String, Map<String, String>> fields = new LinkedHashMap<>();
		for (int i = 0; i < components.length; i++) {
			boolean integral = INTEGRAL.contains(types[i]);
			Map<String, String> attributes = new LinkedHashMap<>();
			if (integral) {
				attributes.put("type", "number");
				attributes.put("inputmode", "numeric");
				attributes.put("step", "1");
			}
			if (types[i] == LocalDate.class) {
				attributes.put("type", "date");
			}
			if (i < parameters.size()) {
				parameters.get(i).getConstraintDescriptors().stream()
					.sorted(Comparator.comparing(FieldConstraints::nameOf))
					.forEach(constraint -> add(attributes, constraint, integral));
			}
			fields.put(components[i].getName(), Collections.unmodifiableMap(attributes));
		}
		return Collections.unmodifiableMap(fields);
	}

	private static void add(Map<String, String> attributes, ConstraintDescriptor<?> constraint, boolean integral) {
		Map<String, Object> values = constraint.getAttributes();
		switch (nameOf(constraint)) {
			case "NotNull", "NotBlank", "NotEmpty" -> attributes.put("required", "");
			case "Min" -> attributes.put("min", String.valueOf(values.get("value")));
			case "Max" -> attributes.put("max", String.valueOf(values.get("value")));
			case "Positive" -> { if (integral) attributes.put("min", "1"); }
			case "PositiveOrZero" -> { if (integral) attributes.put("min", "0"); }
			case "Size" -> {
				int min = (Integer) values.get("min");
				int max = (Integer) values.get("max");
				if (min > 0) attributes.put("minlength", String.valueOf(min));
				if (max < Integer.MAX_VALUE) attributes.put("maxlength", String.valueOf(max));
			}
			case "Email" -> attributes.put("type", "email");
			case "Pattern" -> {
				String regexp = (String) values.get("regexp");
				Object flags = values.get("flags");
				boolean noFlags = flags == null || Array.getLength(flags) == 0;
				if (noFlags && BROWSER_SAFE_REGEX.matcher(regexp).matches()) attributes.put("pattern", regexp);
			}
			default -> { }
		}
	}

	/** The simple name of a standard constraint (NotBlank, say); empty for any other. */
	private static String nameOf(ConstraintDescriptor<?> constraint) {
		String name = constraint.getAnnotation().annotationType().getName();
		return name.startsWith(CONSTRAINTS) ? name.substring(CONSTRAINTS.length()) : "";
	}
}
