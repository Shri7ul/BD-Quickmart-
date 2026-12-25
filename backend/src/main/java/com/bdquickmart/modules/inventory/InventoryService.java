package com.bdquickmart.modules.inventory;

import com.bdquickmart.common.exception.BadRequestException;
import com.bdquickmart.common.exception.BusinessException;
import com.bdquickmart.common.exception.ResourceNotFoundException;
import com.bdquickmart.common.api.ApiCode;
import com.bdquickmart.modules.catalog.ProductEntity;
import com.bdquickmart.modules.catalog.ProductRepository;
import com.bdquickmart.modules.inventory.dto.AdjustmentResponse;
import com.bdquickmart.modules.inventory.dto.InventoryResponse;
import com.bdquickmart.modules.inventory.dto.LowStockItemResponse;
import com.bdquickmart.modules.inventory.dto.LowStockResponse;
import com.bdquickmart.modules.inventory.dto.StockAdjustmentRequest;
import com.bdquickmart.modules.inventory.dto.StockUpdateRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Stock levels, adjustments and the immutable adjustment history. */
@Service
@Transactional(readOnly = true)
public class InventoryService {

    private final InventoryRepository inventoryRepository;
    private final InventoryAdjustmentRepository adjustmentRepository;
    private final ProductRepository productRepository;
    private final Clock clock;

    public InventoryService(InventoryRepository inventoryRepository,
                            InventoryAdjustmentRepository adjustmentRepository,
                            ProductRepository productRepository,
                            Clock clock) {
        this.inventoryRepository = inventoryRepository;
        this.adjustmentRepository = adjustmentRepository;
        this.productRepository = productRepository;
        this.clock = clock;
    }

    public List<InventoryResponse> list() {
        return inventoryRepository.findAll().stream().map(this::toResponse).toList();
    }

    public InventoryResponse getByProductPublicId(String productPublicId) {
        ProductEntity product = productRepository.findByPublicId(productPublicId)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "publicId", productPublicId));
        InventoryEntity inventory = inventoryRepository.findByProductId(product.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Inventory", "productId", productPublicId));
        return toResponse(inventory);
    }

    public List<AdjustmentResponse> history(String productPublicId) {
        ProductEntity product = productRepository.findByPublicId(productPublicId)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "publicId", productPublicId));
        return adjustmentRepository.findByProductIdOrderByCreatedAtDesc(product.getId())
                .stream().map(this::toResponse).toList();
    }

    @Transactional
    public InventoryResponse adjust(String productPublicId, StockAdjustmentRequest request) {
        ProductEntity product = productRepository.findByPublicId(productPublicId)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "publicId", productPublicId));
        Instant now = clock.instant();
        InventoryEntity inventory = inventoryRepository.findByProductIdForUpdate(product.getId())
                .orElseGet(() -> inventoryRepository.save(
                        new InventoryEntity(product.getId(), 0, 5, now)));
        int target = inventory.getQuantityOnHand() + request.delta();
        if (target < 0) {
            throw new BusinessException(ApiCode.CONFLICT, "Stock cannot become negative");
        }
        inventory.setQuantityOnHand(target, now);
        inventoryRepository.save(inventory);
        adjustmentRepository.save(new InventoryAdjustmentEntity(UUID.randomUUID().toString(),
                product.getId(), request.delta(), target, AdjustmentReason.ADMIN_ADJUSTMENT,
                request.reason(), now));
        return toResponse(inventory);
    }

    @Transactional
    public InventoryResponse setStock(String productPublicId, StockUpdateRequest request) {
        ProductEntity product = productRepository.findByPublicId(productPublicId)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "publicId", productPublicId));
        Instant now = clock.instant();
        InventoryEntity inventory = inventoryRepository.findByProductIdForUpdate(product.getId())
                .orElseGet(() -> inventoryRepository.save(
                        new InventoryEntity(product.getId(), 0, 5, now)));
        int delta = request.quantityOnHand() - inventory.getQuantityOnHand();
        inventory.setQuantityOnHand(request.quantityOnHand(), now);
        inventory.setReorderThreshold(request.reorderThreshold());
        inventoryRepository.save(inventory);
        adjustmentRepository.save(new InventoryAdjustmentEntity(UUID.randomUUID().toString(),
                product.getId(), delta, request.quantityOnHand(), AdjustmentReason.ADMIN_ADJUSTMENT,
                "Manual stock set", now));
        return toResponse(inventory);
    }

    /** Called inside the order transaction; lock prevents overselling. */
    public void deductForOrder(Long productId, int quantity, String orderPublicId, Instant now) {
        InventoryEntity inventory = inventoryRepository.findByProductIdForUpdate(productId)
                .orElseThrow(() -> new BusinessException(ApiCode.CONFLICT,
                        "Product has no inventory record"));
        if (inventory.getQuantityOnHand() < quantity) {
            throw new BusinessException(ApiCode.CONFLICT, "Insufficient stock for product");
        }
        inventory.setQuantityOnHand(inventory.getQuantityOnHand() - quantity, now);
        inventoryRepository.save(inventory);
        adjustmentRepository.save(new InventoryAdjustmentEntity(UUID.randomUUID().toString(),
                productId, -quantity, inventory.getQuantityOnHand(), AdjustmentReason.ORDER_PLACED,
                orderPublicId, now));
    }

    /** Restores stock when an order is cancelled before pickup. */
    public void restoreForCancellation(Long productId, int quantity, String orderPublicId, Instant now) {
        InventoryEntity inventory = inventoryRepository.findByProductIdForUpdate(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Inventory", "productId",
                        String.valueOf(productId)));
        inventory.setQuantityOnHand(inventory.getQuantityOnHand() + quantity, now);
        inventoryRepository.save(inventory);
        adjustmentRepository.save(new InventoryAdjustmentEntity(UUID.randomUUID().toString(),
                productId, quantity, inventory.getQuantityOnHand(), AdjustmentReason.ORDER_CANCELLED,
                orderPublicId, now));
    }

    /**
     * Low-stock report built from CURRENT persisted thresholds. Low stock is a
     * derived state (quantity <= threshold), never an appended alert row, so
     * alerts cannot be duplicated and replenishment above the threshold
     * resolves the state automatically.
     */
    public LowStockResponse listLowStock(String search, String status) {
        List<LowStockItemResponse> all = inventoryRepository.findLowStock().stream()
                .map(inventory -> productRepository.findById(inventory.getProductId())
                        .filter(product -> product.getDeletedAt() == null)
                        .map(product -> toLowStockResponse(inventory, product)))
                .filter(Optional::isPresent)
                .map(Optional::get)
                .toList();

        int lowCount = (int) all.stream()
                .filter(item -> LowStockItemResponse.STATUS_LOW.equals(item.status())).count();
        int outOfStockCount = (int) all.stream()
                .filter(item -> LowStockItemResponse.STATUS_OUT_OF_STOCK.equals(item.status())).count();

        String normalisedSearch = search == null || search.isBlank()
                ? null : search.trim().toLowerCase(Locale.ROOT);
        String wantedStatus = status == null || status.isBlank() || "ALL".equalsIgnoreCase(status)
                ? null : status.trim().toUpperCase(Locale.ROOT);
        if (wantedStatus != null
                && !LowStockItemResponse.STATUS_LOW.equals(wantedStatus)
                && !LowStockItemResponse.STATUS_OUT_OF_STOCK.equals(wantedStatus)) {
            throw new BadRequestException("status must be LOW, OUT_OF_STOCK or ALL");
        }

        List<LowStockItemResponse> items = all.stream()
                .filter(item -> normalisedSearch == null
                        || (item.productName() != null
                            && item.productName().toLowerCase(Locale.ROOT).contains(normalisedSearch))
                        || (item.sku() != null
                            && item.sku().toLowerCase(Locale.ROOT).contains(normalisedSearch)))
                .filter(item -> wantedStatus == null || wantedStatus.equals(item.status()))
                .sorted(Comparator
                        .comparingInt((LowStockItemResponse item) -> outOfStockRank(item.status()))
                        .thenComparingInt(LowStockItemResponse::quantityOnHand)
                        .thenComparing(item -> item.productName() == null ? "" : item.productName()))
                .toList();
        return new LowStockResponse(items, items.size(), lowCount, outOfStockCount);
    }

    /** Threshold-only update under the same pessimistic lock as stock writes. */
    @Transactional
    public InventoryResponse setThreshold(String productPublicId, int reorderThreshold) {
        if (reorderThreshold < 0) {
            throw new BadRequestException("reorderThreshold must be >= 0");
        }
        ProductEntity product = productRepository.findByPublicId(productPublicId)
                .filter(p -> p.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Product", "publicId", productPublicId));
        Instant now = clock.instant();
        InventoryEntity inventory = inventoryRepository.findByProductIdForUpdate(product.getId())
                .orElseGet(() -> inventoryRepository.save(
                        new InventoryEntity(product.getId(), 0, reorderThreshold, now)));
        inventory.setReorderThreshold(reorderThreshold);
        inventoryRepository.save(inventory);
        // A threshold change is not a stock mutation: no adjustment row is written.
        return toResponse(inventory);
    }

    /** Dashboard count, consistent with the report (excludes soft-deleted products). */
    public long countLowStock() {
        return inventoryRepository.countActiveLowStock();
    }

    private int outOfStockRank(String status) {
        return LowStockItemResponse.STATUS_OUT_OF_STOCK.equals(status) ? 0 : 1;
    }

    private LowStockItemResponse toLowStockResponse(InventoryEntity inventory,
                                                   ProductEntity product) {
        String status = inventory.getQuantityOnHand() == 0
                ? LowStockItemResponse.STATUS_OUT_OF_STOCK
                : LowStockItemResponse.STATUS_LOW;
        return new LowStockItemResponse(product.getPublicId(), product.getName(), product.getSku(),
                inventory.getQuantityOnHand(), inventory.getReorderThreshold(), status,
                product.isAvailable(), inventory.getUpdatedAt());
    }

    private InventoryResponse toResponse(InventoryEntity inventory) {
        ProductEntity product = productRepository.findById(inventory.getProductId()).orElse(null);
        return new InventoryResponse(
                product == null ? null : product.getPublicId(),
                product == null ? null : product.getName(),
                product == null ? null : product.getSku(),
                inventory.getQuantityOnHand(),
                inventory.getReorderThreshold(),
                inventory.isLowStock(),
                inventory.getUpdatedAt());
    }

    private AdjustmentResponse toResponse(InventoryAdjustmentEntity entity) {
        return new AdjustmentResponse(entity.getPublicId(), entity.getDelta(),
                entity.getQuantityAfter(), entity.getReason().name(), entity.getReference(),
                entity.getCreatedAt());
    }
}
