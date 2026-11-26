package com.nexora.service;

import com.nexora.entity.SalesOrderItem;
import com.nexora.enums.ItemType;
import com.nexora.enums.SalesOrderStatus;
import com.nexora.repository.DispatchItemRepository;
import com.nexora.repository.SalesOrderItemRepository;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Finished-goods availability for sales.
 *
 * <p>Available = on-hand stock − open quantity reserved by other orders. An approved order reserves its open quantity
 * until it is dispatched. A submitted order reserves nothing, so it cannot block another order.
 */
@Service
public class StockAvailabilityService {

    /** Order statuses that hold stock. */
    static final List<SalesOrderStatus> RESERVING_STATUSES =
            List.of(SalesOrderStatus.APPROVED, SalesOrderStatus.INVOICED, SalesOrderStatus.PARTIALLY_DISPATCHED);

    private final InventoryService inventory;
    private final SalesOrderItemRepository orderItems;
    private final DispatchItemRepository dispatchItems;

    public StockAvailabilityService(InventoryService inventory,
                                    SalesOrderItemRepository orderItems,
                                    DispatchItemRepository dispatchItems) {
        this.inventory = inventory;
        this.orderItems = orderItems;
        this.dispatchItems = dispatchItems;
    }

    @Transactional(readOnly = true)
    public BigDecimal onHand(Long productId) {
        return inventory.currentBalance(ItemType.FINISHED_PRODUCT, productId);
    }

    /** Open quantity reserved by approved orders, leaving out the order with excludedOrderId when given. */
    @Transactional(readOnly = true)
    public BigDecimal reserved(Long productId, Long excludedOrderId) {
        BigDecimal total = BigDecimal.ZERO;
        for (SalesOrderItem line : orderItems.findLinesOfProductWithStatus(productId, RESERVING_STATUSES)) {
            if (excludedOrderId != null && line.getSalesOrder().getId().equals(excludedOrderId)) {
                continue;
            }
            total = total.add(openQuantity(line));
        }
        return total;
    }

    /** Stock that can still be promised. Never negative. */
    @Transactional(readOnly = true)
    public BigDecimal available(Long productId, Long excludedOrderId) {
        BigDecimal free = onHand(productId).subtract(reserved(productId, excludedOrderId));
        return free.signum() < 0 ? BigDecimal.ZERO : free;
    }

    /** Ordered quantity not yet dispatched on one line. Cancelled dispatches are not counted. */
    BigDecimal openQuantity(SalesOrderItem line) {
        return line.getQuantity().subtract(dispatchItems.sumDispatchedForLine(line.getId()));
    }
}
