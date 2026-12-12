package org.acme.shop.cross.contract;

import org.acme.shop.cross.htmlrender.app.UiEventName;
import org.acme.shop.cross.problem.ProblemDetail;
import com.fasterxml.jackson.annotation.JsonAnyGetter;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Layer 2 of the Contract test: every record of this module's feature and cross slices against its schema in the
 * module's spec, both ways: the Envelopes and the view models they nest. Spec-driven: a new schema or record is checked
 * without a change here. OpenAPI 3.1 parses {@code additionalProperties: true} as a boolean schema, not a
 * {@code Boolean}; see {@link #allowsAdditionalProperties}. Beyond the JSON API's types: a {@code const} (an
 * Envelope's {@code route}) is a {@code String}, an object with an {@code additionalProperties} schema (the Field
 * constraints) a {@code Map}, and a string enum schema (the names of pushed events) has no record.
 */
class WireTypeStructureTest {

    private static final String MODULE = "inbound-http-json-vm";
    private static final String ROOT_PACKAGE = "org.acme.shop";
    private static final Path SPEC = Path.of("src/main/openapi/" + MODULE + ".yaml");
    private static final Path CLASSES = Path.of("target/classes");

    /** Wire types this module answers but another module compiles: the problem details of lib-http. */
    private static final List<Class<?>> SHARED_WIRE_TYPES = List.of(ProblemDetail.class);

    /** Records of the feature and cross slices that are not Wire types, by their joined name. */
    private static final Set<String> NOT_WIRE_TYPES = Set.of();

    private static final String REF_PREFIX = "#/components/schemas/";

    private final OpenAPI spec = parse();
    private final Map<String, Schema<?>> schemas = schemas(spec);
    private final Map<String, Class<?>> records = records();
    private final Set<String> read = readSchemas();

    @Test
    void everySchemaHasARecord() {
        Set<String> missing = new TreeSet<>();
        schemas.forEach((name, schema) -> {
            if (refOfAllOf(schema) == null && !isStringEnum(schema) && !records.containsKey(name)) {
                missing.add(name);
            }
        });
        assertThat(missing).as("schemas without a record of the same name in " + MODULE).isEmpty();
    }

    @Test
    void everyRecordHasASchema() {
        Set<String> missing = new TreeSet<>(records.keySet());
        missing.removeAll(schemas.keySet());
        missing.removeAll(NOT_WIRE_TYPES);
        assertThat(missing).as("records without a schema of the same name in " + MODULE + "'s spec").isEmpty();
    }

    /**
     * The Java constants of UiEventName against the spec's events: the {@code HX-Trigger} enums of the responses, both ways.
     */
    @Test
    void uiEventNameMatchesTheSpecsEvents() {
        Set<String> events = new TreeSet<>();
        spec.getPaths().values().forEach(path -> path.readOperations().forEach(operation ->
            operation.getResponses().values().forEach(response -> {
                var resolved = response.get$ref() == null ? response
                    : spec.getComponents().getResponses().get(response.get$ref().substring(response.get$ref().lastIndexOf('/') + 1));
                if (resolved.getHeaders() != null && resolved.getHeaders().get("HX-Trigger") != null) {
                    resolved.getHeaders().get("HX-Trigger").getSchema().getEnum().forEach(e -> events.add(String.valueOf(e)));
                }
            })));
        Set<String> constants = new TreeSet<>();
        for (UiEventName event : UiEventName.values()) {
            constants.add(event.name());
        }
        assertThat(constants).as("UiEventName against the HX-Trigger enums of " + MODULE + "'s spec")
            .isEqualTo(events);
    }

    @TestFactory
    Stream<DynamicTest> everyRecordMatchesItsSchema() {
        return schemas.entrySet().stream()
            .filter(entry -> records.containsKey(entry.getKey()))
            .map(entry -> DynamicTest.dynamicTest(entry.getKey(),
                () -> assertThat(mismatches(entry.getKey(), entry.getValue(), records.get(entry.getKey())))
                    .as("%s (%s) against its schema", entry.getKey(), read.contains(entry.getKey()) ? "read, so text" : "written, so typed")
                    .isEmpty()));
    }

    private List<String> mismatches(String name, Schema<?> schema, Class<?> record) {
        List<String> mismatches = new ArrayList<>();
        boolean isRead = read.contains(name);
        Map<String, Schema> properties = schema.getProperties() == null ? Map.of() : schema.getProperties();
        List<String> required = schema.getRequired() == null ? List.of() : schema.getRequired();
        Set<String> unmatched = new TreeSet<>(properties.keySet());
        for (RecordComponent component : record.getRecordComponents()) {
            if (component.getAccessor().isAnnotationPresent(JsonAnyGetter.class)) {
                if (!allowsAdditionalProperties(schema)) {
                    mismatches.add(component.getName() + ": @JsonAnyGetter needs additionalProperties: true");
                }
                continue;
            }
            Schema<?> property = properties.get(component.getName());
            if (property == null) {
                mismatches.add(component.getName() + ": not in the schema");
                continue;
            }
            unmatched.remove(component.getName());
            String expected = expectedType(property, isRead, required.contains(component.getName()));
            String actual = typeName(component.getGenericType());
            if (!expected.contains("|" + actual + "|")) {
                mismatches.add("%s: is %s, the schema allows %s".formatted(component.getName(), actual, expected.replaceAll("^\\||\\|$", "").replace("|", " or ")));
            }
            if (component.getType().isPrimitive() && !required.contains(component.getName())) {
                mismatches.add(component.getName() + ": is primitive, so the schema must list it as required");
            }
        }
        boolean hasAnyGetter = Stream.of(record.getRecordComponents()).anyMatch(c -> c.getAccessor().isAnnotationPresent(JsonAnyGetter.class));
        if (!hasAnyGetter) {
            unmatched.forEach(property -> mismatches.add(property + ": in the schema, not in the record"));
        }
        return mismatches;
    }

    /** {@code additionalProperties: true}; OpenAPI 3.1 parses it as a boolean schema. */
    private static boolean allowsAdditionalProperties(Schema<?> schema) {
        return switch (schema.getAdditionalProperties()) {
            case Boolean allowed -> allowed;
            case Schema<?> booleanSchema -> Boolean.TRUE.equals(booleanSchema.getBooleanSchemaValue());
            case null, default -> false;
        };
    }

    /** The Java types the property allows, as {@code |A|B|}. */
    private String expectedType(Schema<?> property, boolean isRead, boolean required) {
        String ref = property.get$ref() != null ? property.get$ref() : refOfAllOf(property);
        if (ref != null) {
            String target = ref.substring(REF_PREFIX.length());
            Schema<?> referenced = schemas.get(target);
            String base = referenced != null && refOfAllOf(referenced) != null ? refOfAllOf(referenced).substring(REF_PREFIX.length()) : target;
            return "|" + base + "|";
        }
        if (property.getConst() != null) {
            return "|String|";
        }
        if (property.getAdditionalProperties() instanceof Schema<?> values && values.getBooleanSchemaValue() == null) {
            return "|" + Stream.of(expectedType(values, isRead, true).split("\\|"))
                .filter(s -> !s.isEmpty())
                .map(value -> "Map<String, " + box(value) + ">")
                .reduce((a, b) -> a + "|" + b).orElseThrow() + "|";
        }
        boolean typed = "typed".equals(property.getFormat());
        String format = property.getFormat();
        return switch (type(property)) {
            case "string" -> "uri".equals(format) ? "|URI|" : "|String|";
            case "integer" -> isRead
                ? (typed ? "|Integer|" : "|String|")
                : ("int64".equals(format) ? (required ? "|long|Long|" : "|Long|") : (required ? "|int|Integer|" : "|Integer|"));
            case "number" -> isRead && !typed ? "|String|" : "|BigDecimal|";
            case "boolean" -> isRead
                ? (typed ? "|Boolean|" : "|String|")
                : (required ? "|boolean|Boolean|" : "|Boolean|");
            case "array" -> "|" + Stream.of(expectedType(property.getItems(), isRead, true).split("\\|"))
                .filter(s -> !s.isEmpty())
                .map(item -> "List<" + box(item) + ">")
                .reduce((a, b) -> a + "|" + b).orElseThrow() + "|";
            default -> "|Map<String, Object>|";
        };
    }

    /** A schema that names a set of strings, such as the events the server pushes: no record stands for it. */
    private static boolean isStringEnum(Schema<?> schema) {
        return "string".equals(type(schema)) && schema.getEnum() != null && !schema.getEnum().isEmpty();
    }

    private static String box(String type) {
        return switch (type) {
            case "int" -> "Integer";
            case "long" -> "Long";
            case "boolean" -> "Boolean";
            default -> type;
        };
    }

    private static String type(Schema<?> schema) {
        if (schema.getType() != null) {
            return schema.getType();
        }
        Set<String> types = schema.getTypes() == null ? Set.of() : new HashSet<>(schema.getTypes());
        types.remove("null");
        return types.size() == 1 ? types.iterator().next() : "object";
    }

    /** The name of a type as the expected types spell it: simple names, records by their joined name. */
    private static String typeName(Type type) {
        if (type instanceof ParameterizedType parameterized) {
            return typeName(parameterized.getRawType()) + "<"
                + Stream.of(parameterized.getActualTypeArguments()).map(WireTypeStructureTest::typeName).reduce((a, b) -> a + ", " + b).orElse("")
                + ">";
        }
        Class<?> type1 = (Class<?>) type;
        return type1.isRecord() ? joinedName(type1) : type1.getSimpleName();
    }

    /** A top-level record's simple name; a nested record's enclosing records' names and its own, joined. */
    private static String joinedName(Class<?> record) {
        return record.getEnclosingClass() == null ? record.getSimpleName() : joinedName(record.getEnclosingClass()) + record.getSimpleName();
    }

    /** The {@code $ref} of a schema that is an {@code allOf} starting with one, else null. */
    private static String refOfAllOf(Schema<?> schema) {
        return schema.getAllOf() != null && !schema.getAllOf().isEmpty() ? schema.getAllOf().getFirst().get$ref() : null;
    }

    /** The schemas reachable from a request body: their records are read, so text. */
    private Set<String> readSchemas() {
        Deque<Schema<?>> todo = new ArrayDeque<>();
        spec.getPaths().values().forEach(path -> path.readOperations().forEach(operation -> {
            if (operation.getRequestBody() != null && operation.getRequestBody().getContent() != null) {
                operation.getRequestBody().getContent().values().stream().map(MediaType::getSchema).filter(Objects::nonNull).forEach(todo::add);
            }
        }));
        Set<String> reached = new TreeSet<>();
        while (!todo.isEmpty()) {
            Schema<?> schema = todo.pop();
            if (schema.get$ref() != null) {
                String name = schema.get$ref().substring(REF_PREFIX.length());
                if (reached.add(name)) {
                    todo.add(schemas.get(name));
                }
                continue;
            }
            if (schema.getProperties() != null) {
                schema.getProperties().values().forEach(p -> todo.add((Schema<?>) p));
            }
            if (schema.getItems() != null) {
                todo.add(schema.getItems());
            }
            if (schema.getAllOf() != null) {
                schema.getAllOf().forEach(p -> todo.add((Schema<?>) p));
            }
        }
        return reached;
    }

    private static OpenAPI parse() {
        ParseOptions options = new ParseOptions();
        options.setResolve(false);
        SwaggerParseResult result = new OpenAPIV3Parser().readLocation(SPEC.toString(), null, options);
        assertThat(result.getMessages()).as("problems parsing " + SPEC).isEmpty();
        return result.getOpenAPI();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Map<String, Schema<?>> schemas(OpenAPI spec) {
        Map<String, Schema<?>> schemas = new LinkedHashMap<>();
        if (spec.getComponents() != null && spec.getComponents().getSchemas() != null) {
            spec.getComponents().getSchemas().forEach((name, schema) -> schemas.put(name, (Schema<?>) schema));
        }
        return schemas;
    }

    /**
     * The records of the feature and cross slices, compiled into this module, plus the {@link #SHARED_WIRE_TYPES} and
     * their nested records, by joined name.
     */
    private static Map<String, Class<?>> records() {
        Map<String, Class<?>> records = new LinkedHashMap<>();
        Deque<Class<?>> shared = new ArrayDeque<>(SHARED_WIRE_TYPES);
        while (!shared.isEmpty()) {
            Class<?> type = shared.pop();
            if (type.isRecord()) {
                records.put(joinedName(type), type);
            }
            shared.addAll(List.of(type.getDeclaredClasses()));
        }
        Path root = CLASSES.resolve(ROOT_PACKAGE.replace('.', '/'));
        for (String slice : List.of("feature", "cross")) {
            Path dir = root.resolve(slice);
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (Stream<Path> files = Files.walk(dir)) {
                for (Path file : files.filter(f -> f.toString().endsWith(".class")).toList()) {
                    String className = CLASSES.relativize(file).toString().replace('/', '.').replaceAll("\\.class$", "");
                    Class<?> type = Class.forName(className, false, WireTypeStructureTest.class.getClassLoader());
                    if (type.isRecord()) {
                        records.put(joinedName(type), type);
                    }
                }
            } catch (IOException | ClassNotFoundException e) {
                throw new IllegalStateException(e);
            }
        }
        return records;
    }
}
