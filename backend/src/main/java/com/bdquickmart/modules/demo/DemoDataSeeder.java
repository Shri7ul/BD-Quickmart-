package com.bdquickmart.modules.demo;

import com.bdquickmart.modules.catalog.ProductEntity;
import com.bdquickmart.modules.catalog.ProductRepository;
import com.bdquickmart.modules.inventory.InventoryRepository;
import com.bdquickmart.modules.order.OrderEntity;
import com.bdquickmart.modules.order.OrderItemEntity;
import com.bdquickmart.modules.order.OrderItemRepository;
import com.bdquickmart.modules.order.OrderRepository;
import com.bdquickmart.modules.order.OrderStatus;
import com.bdquickmart.modules.order.OrderStatusEventEntity;
import com.bdquickmart.modules.order.OrderStatusEventRepository;
import com.bdquickmart.modules.user.AccountStatus;
import com.bdquickmart.modules.user.UserEntity;
import com.bdquickmart.modules.user.UserRepository;
import com.bdquickmart.modules.user.UserRole;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates and removes clearly-labelled DEMO data used to demonstrate
 * recommendations (buy again, popular, frequently bought together).
 *
 * <p>Ownership rules — cleanup deletes ONLY rows created here:
 * <ul>
 *   <li>users whose email is {@code demo-customer-<n>@example.test};</li>
 *   <li>orders whose idempotency key starts with {@code demo-seed-} (plus
 *       their own order items and status events).</li>
 * </ul>
 * Demo users get a random, unguessable password hash so nobody can log in as
 * them; they exist only to own demo order history. Real products are reused
 * read-only (no product, category, inventory or real-user row is modified).
 */
@Service
public class DemoDataSeeder {

    public static final String DEMO_EMAIL_PREFIX = "demo-customer-";
    public static final String DEMO_EMAIL_DOMAIN = "@example.test";
    public static final String DEMO_ORDER_KEY_PREFIX = "demo-seed-";
    public static final String DEMO_ADDRESS_PREFIX = "DEMO:";

    private static final int DEMO_CUSTOMER_COUNT = 3;
    private static final BigDecimal DELIVERY_FEE = new BigDecimal("40.00");
    private static final BigDecimal FREE_DELIVERY_THRESHOLD = new BigDecimal("1000.00");
    private static final String DEMO_NOTE = "DEMO DATA - safe to delete";

    /** Item index patterns (modulo the number of available products). */
    private static final int[][] ORDER_PATTERNS = {
            {0, 1}, {0, 1}, {0, 2}, {1, 2}, {0, 1, 2},
            {2, 3}, {1, 3}, {0, 1}, {3, 4}, {0, 2}
    };
    private static final int[] DAYS_AGO = {2, 4, 6, 8, 10, 12, 14, 16, 18, 20};

    private final UserRepository userRepository;
    private final ProductRepository productRepository;
    private final InventoryRepository inventoryRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderStatusEventRepository orderStatusEventRepository;
    private final PasswordEncoder passwordEncoder;
    private final EntityManager entityManager;
    private final Clock clock;

    public DemoDataSeeder(UserRepository userRepository,
                          ProductRepository productRepository,
                          InventoryRepository inventoryRepository,
                          OrderRepository orderRepository,
                          OrderItemRepository orderItemRepository,
                          OrderStatusEventRepository orderStatusEventRepository,
                          PasswordEncoder passwordEncoder,
                          EntityManager entityManager,
                          Clock clock) {
        this.userRepository = userRepository;
        this.productRepository = productRepository;
        this.inventoryRepository = inventoryRepository;
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.orderStatusEventRepository = orderStatusEventRepository;
        this.passwordEncoder = passwordEncoder;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    /** Summary of a seed or cleanup run (or dry-run). */
    public record DemoSeedReport(String action, boolean dryRun, int demoUsers, int demoOrders,
                                 int demoOrderItems, List<String> notes) {
    }

    // ------------------------------------------------------------------
    // Seed
    // ------------------------------------------------------------------

    @Transactional
    public DemoSeedReport seed(boolean dryRun) {
        List<String> notes = new ArrayList<>();
        List<UserEntity> existingUsers = demoUsers();
        int usersToCreate = Math.max(0, DEMO_CUSTOMER_COUNT - existingUsers.size());

        List<ProductEntity> products = availableProducts();
        if (products.isEmpty()) {
            notes.add("No available in-stock products found; demo orders were skipped.");
        }
        List<OrderPlan> plans = buildPlans(products);
        int ordersToCreate = 0;
        int itemsToCreate = 0;
        for (OrderPlan plan : plans) {
            if (orderRepository.findByIdempotencyKey(plan.idempotencyKey()).isPresent()) {
                continue;
            }
            ordersToCreate++;
            itemsToCreate += plan.lines().size();
        }

        int demoUserCount = existingUsers.size();
        if (!dryRun) {
            List<UserEntity> demoUsers = ensureDemoUsers();
            demoUserCount = demoUsers.size();
            Instant now = clock.instant();
            for (OrderPlan plan : plans) {
                if (orderRepository.findByIdempotencyKey(plan.idempotencyKey()).isPresent()) {
                    continue;
                }
                UserEntity customer = demoUsers.get(plan.customerIndex() % demoUsers.size());
                persistOrder(plan, customer, now);
            }
            notes.add("Demo users cannot log in (random password). Orders use delivery address prefix '"
                    + DEMO_ADDRESS_PREFIX + "'.");
        } else {
            demoUserCount = Math.max(existingUsers.size(), DEMO_CUSTOMER_COUNT);
        }
        return new DemoSeedReport(dryRun ? "seed-dry-run" : "seed", dryRun,
                dryRun ? usersToCreate : demoUserCount - existingUsers.size(),
                ordersToCreate, itemsToCreate, List.copyOf(notes));
    }

    // ------------------------------------------------------------------
    // Cleanup
    // ------------------------------------------------------------------

    @Transactional
    public DemoSeedReport cleanup(boolean dryRun) {
        List<String> notes = new ArrayList<>();
        List<OrderEntity> demoOrders =
                orderRepository.findByIdempotencyKeyStartingWith(DEMO_ORDER_KEY_PREFIX);
        int itemCount = 0;
        for (OrderEntity order : demoOrders) {
            itemCount += orderItemRepository.findByOrderId(order.getId()).size();
        }
        List<UserEntity> candidates = demoUsers();
        List<UserEntity> deletableUsers = new ArrayList<>();
        for (UserEntity user : candidates) {
            boolean hasOtherOrders = orderRepository
                    .findByCustomerIdOrderByCreatedAtDesc(user.getId()).stream()
                    .anyMatch(order -> !order.getIdempotencyKey().startsWith(DEMO_ORDER_KEY_PREFIX));
            if (hasOtherOrders) {
                notes.add("Kept demo user " + user.getEmail()
                        + " because it owns non-demo orders.");
            } else {
                deletableUsers.add(user);
            }
        }
        if (!dryRun) {
            for (OrderEntity order : demoOrders) {
                orderStatusEventRepository.deleteAll(
                        orderStatusEventRepository.findByOrderId(order.getId()));
                orderItemRepository.deleteAll(orderItemRepository.findByOrderId(order.getId()));
                orderRepository.delete(order);
            }
            // Orders owned by demo users are only demo orders at this point
            // (non-demo owners were filtered out above).
            userRepository.deleteAll(deletableUsers);
        }
        return new DemoSeedReport(dryRun ? "cleanup-dry-run" : "cleanup", dryRun,
                deletableUsers.size(), demoOrders.size(), itemCount, List.copyOf(notes));
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    private List<UserEntity> demoUsers() {
        List<UserEntity> result = new ArrayList<>();
        for (int i = 1; i <= DEMO_CUSTOMER_COUNT; i++) {
            String email = DEMO_EMAIL_PREFIX + i + DEMO_EMAIL_DOMAIN;
            userRepository.findByEmail(email).ifPresent(result::add);
        }
        return result;
    }

    private List<UserEntity> ensureDemoUsers() {
        List<UserEntity> result = new ArrayList<>();
        for (int i = 1; i <= DEMO_CUSTOMER_COUNT; i++) {
            String email = DEMO_EMAIL_PREFIX + i + DEMO_EMAIL_DOMAIN;
            final int index = i;
            UserEntity user = userRepository.findByEmail(email).orElseGet(() ->
                    userRepository.save(new UserEntity(
                            UUID.nameUUIDFromBytes(("bdqm-demo-user-" + index)
                                    .getBytes(StandardCharsets.UTF_8)).toString(),
                            email,
                            String.format("019000000%02d", index),
                            passwordEncoder.encode(UUID.randomUUID().toString()),
                            "DEMO Customer " + index,
                            UserRole.CUSTOMER,
                            AccountStatus.ACTIVE)));
            result.add(user);
        }
        return result;
    }

    private List<ProductEntity> availableProducts() {
        return productRepository.findAllByDeletedAtIsNullOrderByNameAsc().stream()
                .filter(ProductEntity::isAvailable)
                .filter(product -> inventoryRepository.findByProductId(product.getId())
                        .map(inventory -> inventory.getQuantityOnHand() > 0)
                        .orElse(false))
                .toList();
    }

    private List<OrderPlan> buildPlans(List<ProductEntity> products) {
        List<OrderPlan> plans = new ArrayList<>();
        if (products.isEmpty()) {
            return plans;
        }
        for (int orderIndex = 0; orderIndex < ORDER_PATTERNS.length; orderIndex++) {
            Set<Long> usedProductIds = new LinkedHashSet<>();
            List<Line> lines = new ArrayList<>();
            for (int position = 0; position < ORDER_PATTERNS[orderIndex].length; position++) {
                ProductEntity product = products.get(
                        ORDER_PATTERNS[orderIndex][position] % products.size());
                if (!usedProductIds.add(product.getId())) {
                    continue;
                }
                int quantity = ((orderIndex + position) % 2) + 1;
                lines.add(new Line(product, quantity));
            }
            String key = DEMO_ORDER_KEY_PREFIX + (orderIndex + 1);
            String publicId = UUID.nameUUIDFromBytes(("bdqm-" + key)
                    .getBytes(StandardCharsets.UTF_8)).toString();
            plans.add(new OrderPlan(orderIndex + 1, key, publicId, orderIndex % DEMO_CUSTOMER_COUNT,
                    lines, DAYS_AGO[orderIndex]));
        }
        return plans;
    }

    private void persistOrder(OrderPlan plan, UserEntity customer, Instant now) {
        BigDecimal subtotal = BigDecimal.ZERO;
        for (Line line : plan.lines()) {
            subtotal = subtotal.add(line.product().effectivePrice()
                    .multiply(BigDecimal.valueOf(line.quantity())));
        }
        BigDecimal deliveryFee = subtotal.compareTo(FREE_DELIVERY_THRESHOLD) >= 0
                ? BigDecimal.ZERO : DELIVERY_FEE;
        OrderEntity order = new OrderEntity(plan.publicId(), plan.idempotencyKey(),
                customer.getId(),
                DEMO_ADDRESS_PREFIX + " House 12, Road 5, Dhanmondi, Dhaka",
                customer.getPhone(), DEMO_NOTE, subtotal, BigDecimal.ZERO, deliveryFee,
                subtotal.add(deliveryFee));
        Instant createdAt = now.minus(Duration.ofDays(plan.daysAgo()));
        Instant step = createdAt;
        OrderStatus[] path = {
                OrderStatus.CONFIRMED, OrderStatus.PREPARING, OrderStatus.READY_FOR_PICKUP,
                OrderStatus.ASSIGNED, OrderStatus.PICKED_UP, OrderStatus.OUT_FOR_DELIVERY,
                OrderStatus.DELIVERED
        };
        for (OrderStatus status : path) {
            order.transitionTo(status, step, null);
            step = step.plus(Duration.ofMinutes(5));
        }
        OrderEntity saved = orderRepository.saveAndFlush(order);
        for (Line line : plan.lines()) {
            ProductEntity product = line.product();
            BigDecimal lineTotal = product.effectivePrice()
                    .multiply(BigDecimal.valueOf(line.quantity()));
            orderItemRepository.save(new OrderItemEntity(saved.getId(), product.getId(),
                    product.getPublicId(), product.getName(), product.effectivePrice(),
                    line.quantity(), lineTotal));
        }
        Instant deliveredAt = createdAt.plus(Duration.ofMinutes(35));
        orderStatusEventRepository.save(new OrderStatusEventEntity(saved.getId(),
                UUID.randomUUID().toString(), OrderStatus.OUT_FOR_DELIVERY, OrderStatus.DELIVERED,
                "DEMO seed", deliveredAt));
        entityManager.flush();
        // created_at is set by JPA auditing and is not updatable through the entity;
        // back-date the demo order so the 30-day popular window has realistic data.
        entityManager.createNativeQuery("UPDATE orders SET created_at = :createdAt, "
                        + "delivered_at = :deliveredAt, updated_at = :updatedAt WHERE id = :id")
                .setParameter("createdAt", createdAt)
                .setParameter("deliveredAt", deliveredAt)
                .setParameter("updatedAt", deliveredAt)
                .setParameter("id", saved.getId())
                .executeUpdate();
        entityManager.clear();
    }

    private record Line(ProductEntity product, int quantity) {
    }

    private record OrderPlan(int sequence, String idempotencyKey, String publicId,
                             int customerIndex, List<Line> lines, int daysAgo) {
    }
}
