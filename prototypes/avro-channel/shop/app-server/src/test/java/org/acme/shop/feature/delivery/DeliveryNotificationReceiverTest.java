package org.acme.shop.feature.delivery;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.shop.external.supplier.SupplierDeliveries;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;

/**
 * PROTOTYPE (Avro channel): the result table of docs/technologies/kafka/validation.md, "With a schema (Avro)", one
 * test per row (registry outage: DeliveryRegistryOutageTest). Well-formed Avro comes from the External surrogate
 * (GenericRecord + Apicurio serializer, schema v1); what no well-behaved producer sends comes from a raw byte
 * producer. Each bad case is followed by a valid delivery that must still arrive.
 */
@QuarkusTest
class DeliveryNotificationReceiverTest {

    static final String TOPIC = "deliveries";
    static final String DLQ = "deliveries-dlq";

    static KafkaProducer<String, byte[]> rawProducer;
    static String bootstrap;

    @Inject
    DeliveryHandler deliveryHandler;

    @Inject
    SupplierDeliveries supplier;

    @BeforeAll
    static void createProducer() {
        bootstrap = ConfigProvider.getConfig().getValue("kafka.bootstrap.servers", String.class);
        rawProducer = new KafkaProducer<>(Map.of(
            ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap,
            ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
            ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class));
    }

    @AfterAll
    static void closeProducer() {
        rawProducer.close();
    }

    @Test
    void valid_delivery_reaches_the_handler() throws Exception {
        supplier.announce("avro-bread", 3).toCompletableFuture().get();

        awaitReceived("avro-bread");
        assertThat(deliveryHandler.received()).extracting(Delivery::productName, Delivery::quantity)
            .contains(tuple("avro-bread", 3));
    }

    /** Schema-conforming, but quantity -5: the schema says "int", only parse() says "at least 1". */
    @Test
    void invalid_value_is_rejected_by_parse_and_skipped_not_dead_lettered() throws Exception {
        supplier.announce("avro-invalid", -5).toCompletableFuture().get();
        supplier.announce("avro-after-invalid", 1).toCompletableFuture().get();

        awaitReceived("avro-after-invalid");
        assertThat(deliveryHandler.received()).extracting(Delivery::productName).doesNotContain("avro-invalid");
        assertThat(readDlq(r -> true, 0)).extracting(r -> new String(r.value() == null ? new byte[0] : r.value(), StandardCharsets.UTF_8))
            .noneMatch(value -> value.contains("avro-invalid"));
    }

    /** The producer ignored the schema: no magic byte, no schema id. */
    @Test
    void plain_json_goes_to_dlq_and_channel_keeps_consuming() throws Exception {
        byte[] json = "{\"productName\": \"json-bread\", \"quantity\": 2}".getBytes(StandardCharsets.UTF_8);
        sendRaw(json);
        supplier.announce("avro-after-json", 1).toCompletableFuture().get();

        awaitReceived("avro-after-json");
        var dead = readDlq(r -> Arrays.equals(json, r.value()), 1);
        assertThat(header(dead.getFirst(), "dead-letter-topic")).isEqualTo(TOPIC);
        System.out.println("PROTO plain JSON dead-letter-reason: " + header(dead.getFirst(), "dead-letter-reason"));
        assertThat(header(dead.getFirst(), "dead-letter-reason")).isNotBlank();
    }

    /** Magic byte and a schema id the registry doesn't know (it answers 404). */
    @Test
    void unknown_schema_id_goes_to_dlq_and_channel_keeps_consuming() throws Exception {
        byte[] unknownId = ByteBuffer.allocate(1 + 4 + 3).put((byte) 0).putInt(987_654).put(new byte[] {2, 4, 6}).array();
        sendRaw(unknownId);
        supplier.announce("avro-after-unknown-id", 1).toCompletableFuture().get();

        awaitReceived("avro-after-unknown-id");
        var dead = readDlq(r -> Arrays.equals(unknownId, r.value()), 1);
        System.out.println("PROTO unknown id dead-letter-reason: " + header(dead.getFirst(), "dead-letter-reason"));
        assertThat(header(dead.getFirst(), "dead-letter-reason")).isNotBlank();
    }

    @Test
    void tombstone_goes_to_dlq_and_channel_keeps_consuming() throws Exception {
        sendRaw(null);
        supplier.announce("avro-after-tombstone", 1).toCompletableFuture().get();

        awaitReceived("avro-after-tombstone");
        var dead = readDlq(r -> "null payload (tombstone)".equals(header(r, "dead-letter-reason")), 1);
        assertThat(dead.getFirst().value()).isNull();
    }

    private static void sendRaw(byte[] value) throws Exception {
        rawProducer.send(new ProducerRecord<>(TOPIC, value)).get();
    }

    private void awaitReceived(String productName) {
        await().atMost(30, SECONDS).untilAsserted(() ->
            assertThat(deliveryHandler.received()).extracting(Delivery::productName).contains(productName));
    }

    private static List<ConsumerRecord<String, byte[]>> readDlq(Predicate<ConsumerRecord<String, byte[]>> matching, int expected) {
        try (var consumer = new KafkaConsumer<String, byte[]>(Map.of(
            ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap,
            ConsumerConfig.GROUP_ID_CONFIG, "dlq-reader-" + UUID.randomUUID(),
            ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
            ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class,
            ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class))) {
            consumer.subscribe(List.of(DLQ));
            var records = new ArrayList<ConsumerRecord<String, byte[]>>();
            long deadline = System.nanoTime() + Duration.ofSeconds(expected == 0 ? 3 : 30).toNanos();
            while (System.nanoTime() < deadline && (expected == 0 || records.size() < expected)) {
                consumer.poll(Duration.ofMillis(500)).forEach(r -> {
                    @SuppressWarnings({"unchecked", "rawtypes"})
                    ConsumerRecord<String, byte[]> record = (ConsumerRecord) r;
                    if (matching.test(record)) {
                        records.add(record);
                    }
                });
            }
            assertThat(records).hasSizeGreaterThanOrEqualTo(expected);
            return records;
        }
    }

    private static String header(ConsumerRecord<String, byte[]> record, String name) {
        Header header = record.headers().lastHeader(name);
        return header == null ? null : new String(header.value(), StandardCharsets.UTF_8);
    }
}
