package com.dosh.ecommerce.paymentservice.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Orders placed before the marketplace had no packages. At startup each one gets a single package from the store
 * (the shops' products are newer than these orders), at the step the order had reached, and its items are put in
 * it. Runs once per order: later startups find nothing to do.
 */
@Component
public class SubOrderBackfill {

    private static final Logger log = LoggerFactory.getLogger(SubOrderBackfill.class);

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public SubOrderBackfill(JdbcTemplate jdbc, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.tx = tx;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void fillIn() {
        Integer[] counts = tx.execute(status -> {
            int created = jdbc.update("""
                    insert into customer_sub_order (order_id, package_no, status, subtotal_cents, discount_cents, carrier,
                        tracking_number, created_at, accepted_at, packed_at, shipped_at, delivered_at, closed_at,
                        customer_emailed, seller_emailed, version)
                    select o.id, 1,
                        case o.fulfillment_status when 'PROCESSING' then 'ACCEPTED' when 'SHIPPED' then 'SHIPPED'
                            when 'DELIVERED' then 'DELIVERED' when 'CANCELLED' then 'CANCELLED' else 'NEW' end,
                        o.subtotal_cents, coalesce(o.discount_cents, 0), o.carrier, o.tracking_number, o.created_at,
                        case when o.fulfillment_status in ('PROCESSING', 'SHIPPED', 'DELIVERED') then o.updated_at end,
                        null, o.shipped_at, o.delivered_at,
                        case when o.fulfillment_status = 'CANCELLED' then coalesce(o.cancelled_at, o.updated_at) end,
                        '', '', 0
                    from customer_order o
                    where not exists (select 1 from customer_sub_order s where s.order_id = o.id)
                    """);
            int items = jdbc.update("""
                    update customer_order_item set sub_order_id = (
                        select s.id from customer_sub_order s
                        where s.order_id = customer_order_item.order_id and s.package_no = 1)
                    where sub_order_id is null
                    """);
            return new Integer[]{created, items};
        });
        if (counts != null && counts[0] + counts[1] > 0) {
            log.info("Gave {} older orders their package ({} items)", counts[0], counts[1]);
        }
    }
}
