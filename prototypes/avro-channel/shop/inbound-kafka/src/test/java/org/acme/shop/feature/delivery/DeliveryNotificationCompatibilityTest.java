package org.acme.shop.feature.delivery;

import org.apache.avro.Schema;
import org.apache.avro.SchemaCompatibility;
import org.apache.avro.SchemaCompatibility.SchemaCompatibilityType;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PROTOTYPE (Avro channel): the offline compatibility check, no registry needed. Every released version of the schema
 * is committed under src/test/resources/avro-history; the current one (the generated class's schema) must read
 * what each of them wrote (backward) and be readable by each (forward), so the producer and this consumer can
 * deploy in either order.
 */
class DeliveryNotificationCompatibilityTest {

    static final Schema CURRENT = DeliveryNotification.getClassSchema();

    @Test
    void current_schema_reads_what_v1_wrote() throws IOException {
        assertThat(compatibility(CURRENT, history("DeliveryNotification-v1.avsc")))
            .isEqualTo(SchemaCompatibilityType.COMPATIBLE);
    }

    @Test
    void v1_reads_what_the_current_schema_writes() throws IOException {
        assertThat(compatibility(history("DeliveryNotification-v1.avsc"), CURRENT))
            .isEqualTo(SchemaCompatibilityType.COMPATIBLE);
    }

    /** The check bites: a new field without a default can't be filled from v1 data. */
    @Test
    void a_new_field_without_default_is_incompatible() throws IOException {
        var fields = new ArrayList<Schema.Field>();
        CURRENT.getFields().forEach(field -> fields.add(new Schema.Field(field, field.schema())));
        fields.add(new Schema.Field("supplierId", Schema.create(Schema.Type.STRING)));
        Schema broken = Schema.createRecord(CURRENT.getName(), null, CURRENT.getNamespace(), false, fields);
        assertThat(broken.getField("supplierId")).isNotNull();

        var result = SchemaCompatibility.checkReaderWriterCompatibility(broken, history("DeliveryNotification-v1.avsc"));
        assertThat(result.getType()).isEqualTo(SchemaCompatibilityType.INCOMPATIBLE);
        System.out.println("PROTO incompatible: " + result.getResult().getIncompatibilities());
    }

    private static SchemaCompatibilityType compatibility(Schema reader, Schema writer) {
        return SchemaCompatibility.checkReaderWriterCompatibility(reader, writer).getType();
    }

    private static Schema history(String file) throws IOException {
        try (InputStream in = DeliveryNotificationCompatibilityTest.class.getResourceAsStream("/avro-history/" + file)) {
            return new Schema.Parser().parse(in);
        }
    }
}
