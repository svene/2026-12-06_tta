package org.acme.shop.cross.messaging;

import com.microsoft.kiota.ApiException;
import io.smallrye.common.annotation.Identifier;
import io.smallrye.mutiny.Uni;
import io.smallrye.reactive.messaging.kafka.DeserializationFailureHandler;
import jakarta.enterprise.context.ApplicationScoped;
import org.apache.kafka.common.header.Headers;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.time.Duration;

/**
 * PROTOTYPE: a registry outage is not the message's fault. Retry while the registry is unreachable (I/O error or 5xx);
 * if it stays down, throw so the channel stops without committing. Any other deserialization failure keeps the
 * default handling (failure headers, null value, then the failure strategy: DLQ).
 */
@ApplicationScoped
@Identifier(SchemaRegistryFailureHandler.IDENTIFIER)
public class SchemaRegistryFailureHandler implements DeserializationFailureHandler<Object> {

    public static final String IDENTIFIER = "schema-registry-failure-handler";

    @ConfigProperty(name = "schema-registry-failure-handler.retries", defaultValue = "3")
    int retries;

    @ConfigProperty(name = "schema-registry-failure-handler.backoff", defaultValue = "500ms")
    Duration backoff;

    @Override
    public Object decorateDeserialization(Uni<Object> deserialization, String topic, boolean isKey,
                                          String deserializer, byte[] data, Headers headers) {
        return deserialization
            .onFailure(SchemaRegistryFailureHandler::isRegistryUnavailable).retry().withBackOff(backoff).atMost(retries)
            .onFailure(failure -> !isRegistryUnavailable(failure)).recoverWithItem(failure -> {
                DeserializationFailureHandler.addFailureDetailsToHeaders(deserializer, topic, isKey, headers, data, failure);
                return null;
            })
            .await().indefinitely();
    }

    static boolean isRegistryUnavailable(Throwable failure) {
        for (Throwable t = failure; t != null; t = t.getCause()) {
            if (t instanceof IOException) {
                return true;
            }
            if (t instanceof ApiException api && api.getResponseStatusCode() >= 500) {
                return true;
            }
        }
        return false;
    }
}
