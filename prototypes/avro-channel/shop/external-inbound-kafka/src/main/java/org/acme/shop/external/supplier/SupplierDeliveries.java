package org.acme.shop.external.supplier;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.apache.avro.Schema;
import org.apache.avro.generic.GenericData;
import org.apache.avro.generic.GenericRecord;
import org.eclipse.microprofile.reactive.messaging.Channel;
import org.eclipse.microprofile.reactive.messaging.Emitter;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.concurrent.CompletionStage;

/**
 * PROTOTYPE (Avro channel): External surrogate of a supplier. Sends a {@link GenericRecord} built from its own copy
 * of the schema (avro/DeliveryNotification.avsc, version 1), not a generated class: the generated class lives in
 * inbound-kafka, and a second one in the same JVM would be a duplicate class. The serializer auto-registers the
 * schema with the registry and puts its id in front of the payload.
 */
@ApplicationScoped
public class SupplierDeliveries {

    static final Schema SCHEMA = load("/avro/DeliveryNotification.avsc");

    @Inject
    @Channel("supplier-deliveries-out")
    Emitter<GenericRecord> emitter;

    public CompletionStage<Void> announce(String productName, int quantity) {
        GenericRecord notification = new GenericData.Record(SCHEMA);
        notification.put("productName", productName);
        notification.put("quantity", quantity);
        return emitter.send(notification);
    }

    private static Schema load(String resource) {
        try (InputStream in = SupplierDeliveries.class.getResourceAsStream(resource)) {
            return new Schema.Parser().parse(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
