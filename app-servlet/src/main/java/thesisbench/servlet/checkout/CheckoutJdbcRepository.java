package thesisbench.servlet.checkout;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import thesisbench.domain.CartItemRecord;
import thesisbench.domain.CartRecord;
import thesisbench.domain.CustomerRecord;
import thesisbench.domain.OrderItemRecord;
import thesisbench.domain.OrderRecord;

@Repository
@Profile("dev")
class CheckoutJdbcRepository {

    private final JdbcClient jdbcClient;

    CheckoutJdbcRepository(DataSource dataSource) {
        this.jdbcClient = JdbcClient.create(dataSource);
    }

    Optional<CustomerRecord> findCustomer(long customerId) {
        return jdbcClient.sql("""
                        SELECT id, full_name, email, region, status
                        FROM customers
                        WHERE id = :customerId
                        """)
                .param("customerId", customerId)
                .query(this::mapCustomer)
                .optional();
    }

    Optional<CartRecord> findCart(long cartId) {
        return jdbcClient.sql("""
                        SELECT id, customer_id, status
                        FROM carts
                        WHERE id = :cartId
                        """)
                .param("cartId", cartId)
                .query(this::mapCart)
                .optional();
    }

    List<CartItemRecord> findCartItems(long cartId) {
        return jdbcClient.sql("""
                        SELECT id, cart_id, product_id, quantity
                        FROM cart_items
                        WHERE cart_id = :cartId
                        ORDER BY id
                        """)
                .param("cartId", cartId)
                .query(this::mapCartItem)
                .list();
    }

    long nextOrderId() {
        return jdbcClient.sql("SELECT nextval('orders_id_seq')")
                .query((resultSet, rowNum) -> resultSet.getLong(1))
                .single();
    }

    void insertOrder(OrderRecord order) {
        jdbcClient.sql("""
                        INSERT INTO orders (
                            id, customer_id, cart_id, currency, subtotal, shipping_cost, total_amount,
                            shipping_method, estimated_days, signature_hex, status
                        )
                        VALUES (
                            :id, :customerId, :cartId, :currency, :subtotal, :shippingCost, :totalAmount,
                            :shippingMethod, :estimatedDays, :signatureHex, :status
                        )
                        """)
                .param("id", order.id())
                .param("customerId", order.customerId())
                .param("cartId", order.cartId())
                .param("currency", order.currency())
                .param("subtotal", order.subtotal())
                .param("shippingCost", order.shippingCost())
                .param("totalAmount", order.totalAmount())
                .param("shippingMethod", order.shippingMethod())
                .param("estimatedDays", order.estimatedDays())
                .param("signatureHex", order.signatureHex())
                .param("status", order.status())
                .update();
    }

    void insertOrderItems(List<OrderItemRecord> orderItems) {
        for (OrderItemRecord orderItem : orderItems) {
            jdbcClient.sql("""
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
                    .param("orderId", orderItem.orderId())
                    .param("productId", orderItem.productId())
                    .param("quantity", orderItem.quantity())
                    .param("unitPrice", orderItem.unitPrice())
                    .param("lineTotal", orderItem.lineTotal())
                    .update();
        }
    }

    boolean markCartCheckedOutIfOpen(long cartId) {
        return jdbcClient.sql("""
                        UPDATE carts
                        SET status = 'CHECKED_OUT',
                            updated_at = NOW()
                        WHERE id = :cartId
                          AND status = 'OPEN'
                        """)
                .param("cartId", cartId)
                .update() == 1;
    }

    private CustomerRecord mapCustomer(ResultSet resultSet, int rowNum) throws SQLException {
        return new CustomerRecord(
                resultSet.getLong("id"),
                resultSet.getString("full_name"),
                resultSet.getString("email"),
                resultSet.getString("region"),
                resultSet.getString("status")
        );
    }

    private CartRecord mapCart(ResultSet resultSet, int rowNum) throws SQLException {
        return new CartRecord(
                resultSet.getLong("id"),
                resultSet.getLong("customer_id"),
                resultSet.getString("status")
        );
    }

    private CartItemRecord mapCartItem(ResultSet resultSet, int rowNum) throws SQLException {
        return new CartItemRecord(
                resultSet.getLong("id"),
                resultSet.getLong("cart_id"),
                resultSet.getString("product_id"),
                resultSet.getInt("quantity")
        );
    }
}
