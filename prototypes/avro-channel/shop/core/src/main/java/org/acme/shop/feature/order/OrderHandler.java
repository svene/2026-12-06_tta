package org.acme.shop.feature.order;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A sample use case with a round trip through Kafka: a guest submits an order, the kitchen receives it. The two halves
 * only meet through the broker: {@link #submit} publishes through {@link OrderSPI} (to topic "orders"), and
 * OrderMessageReceiver in inbound-kafka consumes that topic and calls {@link #receive}. Its public methods are its
 * inbound port. Replace it with your own feature slice.
 */
@ApplicationScoped
public class OrderHandler {

    private static final Logger LOG = Logger.getLogger(OrderHandler.class);

    private final List<Order> received = new CopyOnWriteArrayList<>();

    @Inject
    OrderSPI orderSPI;

    @Inject
    Event<OrderReceived> orderReceived;

    /** Sends the order to the kitchen. Returns once it is handed over; it arrives later, at {@link #receive}. */
    public void submit(Order order) {
        LOG.infof("ORDER_SUBMITTED item=%s quantity=%d", order.item(), order.quantity());
        orderSPI.publish(order);
    }

    /** The kitchen's side: stores the order and fires {@link OrderReceived}. */
    public void receive(Order order) {
        LOG.infof("ORDER_PROCESSING item=%s quantity=%d", order.item(), order.quantity());
        received.add(order);
        orderReceived.fire(new OrderReceived(order));
    }

    /** Every order the kitchen received, oldest first. */
    public List<Order> received() {
        return List.copyOf(received);
    }
}
