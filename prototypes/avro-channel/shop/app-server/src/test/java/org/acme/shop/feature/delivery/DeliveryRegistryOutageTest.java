package org.acme.shop.feature.delivery;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.shop.external.supplier.SupplierDeliveries;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PROTOTYPE: the consumer's registry is down (its URL points nowhere; the surrogate still reaches the Dev Services
 * registry). The message is not the problem, so it must not reach the DLQ and its offset must not be committed: the
 * failure handler retries, then throws, and the channel stops.
 */
@QuarkusTest
@TestProfile(DeliveryRegistryOutageTest.RegistryDown.class)
class DeliveryRegistryOutageTest {

    static final String GROUP = "deliveries-outage-test";

    public static class RegistryDown implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                "mp.messaging.incoming.deliveries-in.apicurio.registry.url", "http://localhost:1/apis/registry/v3",
                "mp.messaging.incoming.deliveries-in.group.id", GROUP,
                "schema-registry-failure-handler.retries", "2",
                "schema-registry-failure-handler.backoff", "50ms");
        }
    }

    @Inject
    DeliveryHandler deliveryHandler;

    @Inject
    SupplierDeliveries supplier;

    @Test
    void registry_outage_neither_dead_letters_nor_commits() throws Exception {
        supplier.announce("outage-bread", 4).toCompletableFuture().get();

        Thread.sleep(3_000);

        String bootstrap = ConfigProvider.getConfig().getValue("kafka.bootstrap.servers", String.class);
        assertThat(deliveryHandler.received()).isEmpty();
        assertThat(dlqValues(bootstrap)).noneMatch(value -> value.contains("outage-bread"));
        try (var admin = AdminClient.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap))) {
            var committed = admin.listConsumerGroupOffsets(GROUP).partitionsToOffsetAndMetadata().get();
            System.out.println("PROTO outage committed offsets: " + committed);
            assertThat(committed.values()).allSatisfy(offset -> assertThat(offset).isNull());
        }
    }

    private static List<String> dlqValues(String bootstrap) {
        try (var consumer = new KafkaConsumer<byte[], byte[]>(Map.of(
            ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap,
            ConsumerConfig.GROUP_ID_CONFIG, "dlq-reader-" + UUID.randomUUID(),
            ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
            ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class,
            ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class))) {
            consumer.subscribe(List.of("deliveries-dlq"));
            var values = new java.util.ArrayList<String>();
            long deadline = System.nanoTime() + Duration.ofSeconds(3).toNanos();
            while (System.nanoTime() < deadline) {
                consumer.poll(Duration.ofMillis(500)).forEach(r ->
                    values.add(r.value() == null ? "" : new String(r.value(), StandardCharsets.ISO_8859_1)));
            }
            return values;
        }
    }
}
