package org.acme.shop.devsupport;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.ArchConfiguration;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaAnnotation;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaParameterizedType;
import com.tngtech.archunit.core.domain.JavaType;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Checks this project's Kafka conventions, explained in docs/kafka-messaging.md: every consumer dead-letters what it
 * cannot process, Dev Services provide the broker in dev and test, only outbound adapters send, and Kafka stays out
 * of core. Each test guards a rule whose breach would otherwise show only at runtime, often only in production.
 * <p>
 * Consumers are found in the bytecode (every {@code @Incoming} method), their configuration in
 * {@code app-server/src/main/resources/application.properties} and {@code application-<profile>.properties}.
 * Configuration from environment variables or YAML is not seen. The class scan is set up as in
 * {@code ArchitectureTest}: project JARs included, the module taken from the class file's location.
 * <p>
 * Runs with app-server as the working directory, as surefire and IDEs do for a Maven module.
 */
class KafkaConventionsTest {
	private static final String PKG_ROOT = "org.acme.shop";
	private static final String PKG_ROOT_PATH = "/" + PKG_ROOT.replace('.', '/') + "/";
	private static final Pattern ADAPTER_MODULE_PATH = Pattern.compile("/((?:inbound|outbound)-[^/]+)/");
	private static final Pattern CORE_MODULE_PATH = Pattern.compile("/core/(?:target/|[^/]+/core-)");
	/** A broker address without a profile or for dev or test, global or for one channel. */
	private static final Pattern BROKER_FOR_DEV_OR_TEST = Pattern.compile(
		"(%(dev|test)\\.)?(kafka|mp\\.messaging\\.(incoming|outgoing)\\.[^.]+)\\.bootstrap\\.servers");
	private static final Pattern PROFILED_FILE = Pattern.compile("application-([^.]+)\\.properties");

	private static final String INCOMING = "org.eclipse.microprofile.reactive.messaging.Incoming";
	private static final String INCOMINGS = "io.smallrye.reactive.messaging.annotations.Incomings";
	private static final String OUTGOING = "org.eclipse.microprofile.reactive.messaging.Outgoing";
	private static final String RETRY = "org.eclipse.microprofile.faulttolerance.Retry";
	private static final Set<String> BLOCKING = Set.of(
		"io.smallrye.reactive.messaging.annotations.Blocking", "io.smallrye.common.annotation.Blocking");
	private static final Set<String> EMITTERS = Set.of(
		"org.eclipse.microprofile.reactive.messaging.Emitter", "io.smallrye.reactive.messaging.MutinyEmitter");

	/** The project root: the parent of app-server. */
	private static final Path ROOT = Path.of("").toAbsolutePath().getParent();
	private static final Path RESOURCES = ROOT.resolve("app-server/src/main/resources");

	/** PROTOTYPE: External surrogates (<root>.external.*) stand in for other systems; no TTA rule applies to them. */
	private static final ImportOption EXCLUDE_EXTERNAL_SURROGATES =
		location -> !location.contains(PKG_ROOT_PATH + "external/");

	private static final ImportOption EXCLUDE_THIRD_PARTY_JARS =
		location -> !location.isJar() || location.contains(PKG_ROOT_PATH);

	private static final DescribedPredicate<JavaClass> RESIDE_IN_CORE = DescribedPredicate.describe(
		"reside in core",
		javaClass -> javaClass.getSource()
			.map(source -> CORE_MODULE_PATH.matcher(source.getUri().toString()).find())
			.orElse(false)
	);

	JavaClasses importedClasses;
	Properties config;

	@BeforeEach
	void beforeEach() throws IOException {
		ArchConfiguration.get().setProperty("import.dependencyResolutionProcess.maxIterationsForMemberTypes", "0");
		ArchConfiguration.get().setProperty("import.dependencyResolutionProcess.maxIterationsForAccessToTypes", "0");
		ArchConfiguration.get().setProperty("import.dependencyResolutionProcess.maxIterationsForSupertypes", "0");
		ArchConfiguration.get().setProperty("import.dependencyResolutionProcess.maxIterationsForEnclosingTypes", "0");
		ArchConfiguration.get().setProperty("import.dependencyResolutionProcess.maxIterationsForGenericSignatureTypes", "0");

		importedClasses = new ClassFileImporter(List.of(
			ImportOption.Predefined.DO_NOT_INCLUDE_TESTS,
			EXCLUDE_THIRD_PARTY_JARS,
			EXCLUDE_EXTERNAL_SURROGATES
		)).importPackages(PKG_ROOT);
		config = loadConfig();
	}

	/**
	 * A message the consumer cannot deserialize or process must go to a dead-letter topic: with the default
	 * failure strategy one bad message stops the channel for good, and a deserialization failure would never reach
	 * the Receiver at all.
	 */
	@Test
	void every_kafka_consumer_dead_letters_what_it_cannot_process() {
		List<String> problems = new ArrayList<>();
		for (String channel : kafkaConsumerChannels()) {
			String prefix = "mp.messaging.incoming." + channel + ".";
			if (!"false".equals(value("", prefix + "fail-on-deserialization-failure"))) {
				problems.add(prefix + "fail-on-deserialization-failure=false is missing");
			}
			if (!"dead-letter-queue".equals(value("", prefix + "failure-strategy"))) {
				problems.add(prefix + "failure-strategy=dead-letter-queue is missing");
			}
		}
		assertTrue(problems.isEmpty(), "Kafka consumers without a dead-letter topic, see \"Dead-letter topic\" in"
			+ " docs/kafka-messaging.md: " + problems);
	}

	/**
	 * The dead-letter topic is written with the channel's own value type, which the Kafka default serializer cannot
	 * write: without its own serializer the first dead-lettered message fails the channel instead.
	 */
	@Test
	void every_dead_letter_topic_has_a_value_serializer() {
		List<String> problems = new ArrayList<>();
		for (String channel : kafkaConsumerChannels()) {
			String prefix = "mp.messaging.incoming." + channel + ".";
			if ("dead-letter-queue".equals(value("", prefix + "failure-strategy"))
				&& value("", prefix + "dead-letter-queue.value.serializer") == null) {
				problems.add(prefix + "dead-letter-queue.value.serializer is missing");
			}
		}
		assertTrue(problems.isEmpty(), "dead-letter topics without a value serializer (copy the one of channel"
			+ " orders-in): " + problems);
	}

	/**
	 * A {@code @Retry} waits between attempts, which must not happen on the event loop that delivers the messages:
	 * {@code @Blocking} moves the method to a worker thread.
	 */
	@Test
	void retried_consumers_are_blocking() {
		List<String> problems = consumerMethods()
			.filter(method -> method.isAnnotatedWith(RETRY))
			.filter(method -> BLOCKING.stream().noneMatch(method::isAnnotatedWith))
			.map(JavaMethod::getFullName)
			.toList();
		assertTrue(problems.isEmpty(), "@Incoming methods with @Retry but without @Blocking (they would wait on the"
			+ " event loop): " + problems);
	}

	/**
	 * An unprocessable message (a tombstone, a broken structure) fails the same way on every attempt: the Receiver
	 * throws {@code UnprocessableMessageException}, and its {@code @Retry} must name it in {@code abortOn} so the
	 * message goes to the dead-letter topic at once instead of after every retry.
	 */
	@Test
	void retried_consumers_do_not_retry_unprocessable_messages() {
		List<String> problems = consumerMethods()
			.filter(method -> method.isAnnotatedWith(RETRY))
			.filter(method -> !abortsOnUnprocessable(method.getAnnotationOfType(RETRY)))
			.map(JavaMethod::getFullName)
			.toList();
		assertTrue(problems.isEmpty(), "@Incoming methods whose @Retry lacks abortOn = UnprocessableMessageException.class"
			+ " (see \"Validation\" in docs/kafka-messaging.md): " + problems);
	}

	private static boolean abortsOnUnprocessable(JavaAnnotation<?> retry) {
		return retry.get("abortOn")
			.map(value -> Stream.of((JavaClass[]) value).anyMatch(c -> c.getSimpleName().equals("UnprocessableMessageException")))
			.orElse(false);
	}

	/**
	 * A broker address for dev or test (also an unprofiled one, which applies to them) turns Dev Services off: dev
	 * mode and the tests would then need that broker instead of starting their own. Set it for production only, as
	 * {@code %prod.kafka.bootstrap.servers} or through the environment.
	 */
	@Test
	void dev_services_provide_the_broker_in_dev_and_test() {
		List<String> problems = config.stringPropertyNames().stream()
			.filter(key -> BROKER_FOR_DEV_OR_TEST.matcher(key).matches())
			.sorted()
			.toList();
		assertTrue(problems.isEmpty(), "broker addresses that apply to dev or test and turn off Dev Services (prefix"
			+ " them with %prod.): " + problems);
	}

	/**
	 * In dev and test a consumer joins after the app may already have sent: without {@code earliest} it starts at
	 * the end of the topic and misses those messages, which makes tests flaky.
	 */
	@Test
	void consumers_read_from_the_earliest_offset_in_dev_and_test() {
		List<String> problems = new ArrayList<>();
		for (String channel : kafkaConsumerChannels()) {
			for (String profile : List.of("dev", "test")) {
				String reset = Optional.ofNullable(value(profile, "mp.messaging.incoming." + channel + ".auto.offset.reset"))
					.orElse(value(profile, "kafka.auto.offset.reset"));
				if (!"earliest".equals(reset)) {
					problems.add("%" + profile + ".mp.messaging.incoming." + channel + ".auto.offset.reset=earliest");
				}
			}
		}
		assertTrue(problems.isEmpty(), "Kafka consumers that would miss messages sent before they joined; add: " + problems);
	}

	/**
	 * Production code sends through an {@code Emitter} in an outbound adapter, a {@code *Service} in an
	 * {@code outbound-*} module that implements an SPI from core. A plain {@code KafkaProducer} belongs in tests
	 * only (see "Emitter or KafkaProducer?" in docs/kafka-messaging.md).
	 */
	@Test
	void only_outbound_services_send_messages() {
		noClasses()
			.should().dependOnClassesThat().resideInAPackage("org.apache.kafka.clients.producer..")
			.because("production code sends with an Emitter, see \"Emitter or KafkaProducer?\" in docs/kafka-messaging.md")
			.check(importedClasses);

		List<String> problems = importedClasses.stream()
			.filter(javaClass -> javaClass.getDirectDependenciesFromSelf().stream()
				.anyMatch(dependency -> EMITTERS.contains(dependency.getTargetClass().getName())))
			.filter(javaClass -> !module(javaClass).startsWith("outbound-") || !javaClass.getSimpleName().endsWith("Service"))
			.map(JavaClass::getName)
			.toList();
		assertTrue(problems.isEmpty(), "Emitters outside a *Service in an outbound-* module (see \"Adding another"
			+ " message\" in docs/kafka-messaging.md): " + problems);
	}

	/** Core holds the use cases and knows nothing of messaging: the adapters translate between the two. */
	@Test
	void core_does_not_know_kafka() {
		noClasses().that(RESIDE_IN_CORE)
			.should().dependOnClassesThat().resideInAnyPackage(
				"org.apache.kafka..", "io.smallrye.reactive.messaging..", "org.eclipse.microprofile.reactive.messaging..",
				"io.quarkus.kafka..")
			.because("core reaches Kafka only through an SPI that an outbound adapter implements")
			.check(importedClasses);
	}

	/**
	 * Each adapter module owns the message types it reads or writes, as {@code OrderMessage} in inbound-kafka and
	 * the record nested in {@code OrderPublishService}: a type shared through core would put the wire format into
	 * the domain and couple the topic's two sides.
	 */
	@Test
	void message_types_belong_to_their_adapter_module() {
		List<String> problems = new ArrayList<>();
		consumerMethods().forEach(method -> method.getParameterTypes().forEach(type ->
			projectClasses(type).filter(c -> !module(c).equals(module(method.getOwner())))
				.forEach(c -> problems.add(method.getFullName() + " receives " + c.getName() + " from " + moduleName(c)))));
		importedClasses.stream().flatMap(javaClass -> javaClass.getFields().stream())
			.filter(field -> EMITTERS.contains(field.getRawType().getName()))
			.forEach(field -> projectClasses(field.getType())
				.filter(c -> !module(c).equals(module(field.getOwner())))
				.forEach(c -> problems.add(field.getFullName() + " sends " + c.getName() + " from " + moduleName(c))));
		assertTrue(problems.isEmpty(), "message types from another module; give the adapter its own (see \"What is"
			+ " generated\" in docs/kafka-messaging.md): " + problems);
	}

	@Test
	void kafka_messaging_guide_stays_linked() throws IOException {
		assertTrue(Files.isRegularFile(ROOT.resolve("docs/kafka-messaging.md")),
			"docs/kafka-messaging.md is missing: it explains this project's Kafka conventions; restore it");
		assertTrue(Files.readString(ROOT.resolve("README.md")).contains("(docs/kafka-messaging.md)"),
			"README.md no longer links docs/kafka-messaging.md; restore the link");
	}

	/** The {@code @Incoming} methods of production code. */
	private Stream<JavaMethod> consumerMethods() {
		return importedClasses.stream().flatMap(javaClass -> javaClass.getMethods().stream())
			.filter(method -> !incomingChannels(method).isEmpty());
	}

	/**
	 * The channels of {@code @Incoming} methods that come from a connector: a channel that an {@code @Outgoing}
	 * method feeds stays inside the app, and one with a connector other than smallrye-kafka is not Kafka.
	 */
	private Set<String> kafkaConsumerChannels() {
		Set<String> internal = new LinkedHashSet<>();
		importedClasses.stream().flatMap(javaClass -> javaClass.getMethods().stream())
			.filter(method -> method.isAnnotatedWith(OUTGOING))
			.forEach(method -> internal.add((String) method.getAnnotationOfType(OUTGOING).get("value").orElseThrow()));
		Set<String> channels = new LinkedHashSet<>();
		consumerMethods().forEach(method -> channels.addAll(incomingChannels(method)));
		channels.removeAll(internal);
		channels.removeIf(channel -> {
			String connector = value("", "mp.messaging.incoming." + channel + ".connector");
			return connector != null && !connector.equals("smallrye-kafka");
		});
		return channels;
	}

	private static List<String> incomingChannels(JavaMethod method) {
		List<String> channels = new ArrayList<>();
		for (JavaAnnotation<JavaMethod> annotation : method.getAnnotations()) {
			String type = annotation.getRawType().getName();
			if (type.equals(INCOMING)) {
				channels.add((String) annotation.get("value").orElseThrow());
			} else if (type.equals(INCOMINGS)) {
				for (Object nested : (Object[]) annotation.get("value").orElseThrow()) {
					channels.add((String) ((JavaAnnotation<?>) nested).get("value").orElseThrow());
				}
			}
		}
		return channels;
	}

	/** The project's own classes in a type, its type arguments included ({@code Emitter<OrderMessage>}). */
	private static Stream<JavaClass> projectClasses(JavaType type) {
		Stream<JavaClass> self = Stream.of(type.toErasure()).filter(c -> c.getPackageName().startsWith(PKG_ROOT));
		if (type instanceof JavaParameterizedType parameterized) {
			return Stream.concat(self, parameterized.getActualTypeArguments().stream().flatMap(KafkaConventionsTest::projectClasses));
		}
		return self;
	}

	/** The adapter module a class comes from, e.g. {@code inbound-kafka}; "" for core and app-server. */
	private static String module(JavaClass javaClass) {
		return javaClass.getSource().map(source -> {
			Matcher matcher = ADAPTER_MODULE_PATH.matcher(source.getUri().toString());
			return matcher.find() ? matcher.group(1) : "";
		}).orElse("");
	}

	private static String moduleName(JavaClass javaClass) {
		return module(javaClass).isEmpty() ? "core" : module(javaClass);
	}

	/** The value a key has in a profile ("" for none): the profiled key wins over the plain one, as in Quarkus. */
	private String value(String profile, String key) {
		String profiled = profile.isEmpty() ? null : config.getProperty("%" + profile + "." + key);
		return profiled != null ? profiled.trim() : Optional.ofNullable(config.getProperty(key)).map(String::trim).orElse(null);
	}

	/** application.properties, with every key of application-<profile>.properties as %profile.key. */
	private static Properties loadConfig() throws IOException {
		Properties all = new Properties();
		Path main = RESOURCES.resolve("application.properties");
		assertTrue(Files.isRegularFile(main), "no " + main + "; run from app-server");
		try (Reader reader = Files.newBufferedReader(main)) {
			all.load(reader);
		}
		try (Stream<Path> files = Files.list(RESOURCES)) {
			for (Path file : files.toList()) {
				Matcher matcher = PROFILED_FILE.matcher(file.getFileName().toString());
				if (matcher.matches()) {
					Properties profiled = new Properties();
					try (Reader reader = Files.newBufferedReader(file)) {
						profiled.load(reader);
					}
					profiled.stringPropertyNames().forEach(key -> all.setProperty("%" + matcher.group(1) + "." + key, profiled.getProperty(key)));
				}
			}
		}
		return all;
	}
}
