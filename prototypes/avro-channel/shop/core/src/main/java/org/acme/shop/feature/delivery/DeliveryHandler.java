package org.acme.shop.feature.delivery;

import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * PROTOTYPE (Avro channel): a supplier announces a delivery; DeliveryNotificationReceiver in inbound-kafka reads it
 * from the Avro topic "deliveries" and calls {@link #receive}.
 */
@ApplicationScoped
public class DeliveryHandler {

    private static final Logger LOG = Logger.getLogger(DeliveryHandler.class);

    private final List<Delivery> received = new CopyOnWriteArrayList<>();

    public void receive(Delivery delivery) {
        LOG.infof("DELIVERY_PROCESSING productName=%s quantity=%d", delivery.productName(), delivery.quantity());
        received.add(delivery);
    }

    /** Every delivery received, oldest first. */
    public List<Delivery> received() {
        return List.copyOf(received);
    }
}
