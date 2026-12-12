package org.acme.shop.feature.delivery;

import io.apicurio.registry.serde.avro.AvroDatumProvider;
import io.apicurio.registry.serde.avro.AvroDeserializer;
import io.apicurio.registry.serde.avro.AvroKafkaDeserializer;
import org.apache.avro.Schema;
import org.apache.avro.io.DatumReader;
import org.apache.avro.io.DatumWriter;
import org.apache.avro.specific.SpecificData;
import org.apache.avro.specific.SpecificDatumReader;

import java.util.Map;

/**
 * PROTOTYPE: Apicurio's deserializer with the reader schema pinned to the generated class. The writer schema comes
 * from the registry (schema id in the message); Avro resolves writer to reader. Replaces
 * {@code apicurio.registry.use-specific-avro-reader=true}, which looks the class up by the writer schema's full name
 * through a class loader that, under Quarkus, does not see it ("Error getting schema [...]": every valid message went
 * to the DLQ).
 */
public class DeliveryNotificationDeserializer extends AvroKafkaDeserializer<DeliveryNotification> {

    private static final SpecificData SPECIFIC_DATA = new SpecificData(DeliveryNotification.class.getClassLoader());

    @Override
    public void configure(Map<String, ?> configs, boolean isKey) {
        super.configure(configs, isKey);
        ((AvroDeserializer<DeliveryNotification>) delegatedDeserializer).setAvroDatumProvider(new ReaderSchemaProvider());
    }

    private static final class ReaderSchemaProvider implements AvroDatumProvider<DeliveryNotification> {

        @Override
        public DatumReader<DeliveryNotification> createDatumReader(Schema writerSchema) {
            return new SpecificDatumReader<>(writerSchema, DeliveryNotification.getClassSchema(), SPECIFIC_DATA);
        }

        @Override
        public DatumWriter<DeliveryNotification> createDatumWriter(DeliveryNotification data, Schema schema) {
            throw new UnsupportedOperationException("deserializer only");
        }

        @Override
        public Schema toSchema(DeliveryNotification data) {
            return data.getSchema();
        }
    }
}
