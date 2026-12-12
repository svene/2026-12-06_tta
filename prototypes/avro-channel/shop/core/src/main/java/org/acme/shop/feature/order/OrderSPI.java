package org.acme.shop.feature.order;

/**
 * The order slice's outbound port: hands a submitted order to the kitchen. Implemented outside core, by
 * OrderPublishService in outbound-kafka, which publishes it to topic "orders".
 */
public interface OrderSPI {

    void publish(Order order);
}
