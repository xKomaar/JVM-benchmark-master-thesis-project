package thesisbench.reactive.checkout;

import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import thesisbench.domain.CartItemRecord;
import thesisbench.domain.CartRecord;
import thesisbench.domain.CustomerRecord;
import thesisbench.domain.OrderItemRecord;
import thesisbench.domain.OrderRecord;

@Repository
@Profile("dev")
class ReactiveCheckoutRepository {

    private final DatabaseClient databaseClient;

    ReactiveCheckoutRepository(DatabaseClient databaseClient) {
        this.databaseClient = databaseClient;
    }

    Mono<CustomerRecord> findCustomer(long customerId) {
        return databaseClient.sql("""
                        SELECT id, full_name, email, region, status
                        FROM customers
                        WHERE id = :customerId
                        """)
                .bind("customerId", customerId)
                .map((row, metadata) -> new CustomerRecord(
                        row.get("id", Long.class),
                        row.get("full_name", String.class),
                        row.get("email", String.class),
                        row.get("region", String.class),
                        row.get("status", String.class)
                ))
                .one();
    }

    Mono<CartRecord> findCart(long cartId) {
        return databaseClient.sql("""
                        SELECT id, customer_id, status
                        FROM carts
                        WHERE id = :cartId
                        """)
                .bind("cartId", cartId)
                .map((row, metadata) -> new CartRecord(
                        row.get("id", Long.class),
                        row.get("customer_id", Long.class),
                        row.get("status", String.class)
                ))
                .one();
    }

    Mono<List<CartItemRecord>> findCartItems(long cartId) {
        return databaseClient.sql("""
                        SELECT id, cart_id, product_id, quantity
                        FROM cart_items
                        WHERE cart_id = :cartId
                        ORDER BY id
                        """)
                .bind("cartId", cartId)
                .map((row, metadata) -> new CartItemRecord(
                        row.get("id", Long.class),
                        row.get("cart_id", Long.class),
                        row.get("product_id", String.class),
                        row.get("quantity", Integer.class)
                ))
                .all()
                .collectList();
    }

    Mono<Long> nextOrderId() {
        return databaseClient.sql("SELECT nextval('orders_id_seq') AS value")
                .map((row, metadata) -> row.get("value", Long.class))
                .one();
    }

    Mono<Void> insertOrder(OrderRecord order) {
        return databaseClient.sql("""
                        INSERT INTO orders (
                            id, customer_id, cart_id, currency, subtotal, shipping_cost, total_amount,
                            shipping_method, estimated_days, signature_hex, status
                        )
                        VALUES (
                            :id, :customerId, :cartId, :currency, :subtotal, :shippingCost, :totalAmount,
                            :shippingMethod, :estimatedDays, :signatureHex, :status
                        )
                        """)
                .bind("id", order.id())
                .bind("customerId", order.customerId())
                .bind("cartId", order.cartId())
                .bind("currency", order.currency())
                .bind("subtotal", order.subtotal())
                .bind("shippingCost", order.shippingCost())
                .bind("totalAmount", order.totalAmount())
                .bind("shippingMethod", order.shippingMethod())
                .bind("estimatedDays", order.estimatedDays())
                .bind("signatureHex", order.signatureHex())
                .bind("status", order.status())
                .fetch()
                .rowsUpdated()
                .then();
    }

    Mono<Void> insertOrderItems(List<OrderItemRecord> orderItems) {
        return Flux.fromIterable(orderItems)
                .concatMap(orderItem -> databaseClient.sql("""
                                INSERT INTO order_items (
                                    id, order_id, product_id, quantity, unit_price, line_total
                                )
                                VALUES (
                                    nextval('order_items_id_seq'),
                                    :orderId,
                                    :productId,
                                    :quantity,
                                    :unitPrice,
                                    :lineTotal
                                )
                                """)
                        .bind("orderId", orderItem.orderId())
                        .bind("productId", orderItem.productId())
                        .bind("quantity", orderItem.quantity())
                        .bind("unitPrice", orderItem.unitPrice())
                        .bind("lineTotal", orderItem.lineTotal())
                        .fetch()
                        .rowsUpdated())
                .then();
    }

    Mono<Boolean> markCartCheckedOutIfOpen(long cartId) {
        return databaseClient.sql("""
                        UPDATE carts
                        SET status = 'CHECKED_OUT',
                            updated_at = NOW()
                        WHERE id = :cartId
                          AND status = 'OPEN'
                        """)
                .bind("cartId", cartId)
                .fetch()
                .rowsUpdated()
                .map(rowsUpdated -> rowsUpdated == 1);
    }
}
