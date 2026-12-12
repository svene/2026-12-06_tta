package org.acme.shop.feature.order;

import org.acme.shop.cross.messaging.UnprocessableMessageException;
import org.acme.shop.cross.validation.FieldViolation;
import io.smallrye.reactive.messaging.annotations.Blocking;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.faulttolerance.Retry;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.jboss.logging.Logger;

import java.time.temporal.ChronoUnit;

/**
 * Inbound adapter of the order slice for topic "orders" (channel "orders-in"). Three outcomes:
 * <ul>
 *   <li>valid: {@link OrderHandler#receive}</li>
 *   <li>well-formed but invalid ({@link ParsedOrder.Invalid}): logged as ORDER_INVALID and skipped; a retry
 *       or the dead-letter topic would not make it valid</li>
 *   <li>unprocessable (tombstone here; undeserializable messages never arrive, SmallRye sends them to the
 *       dead-letter topic itself): {@link UnprocessableMessageException}, which skips the retries and goes to
 *       the dead-letter topic "orders-dlq"</li>
 * </ul>
 * Any other exception is treated as transient: retried, then dead-lettered.
 */
@ApplicationScoped
public class OrderMessageReceiver {

    private static final Logger LOG = Logger.getLogger(OrderMessageReceiver.class);

    @Inject
    OrderHandler orderHandler;

    @Incoming("orders-in")
    @Blocking
    @Retry(maxRetries = 3, delay = 1, delayUnit = ChronoUnit.SECONDS, abortOn = UnprocessableMessageException.class)
    public void receive(OrderMessage message) {
        LOG.infof("ORDER_RECEIVED %s", message == null ? "null payload (tombstone)" : message);
        rejectUnprocessable(message);
        switch (Order.parse(message.item(), message.quantity())) {
            case Order order -> orderHandler.receive(order);
            case ParsedOrder.Invalid invalid -> LOG.warnf("ORDER_INVALID %s: %s", message, FieldViolation.of(invalid.violations()).stream()
                .map(v -> v.field() + ": " + v.message()).toList());
        }
    }

    private static void rejectUnprocessable(OrderMessage message) {
        if (message == null) {
            throw new UnprocessableMessageException("null payload (tombstone)");
        }
    }
}
