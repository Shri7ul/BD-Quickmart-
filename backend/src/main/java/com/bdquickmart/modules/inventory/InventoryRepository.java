package com.bdquickmart.modules.inventory;

import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InventoryRepository extends JpaRepository<InventoryEntity, Long> {

    Optional<InventoryEntity> findByProductId(Long productId);

    /** Serialises stock mutations for the same product (SELECT ... FOR UPDATE). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from InventoryEntity i where i.productId = :productId")
    Optional<InventoryEntity> findByProductIdForUpdate(@Param("productId") Long productId);

    @Query("select i from InventoryEntity i where i.quantityOnHand <= i.reorderThreshold")
    List<InventoryEntity> findLowStock();

    /**
     * Dashboard count: same inclusive rule as {@link #findLowStock()}, but
     * excludes soft-deleted products so it matches the low-stock report.
     */
    @Query("select count(i) from InventoryEntity i where i.quantityOnHand <= i.reorderThreshold "
            + "and i.productId in (select p.id from ProductEntity p where p.deletedAt is null)")
    long countActiveLowStock();
}
