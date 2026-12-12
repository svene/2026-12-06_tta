package org.acme.shop.cross.contract;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.parser.OpenAPIV3Parser;
import io.swagger.v3.parser.core.models.ParseOptions;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.regex.Pattern;

/**
 * One spec, as a module packs it ({@code META-INF/resources/openapi/<module>.yaml}): the parsed document, its
 * validator, and the exchanges the tests produced, as {@code <VERB> <path template> <status>}.
 */
public final class Contract {

    /** One per inbound HTTP module with a spec. */
    public static final List<Contract> ALL = List.of(new Contract("inbound-http-jsonapi"), new Contract("inbound-http-json-vm"));

    /** Exchanges that match no operation of any spec, or a status it does not document. */
    static final Set<String> UNDOCUMENTED = new ConcurrentSkipListSet<>();

    final String module;
    final String yaml;
    final OpenAPI spec;
    final OpenApiInteractionValidator validator;
    final Set<String> seen = new ConcurrentSkipListSet<>();
    private final Map<String, Pattern> templates = new java.util.LinkedHashMap<>();

    private Contract(String module) {
        this.module = module;
        String resource = "META-INF/resources/openapi/" + module + ".yaml";
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("no " + resource + " on the classpath");
            }
            this.yaml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        this.spec = new OpenAPIV3Parser().readContents(yaml, null, options).getOpenAPI();
        this.validator = OpenApiInteractionValidator.createForInlineApiSpecification(yaml).build();
        spec.getPaths().keySet().forEach(template -> templates.put(template,
            Pattern.compile(Pattern.quote(template).replaceAll("\\{[^}]+}", "\\\\E[^/]+\\\\Q"))));
    }

    /** The spec one of whose path templates matches the path, and that template. */
    static Optional<Map.Entry<Contract, String>> matching(String path) {
        for (Contract contract : ALL) {
            for (Map.Entry<String, Pattern> template : contract.templates.entrySet()) {
                if (template.getValue().matcher(path).matches()) {
                    return Optional.of(Map.entry(contract, template.getKey()));
                }
            }
        }
        return Optional.empty();
    }

    /** Every operation x every documented status of the spec. */
    Set<String> documented() {
        Set<String> documented = new TreeSet<>();
        spec.getPaths().forEach((template, item) -> item.readOperationsMap().forEach((verb, operation) ->
            operation.getResponses().keySet().forEach(status -> documented.add(exchange(verb.name(), template, status)))));
        return documented;
    }

    Optional<Operation> operation(String verb, String template) {
        PathItem item = spec.getPaths().get(template);
        return Optional.ofNullable(item.readOperationsMap().get(PathItem.HttpMethod.valueOf(verb)));
    }

    static String exchange(String verb, String template, Object status) {
        return verb + " " + template + " " + status;
    }
}
