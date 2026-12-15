package thesisbench.servlet.checkout;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import thesisbench.domain.OrderItemRecord;
import thesisbench.domain.OrderRecord;

@Service
@Profile("dev")
class CheckoutWriteService {

    private final CheckoutJdbcRepository repository;

    CheckoutWriteService(CheckoutJdbcRepository repository) {
        this.repository = repository;
    }

    @Transactional
    void persist(OrderRecord order, List<OrderItemRecord> orderItems, long cartId) {
        if (!repository.markCartCheckedOutIfOpen(cartId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cart is not OPEN");
        }

        repository.insertOrder(order);
        repository.insertOrderItems(orderItems);
    }
}
