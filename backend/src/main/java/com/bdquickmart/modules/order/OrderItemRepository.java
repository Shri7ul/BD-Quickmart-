package com.bdquickmart.modules.order;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderItemRepository extends JpaRepository<OrderItemEntity, Long> {
    List<OrderItemEntity> findByOrderId(Long orderId);

    /**
     * Products that appear together with {@code productId} in DELIVERED orders,
     * most frequent co-occurrence first. Step 2 recommendations (SQL only).
     */
    @Query("select oi.productId, count(oi) from OrderItemEntity oi, OrderEntity o "
            + "where oi.orderId = o.id and o.status = :delivered "
            + "and oi.productId <> :productId "
            + "and oi.orderId in (select oi2.orderId from OrderItemEntity oi2 "
            + "where oi2.productId = :productId) "
            + "group by oi.productId order by count(oi) desc, oi.productId asc")
    List<Object[]> findCoOccurringProductIds(@Param("productId") Long productId,
                                             @Param("delivered") OrderStatus delivered,
                                             Pageable pageable);

    /**
     * A customer's own DELIVERED items, most frequently purchased first
     * (sum of quantity). Never crosses customer boundaries.
     */
    @Query("select oi.productId, sum(oi.quantity) from OrderItemEntity oi, OrderEntity o "
            + "where oi.orderId = o.id and o.customerId = :customerId and o.status = :delivered "
            + "group by oi.productId order by sum(oi.quantity) desc, oi.productId asc")
    List<Object[]> findBuyAgainProductIds(@Param("customerId") Long customerId,
                                          @Param("delivered") OrderStatus delivered,
                                          Pageable pageable);

    /** Popular products across all DELIVERED orders since {@code since}. */
    @Query("select oi.productId, sum(oi.quantity) from OrderItemEntity oi, OrderEntity o "
            + "where oi.orderId = o.id and o.status = :delivered and o.createdAt >= :since "
            + "group by oi.productId order by sum(oi.quantity) desc, oi.productId asc")
    List<Object[]> findPopularProductIds(@Param("delivered") OrderStatus delivered,
                                         @Param("since") Instant since,
                                         Pageable pageable);
}
