package com.bdquickmart.modules.ai;

import com.bdquickmart.common.exception.BusinessException;
import com.bdquickmart.common.exception.ResourceNotFoundException;
import com.bdquickmart.modules.ai.dto.ChatProduct;
import com.bdquickmart.modules.catalog.CatalogService;
import com.bdquickmart.modules.catalog.CategoryEntity;
import com.bdquickmart.modules.catalog.CategoryRepository;
import com.bdquickmart.modules.catalog.ProductSearchCriteria;
import com.bdquickmart.modules.catalog.ProductSearchService;
import com.bdquickmart.modules.catalog.dto.ProductResponse;
import com.bdquickmart.modules.order.OrderService;
import com.bdquickmart.modules.order.dto.OrderItemResponse;
import com.bdquickmart.modules.order.dto.OrderPageResponse;
import com.bdquickmart.modules.order.dto.OrderResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Executes the chatbot's tools against the real catalog and order services.
 *
 * <p>Security model: the authenticated customer's {@code publicId} is always
 * passed in from the JWT principal (never from the model). Order tools can only
 * read that customer's own orders; any other order id returns a generic
 * "not found" so the model cannot probe other customers' data. Every tool
 * result is plain JSON data — the model cannot call arbitrary code.
 */
@Service
public class AiToolService {

    private static final Logger log = LoggerFactory.getLogger(AiToolService.class);

    private static final int MAX_TOOL_PRODUCTS = 5;
    private static final int MAX_ORDERS = 5;
    private static final int MAX_RECIPE_INGREDIENTS = 12;
    private static final int MAX_INGREDIENT_LENGTH = 60;

    private final ProductSearchService productSearchService;
    private final CatalogService catalogService;
    private final CategoryRepository categoryRepository;
    private final OrderService orderService;
    private final ObjectMapper objectMapper;

    public AiToolService(ProductSearchService productSearchService,
                         CatalogService catalogService,
                         CategoryRepository categoryRepository,
                         OrderService orderService,
                         ObjectMapper objectMapper) {
        this.productSearchService = productSearchService;
        this.catalogService = catalogService;
        this.categoryRepository = categoryRepository;
        this.orderService = orderService;
        this.objectMapper = objectMapper;
    }

    /** Result of one tool call: JSON text for the model plus product cards for the app. */
    public record ToolOutcome(String json, List<ChatProduct> products, boolean ordersReferenced) {

        static ToolOutcome error(String message) {
            return new ToolOutcome("{\"error\":\"" + escape(message) + "\"}", List.of(), false);
        }

        private static String escape(String value) {
            return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"");
        }
    }

    /** Tool definitions advertised to the model (OpenAI function-calling schema). */
    public List<GroqClient.Tool> toolDefinitions() {
        return List.of(
                GroqClient.Tool.function("search_products",
                        "Search the live BD QuickMart catalog. Typo-tolerant and understands "
                                + "Bangla/Banglish grocery words. Returns up to 5 products with "
                                + "live price and stock.",
                        schema(Map.of(
                                "query", property("string", "Product name or keywords (English, Bangla or Banglish)"),
                                "maxPrice", property("number", "Optional maximum price in BDT"),
                                "category", property("string", "Optional category name")),
                                List.of("query"))),
                GroqClient.Tool.function("get_product",
                        "Get live details (price, stock, availability) of one product by its id.",
                        schema(Map.of(
                                "publicId", property("string", "Product publicId returned by another tool")),
                                List.of("publicId"))),
                GroqClient.Tool.function("get_my_orders",
                        "List the logged-in customer's own recent orders with status and items.",
                        schema(Map.of(), List.of())),
                GroqClient.Tool.function("get_order_status",
                        "Get status of one of the logged-in customer's own orders by order id.",
                        schema(Map.of(
                                "orderPublicId", property("string", "Order publicId from get_my_orders")),
                                List.of("orderPublicId"))),
                GroqClient.Tool.function("recipe_ingredients",
                        "Look up the catalog products needed for a dish. The model proposes the "
                                + "ingredient names in the ingredients array; the backend matches each "
                                + "name to real products and reports which ones are unavailable.",
                        schema(Map.of(
                                "dish", property("string", "Dish name"),
                                "ingredients", Map.of(
                                        "type", "array",
                                        "items", Map.of("type", "string"),
                                        "description", "Ingredient names proposed by the model")),
                                List.of("dish", "ingredients"))));
    }

    /**
     * Runs a tool. {@code customerPublicId} comes from the verified JWT
     * principal. Never throws for bad model input: errors are returned as
     * JSON so the model can recover gracefully.
     */
    public ToolOutcome execute(String name, String argumentsJson, String customerPublicId) {
        JsonNode args;
        try {
            args = (argumentsJson == null || argumentsJson.isBlank())
                    ? objectMapper.createObjectNode() : objectMapper.readTree(argumentsJson);
        } catch (Exception ex) {
            return ToolOutcome.error("Invalid tool arguments");
        }
        if (args == null || !args.isObject()) {
            return ToolOutcome.error("Invalid tool arguments");
        }
        try {
            return switch (name == null ? "" : name) {
                case "search_products" -> searchProducts(args);
                case "get_product" -> getProduct(args);
                case "get_my_orders" -> getMyOrders(customerPublicId);
                case "get_order_status" -> getOrderStatus(args, customerPublicId);
                case "recipe_ingredients" -> recipeIngredients(args);
                default -> ToolOutcome.error("Unknown tool");
            };
        } catch (RuntimeException ex) {
            // Never leak internal exception details to the model or the client.
            log.debug("ai.tool failed name={}", name);
            return ToolOutcome.error("Tool is temporarily unavailable");
        }
    }

    // ------------------------------------------------------------------
    // Tools
    // ------------------------------------------------------------------

    private ToolOutcome searchProducts(JsonNode args) {
        String query = text(args, "query");
        if (query == null || query.isBlank()) {
            return ToolOutcome.error("query is required");
        }
        BigDecimal maxPrice = decimal(args, "maxPrice");
        if (maxPrice != null && maxPrice.signum() < 0) {
            return ToolOutcome.error("maxPrice must be >= 0");
        }
        Long categoryId = null;
        String category = text(args, "category");
        if (category != null && !category.isBlank()) {
            List<CategoryEntity> categories = categoryRepository
                    .findAllByDeletedAtIsNullOrderByNameAsc();
            String wanted = category.trim().toLowerCase(Locale.ROOT);
            CategoryEntity match = categories.stream()
                    .filter(c -> c.getName() != null
                            && c.getName().toLowerCase(Locale.ROOT).contains(wanted))
                    .findFirst().orElse(null);
            if (match == null) {
                return new ToolOutcome(
                        "{\"error\":\"Unknown category\",\"availableCategories\":"
                                + write(categories.stream().map(CategoryEntity::getName).toList()) + "}",
                        List.of(), false);
            }
            categoryId = match.getId();
        }
        List<ProductResponse> found = productSearchService.search(ProductSearchCriteria.of(
                query, categoryId, null, maxPrice, Boolean.TRUE, Boolean.TRUE,
                null, 0, MAX_TOOL_PRODUCTS));
        return productOutcome(found);
    }

    private ToolOutcome getProduct(JsonNode args) {
        String publicId = text(args, "publicId");
        if (publicId == null || publicId.isBlank()) {
            return ToolOutcome.error("publicId is required");
        }
        try {
            ProductResponse product = catalogService.getProduct(publicId.trim());
            return productOutcome(List.of(product));
        } catch (ResourceNotFoundException ex) {
            return ToolOutcome.error("Product not found");
        }
    }

    private ToolOutcome getMyOrders(String customerPublicId) {
        OrderPageResponse page = orderService.listForCustomerPaged(customerPublicId, 0, MAX_ORDERS);
        List<Map<String, Object>> orders = page.content().stream().map(this::orderView).toList();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("orders", orders);
        return new ToolOutcome(write(payload), List.of(), true);
    }

    private ToolOutcome getOrderStatus(JsonNode args, String customerPublicId) {
        String orderPublicId = text(args, "orderPublicId");
        if (orderPublicId == null || orderPublicId.isBlank()) {
            return ToolOutcome.error("orderPublicId is required");
        }
        try {
            // privileged=false enforces ownership against the JWT customer.
            OrderResponse order = orderService.getOrder(orderPublicId.trim(), customerPublicId, false);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("order", orderView(order));
            return new ToolOutcome(write(payload), List.of(), true);
        } catch (ResourceNotFoundException | BusinessException ex) {
            // Same generic answer whether the order is missing or belongs to someone else.
            return ToolOutcome.error("Order not found for this customer");
        }
    }

    private ToolOutcome recipeIngredients(JsonNode args) {
        String dish = text(args, "dish");
        if (dish == null || dish.isBlank()) {
            dish = "dish";
        }
        JsonNode ingredientsNode = args.get("ingredients");
        List<String> ingredients = new ArrayList<>();
        if (ingredientsNode != null && ingredientsNode.isArray()) {
            for (JsonNode node : ingredientsNode) {
                if (node == null || !node.isTextual()) {
                    continue;
                }
                String name = node.asText().replaceAll("[\\p{Cntrl}]", " ").trim();
                if (name.isEmpty()) {
                    continue;
                }
                if (name.length() > MAX_INGREDIENT_LENGTH) {
                    name = name.substring(0, MAX_INGREDIENT_LENGTH).trim();
                }
                if (!ingredients.contains(name)) {
                    ingredients.add(name);
                }
                if (ingredients.size() >= MAX_RECIPE_INGREDIENTS) {
                    break;
                }
            }
        }
        if (ingredients.isEmpty()) {
            return ToolOutcome.error(
                    "ingredients is required: propose the ingredient names for the dish");
        }

        List<Map<String, Object>> matched = new ArrayList<>();
        List<String> unavailable = new ArrayList<>();
        List<ChatProduct> products = new ArrayList<>();
        for (String ingredient : ingredients) {
            List<ProductResponse> found = productSearchService.search(ProductSearchCriteria.of(
                    ingredient, null, null, null, Boolean.TRUE, Boolean.TRUE, null, 0, 1));
            if (found.isEmpty()) {
                unavailable.add(ingredient);
                continue;
            }
            ProductResponse product = found.get(0);
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("ingredient", ingredient);
            entry.put("product", productView(product));
            matched.add(entry);
            products.add(toChatProduct(product));
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("dish", dish.trim());
        payload.put("matched", matched);
        payload.put("unavailable", unavailable);
        return new ToolOutcome(write(payload), products, false);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private ToolOutcome productOutcome(List<ProductResponse> products) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("products", products.stream().map(this::productView).toList());
        List<ChatProduct> cards = products.stream().map(this::toChatProduct).toList();
        return new ToolOutcome(write(payload), cards, false);
    }

    private Map<String, Object> productView(ProductResponse product) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", product.publicId());
        view.put("name", product.name());
        if (product.nameBn() != null) {
            view.put("nameBn", product.nameBn());
        }
        view.put("price", product.effectivePrice());
        view.put("stock", product.stockQuantity());
        view.put("available", product.available());
        view.put("inStock", product.inStock());
        if (product.imageUrl() != null) {
            view.put("imageUrl", product.imageUrl());
        }
        return view;
    }

    private Map<String, Object> orderView(OrderResponse order) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("orderPublicId", order.publicId());
        view.put("status", order.status());
        view.put("totalAmount", order.totalAmount());
        view.put("createdAt", order.createdAt() == null ? null : order.createdAt().toString());
        List<Map<String, Object>> items = new ArrayList<>();
        for (OrderItemResponse item : order.items()) {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("productName", item.productName());
            line.put("quantity", item.quantity());
            items.add(line);
        }
        view.put("items", items);
        return view;
    }

    private ChatProduct toChatProduct(ProductResponse product) {
        return new ChatProduct(product.publicId(), product.name(), product.effectivePrice(),
                product.stockQuantity(), product.imageUrl());
    }

    private String text(JsonNode args, String field) {
        JsonNode node = args.get(field);
        if (node == null || node.isNull() || !node.isValueNode()) {
            return null;
        }
        return node.asText();
    }

    private BigDecimal decimal(JsonNode args, String field) {
        JsonNode node = args.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        try {
            if (node.isNumber()) {
                return node.decimalValue();
            }
            if (node.isTextual() && !node.asText().isBlank()) {
                return new BigDecimal(node.asText().trim());
            }
        } catch (NumberFormatException ex) {
            return null;
        }
        return null;
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return "{\"error\":\"Tool result could not be serialized\"}";
        }
    }

    private static Map<String, Object> schema(Map<String, Object> properties, List<String> required) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", required);
        return schema;
    }

    private static Map<String, Object> property(String type, String description) {
        Map<String, Object> property = new LinkedHashMap<>();
        property.put("type", type);
        property.put("description", description);
        return property;
    }
}
