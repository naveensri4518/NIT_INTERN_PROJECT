package com.nexora.service;

import com.nexora.entity.SalesOrder;
import com.nexora.entity.SalesOrderEvent;
import com.nexora.enums.SalesOrderEventType;
import com.nexora.util.SecurityUtils;
import java.time.Instant;
import org.springframework.stereotype.Component;

/** Adds an entry to an order's history. The entry is saved with the order, in the same transaction. */
@Component
public class SalesOrderEvents {

    private static final int MAX_DETAILS = 500;

    public void record(SalesOrder order, SalesOrderEventType type, String details) {
        SalesOrderEvent event = new SalesOrderEvent();
        event.setSalesOrder(order);
        event.setEventType(type);
        event.setActorUsername(SecurityUtils.currentUsername().orElse(CurrentUserService.SYSTEM_USERNAME));
        event.setOccurredAt(Instant.now());
        String text = details == null ? null : details.trim();
        event.setDetails(text != null && text.length() > MAX_DETAILS ? text.substring(0, MAX_DETAILS) : text);
        order.getEvents().add(event);
    }
}
