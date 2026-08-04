package com.platform.name.Integration.ErpNext;

import com.platform.name.Buisness.Exceptions.Integration.ErpNextIntegrationException;
import com.platform.name.Config.ErpNext.ErpNextIntegrationProperties;
import com.platform.name.Domain.Integration.ErpNext.RR.ErpNextConfigurationOptionsResponse;
import com.platform.name.Domain.Integration.ErpNext.RR.ErpNextReceivingAccountOption;
import com.platform.name.Domain.Integration.ErpNext.RR.ErpNextWarehouseOption;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.HashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Component
public class ErpNextClient {
    private static final String AUTHORIZE_PATH = "/api/method/frappe.integrations.oauth2.authorize";
    private static final String TOKEN_PATH = "/api/method/frappe.integrations.oauth2.get_token";
    private static final String REVOKE_PATH = "/api/method/frappe.integrations.oauth2.revoke_token";
    private static final String PROFILE_PATH = "/api/method/frappe.integrations.oauth2.openid_profile";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final ErpNextSiteValidator siteValidator;
    private final ErpNextIntegrationProperties properties;

    public ErpNextClient(
            HttpClient erpNextHttpClient,
            ObjectMapper objectMapper,
            ErpNextSiteValidator siteValidator,
            ErpNextIntegrationProperties properties
    ) {
        this.httpClient = erpNextHttpClient;
        this.objectMapper = objectMapper;
        this.siteValidator = siteValidator;
        this.properties = properties;
    }

    public URI authorizationUri(
            URI baseUri,
            String clientId,
            String state,
            String codeChallenge,
            URI redirectUri
    ) {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("client_id", clientId);
        query.put("state", state);
        query.put("response_type", "code");
        query.put("scope", "openid all");
        query.put("redirect_uri", redirectUri.toString());
        query.put("code_challenge_method", "S256");
        query.put("code_challenge", codeChallenge);

        return endpoint(baseUri, AUTHORIZE_PATH + "?" + encode(query));
    }

    public ErpNextOAuthToken exchangeAuthorizationCode(
            URI baseUri,
            String clientId,
            URI redirectUri,
            String authorizationCode,
            String codeVerifier
    ) {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("grant_type", "authorization_code");
        form.put("code", requireValue(authorizationCode, "Authorization code is required"));
        form.put("client_id", clientId);
        form.put("redirect_uri", redirectUri.toString());
        form.put("code_verifier", codeVerifier);
        return parseToken(sendForm(baseUri, TOKEN_PATH, form));
    }

    public ErpNextOAuthToken refreshAccessToken(
            URI baseUri,
            String clientId,
            String refreshToken
    ) {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("grant_type", "refresh_token");
        form.put("refresh_token", requireValue(refreshToken, "Refresh token is required"));
        form.put("client_id", clientId);
        return parseToken(sendForm(baseUri, TOKEN_PATH, form));
    }

    public ErpNextRemoteProfile fetchProfile(URI baseUri, String accessToken) {
        JsonNode root = sendGet(baseUri, PROFILE_PATH, accessToken);
        return new ErpNextRemoteProfile(
                requiredText(root, "sub", "ERPNext did not return a user identifier"),
                optionalText(root, "email"),
                optionalText(root, "name"),
                optionalText(root, "iss"),
                stringArray(root.get("roles"))
        );
    }

    public List<ErpNextRemoteProduct> fetchProducts(
            URI baseUri,
            String accessToken,
            int offset,
            int limit,
            String warehouse
    ) {
        int safeOffset = Math.max(0, offset);
        int safeLimit = Math.max(1, Math.min(limit, 100));
        String fields = "[\"item_code\",\"item_name\",\"description\",\"item_group\",\"stock_uom\",\"disabled\",\"image\",\"standard_rate\",\"last_purchase_rate\",\"modified\"]";
        String filters = "[[\"disabled\",\"=\",0],[\"is_sales_item\",\"=\",1]]";

        Map<String, String> query = new LinkedHashMap<>();
        query.put("fields", fields);
        query.put("filters", filters);
        query.put("limit_start", Integer.toString(safeOffset));
        query.put("limit_page_length", Integer.toString(safeLimit));
        query.put("order_by", "modified asc,item_code asc");

        return fetchProductPage(baseUri, accessToken, query, warehouse);
    }

    public List<ErpNextRemoteProduct> fetchProductsByCodes(
            URI baseUri,
            String accessToken,
            List<String> itemCodes,
            String warehouse
    ) {
        if (itemCodes == null || itemCodes.isEmpty() || itemCodes.size() > 100) {
            throw new IllegalArgumentException("Between 1 and 100 ERPNext item codes are required");
        }

        ArrayNode filters = objectMapper.createArrayNode();
        ArrayNode filter = filters.addArray();
        filter.add("item_code");
        filter.add("in");
        ArrayNode codes = filter.addArray();
        itemCodes.stream()
                .map(code -> requireValue(code, "ERPNext item code is required"))
                .distinct()
                .forEach(codes::add);

        Map<String, String> query = new LinkedHashMap<>();
        query.put("fields", "[\"item_code\",\"item_name\",\"description\",\"item_group\",\"stock_uom\",\"disabled\",\"image\",\"standard_rate\",\"last_purchase_rate\",\"modified\"]");
        query.put("filters", filters.toString());
        query.put("limit_page_length", Integer.toString(codes.size()));
        query.put("order_by", "item_code asc");
        return fetchProductPage(baseUri, accessToken, query, warehouse);
    }

    private List<ErpNextRemoteProduct> fetchProductPage(
            URI baseUri,
            String accessToken,
            Map<String, String> query,
            String warehouse
    ) {
        JsonNode root = sendGet(baseUri, "/api/resource/Item?" + encode(query), accessToken);
        JsonNode data = root.get("data");
        if (data == null || !data.isArray()) {
            throw remoteFailure(HttpStatus.BAD_GATEWAY, "ERPNEXT_INVALID_RESPONSE", "ERPNext returned an invalid product response");
        }

        List<String> itemCodes = new ArrayList<>();
        for (JsonNode item : data) {
            itemCodes.add(requiredText(item, "item_code", "ERPNext product is missing its item code"));
        }
        Map<String, Integer> availableQuantities = fetchAvailableQuantities(baseUri, accessToken, itemCodes, warehouse);
        Map<String, BigDecimal> sellingRates = fetchStandardSellingRates(baseUri, accessToken, itemCodes);

        List<ErpNextRemoteProduct> products = new ArrayList<>();
        for (JsonNode item : data) {
            String itemCode = requiredText(item, "item_code", "ERPNext product is missing its item code");
            products.add(new ErpNextRemoteProduct(
                    itemCode,
                    requiredText(item, "item_name", "ERPNext product is missing its item name"),
                    optionalText(item, "description"),
                    optionalText(item, "item_group"),
                    optionalText(item, "stock_uom"),
                    item.path("disabled").asInt(0) != 0,
                    optionalText(item, "image"),
                    sellingRates.getOrDefault(itemCode, decimalValue(item.get("standard_rate"))),
                    decimalValue(item.get("last_purchase_rate")),
                    availableQuantities.getOrDefault(itemCode, 0),
                    instantValue(item.get("modified"))
            ));
        }
        return List.copyOf(products);
    }

    private Map<String, BigDecimal> fetchStandardSellingRates(
            URI baseUri,
            String accessToken,
            List<String> itemCodes
    ) {
        if (itemCodes.isEmpty()) return Map.of();

        ArrayNode filters = objectMapper.createArrayNode();
        ArrayNode itemFilter = filters.addArray();
        itemFilter.add("item_code");
        itemFilter.add("in");
        ArrayNode codes = itemFilter.addArray();
        itemCodes.forEach(codes::add);
        addFilter(filters, "price_list", "=", "Standard Selling");

        Map<String, String> query = new LinkedHashMap<>();
        query.put("fields", "[\"item_code\",\"price_list_rate\",\"modified\"]");
        query.put("filters", filters.toString());
        query.put("limit_page_length", "1000");
        query.put("order_by", "modified desc");

        JsonNode data = sendGet(baseUri, "/api/resource/Item%20Price?" + encode(query), accessToken).get("data");
        if (data == null || !data.isArray()) {
            throw remoteFailure(HttpStatus.BAD_GATEWAY, "ERPNEXT_INVALID_RESPONSE", "ERPNext returned an invalid selling-price response");
        }
        Map<String, BigDecimal> rates = new HashMap<>();
        for (JsonNode price : data) {
            String itemCode = requiredText(price, "item_code", "ERPNext item price has no item code");
            BigDecimal rate = decimalValue(price.get("price_list_rate"));
            if (rate != null && rate.signum() >= 0) rates.putIfAbsent(itemCode, rate);
        }
        return Map.copyOf(rates);
    }

    private Map<String, Integer> fetchAvailableQuantities(
            URI baseUri,
            String accessToken,
            List<String> itemCodes,
            String warehouse
    ) {
        if (itemCodes.isEmpty()) {
            return Map.of();
        }

        ArrayNode filters = objectMapper.createArrayNode();
        ArrayNode filter = filters.addArray();
        filter.add("item_code");
        filter.add("in");
        ArrayNode codes = filter.addArray();
        itemCodes.forEach(codes::add);
        addFilter(filters, "warehouse", "=", requireValue(warehouse, "ERPNext warehouse is required"));

        Map<String, String> query = new LinkedHashMap<>();
        query.put("fields", "[\"item_code\",\"actual_qty\",\"reserved_qty\"]");
        query.put("filters", filters.toString());
        query.put("limit_page_length", "1000");

        JsonNode root = sendGet(baseUri, "/api/resource/Bin?" + encode(query), accessToken);
        JsonNode data = root.get("data");
        if (data == null || !data.isArray()) {
            throw remoteFailure(HttpStatus.BAD_GATEWAY, "ERPNEXT_INVALID_RESPONSE", "ERPNext returned an invalid inventory response");
        }

        Map<String, BigDecimal> reservedByItem = new HashMap<>();
        for (JsonNode bin : data) {
            String itemCode = requiredText(bin, "item_code", "ERPNext inventory is missing its item code");
            BigDecimal reserved = decimalValue(bin.get("reserved_qty"));
            reservedByItem.merge(itemCode, reserved == null ? BigDecimal.ZERO : reserved, BigDecimal::add);
        }

        Map<String, BigDecimal> currentByItem = new HashMap<>();
        List<String> distinctCodes = itemCodes.stream().distinct().toList();
        int concurrency = Math.min(8, distinctCodes.size());
        try (ExecutorService executor = Executors.newFixedThreadPool(concurrency)) {
            Map<String, CompletableFuture<BigDecimal>> futures = new LinkedHashMap<>();
            for (String itemCode : distinctCodes) {
                futures.put(itemCode, CompletableFuture.supplyAsync(
                        () -> currentStockBalance(baseUri, accessToken, itemCode, warehouse),
                        executor
                ));
            }
            futures.forEach((itemCode, future) -> {
                try {
                    currentByItem.put(itemCode, future.join());
                } catch (CompletionException exception) {
                    if (exception.getCause() instanceof RuntimeException cause) throw cause;
                    throw exception;
                }
            });
        }

        Map<String, Integer> quantities = new HashMap<>();
        currentByItem.forEach((itemCode, current) -> {
            BigDecimal available = current.subtract(reservedByItem.getOrDefault(itemCode, BigDecimal.ZERO));
            BigDecimal safe = available.max(BigDecimal.ZERO).setScale(0, RoundingMode.FLOOR);
            quantities.put(itemCode, safe.min(BigDecimal.valueOf(Integer.MAX_VALUE)).intValue());
        });
        return Map.copyOf(quantities);
    }

    public void revokeToken(URI baseUri, String accessToken) {
        Map<String, String> form = Map.of("token", accessToken);
        sendForm(baseUri, REVOKE_PATH, form);
    }

    public ErpNextOrderConfiguration resolveOrderConfiguration(URI baseUri, String accessToken) {
        JsonNode companies = resourceList(baseUri, accessToken, "Company", List.of("name"), null, 2);
        if (companies.size() != 1) {
            throw remoteFailure(HttpStatus.CONFLICT, "ERPNEXT_COMPANY_CONFIGURATION_REQUIRED",
                    "ERPNext must have exactly one company until company selection is configured");
        }
        String company = requiredText(companies.get(0), "name", "ERPNext company is missing its name");

        ArrayNode filters = objectMapper.createArrayNode();
        addFilter(filters, "company", "=", company);
        addFilter(filters, "is_group", "=", 0);
        addFilter(filters, "disabled", "=", 0);
        JsonNode warehouses = resourceList(baseUri, accessToken, "Warehouse", List.of("name"), filters, 1);
        if (warehouses.isEmpty()) {
            throw remoteFailure(HttpStatus.CONFLICT, "ERPNEXT_WAREHOUSE_CONFIGURATION_REQUIRED",
                    "ERPNext needs an active stock warehouse before orders can synchronize");
        }
        return new ErpNextOrderConfiguration(
                company,
                requiredText(warehouses.get(0), "name", "ERPNext warehouse is missing its name")
        );
    }

    public ErpNextConfigurationOptionsResponse fetchConfigurationOptions(URI baseUri, String accessToken) {
        JsonNode companyData = resourceList(baseUri, accessToken, "Company", List.of("name"), null, 200);
        List<String> companies = new ArrayList<>();
        for (JsonNode company : companyData) {
            companies.add(requiredText(company, "name", "ERPNext company is missing its name"));
        }

        ArrayNode filters = objectMapper.createArrayNode();
        addFilter(filters, "is_group", "=", 0);
        addFilter(filters, "disabled", "=", 0);
        JsonNode warehouseData = resourceList(
                baseUri,
                accessToken,
                "Warehouse",
                List.of("name", "company"),
                filters,
                500
        );
        List<ErpNextWarehouseOption> warehouses = new ArrayList<>();
        for (JsonNode warehouse : warehouseData) {
            warehouses.add(new ErpNextWarehouseOption(
                    requiredText(warehouse, "name", "ERPNext warehouse is missing its name"),
                    requiredText(warehouse, "company", "ERPNext warehouse is missing its company")
            ));
        }

        JsonNode paymentModeData = resourceList(
                baseUri, accessToken, "Mode of Payment", List.of("name"), null, 200
        );
        List<String> modesOfPayment = new ArrayList<>();
        for (JsonNode mode : paymentModeData) {
            modesOfPayment.add(requiredText(mode, "name", "ERPNext mode of payment is missing its name"));
        }

        ArrayNode accountFilters = objectMapper.createArrayNode();
        addFilter(accountFilters, "is_group", "=", 0);
        addFilter(accountFilters, "disabled", "=", 0);
        ArrayNode accountTypeFilter = accountFilters.addArray();
        accountTypeFilter.add("account_type");
        accountTypeFilter.add("in");
        ArrayNode accountTypes = accountTypeFilter.addArray();
        accountTypes.add("Bank");
        accountTypes.add("Cash");
        JsonNode accountData = resourceList(
                baseUri,
                accessToken,
                "Account",
                List.of("name", "company", "account_currency", "account_type"),
                accountFilters,
                500
        );
        List<ErpNextReceivingAccountOption> receivingAccounts = new ArrayList<>();
        for (JsonNode account : accountData) {
            receivingAccounts.add(new ErpNextReceivingAccountOption(
                    requiredText(account, "name", "ERPNext account is missing its name"),
                    requiredText(account, "company", "ERPNext account is missing its company"),
                    requiredText(account, "account_currency", "ERPNext account is missing its currency"),
                    requiredText(account, "account_type", "ERPNext account is missing its type")
            ));
        }
        return new ErpNextConfigurationOptionsResponse(
                List.copyOf(companies),
                List.copyOf(warehouses),
                List.copyOf(modesOfPayment),
                List.copyOf(receivingAccounts)
        );
    }

    public String ensureCustomer(
            URI baseUri,
            String accessToken,
            String customerName,
            String customerEmail
    ) {
        ArrayNode filters = objectMapper.createArrayNode();
        addFilter(filters, "email_id", "=", customerEmail);
        JsonNode existing = resourceList(baseUri, accessToken, "Customer", List.of("name"), filters, 1);
        if (!existing.isEmpty()) {
            return requiredText(existing.get(0), "name", "ERPNext customer is missing its name");
        }

        ObjectNode document = objectMapper.createObjectNode();
        document.put("customer_name", requireValue(customerName, "Customer name is required"));
        document.put("customer_type", "Individual");
        document.put("email_id", requireValue(customerEmail, "Customer email is required"));
        JsonNode created = sendJson(baseUri, "/api/resource/Customer", accessToken, "POST", document).get("data");
        return requiredText(created, "name", "ERPNext did not return the created customer name");
    }

    public ErpNextSalesOrderResult findSalesOrderByPlatformReference(
            URI baseUri,
            String accessToken,
            String platformReference
    ) {
        ArrayNode filters = objectMapper.createArrayNode();
        addFilter(filters, "po_no", "=", platformReference);
        JsonNode existing = resourceList(
                baseUri,
                accessToken,
                "Sales Order",
                List.of("name", "docstatus"),
                filters,
                1
        );
        if (existing.isEmpty()) return null;
        JsonNode order = existing.get(0);
        return new ErpNextSalesOrderResult(
                requiredText(order, "name", "ERPNext sales order is missing its name"),
                order.path("docstatus").asInt(0)
        );
    }

    public ErpNextSalesOrderResult createSalesOrder(
            URI baseUri,
            String accessToken,
            String customer,
            ErpNextOrderConfiguration configuration,
            String platformReference,
            List<ErpNextSalesOrderItem> items
    ) {
        ObjectNode document = objectMapper.createObjectNode();
        LocalDate today = LocalDate.now(java.time.Clock.systemUTC());
        document.put("customer", customer);
        document.put("company", configuration.company());
        document.put("po_no", platformReference);
        document.put("transaction_date", today.toString());
        document.put("delivery_date", today.plusDays(7).toString());
        ArrayNode itemDocuments = document.putArray("items");
        for (ErpNextSalesOrderItem item : items) {
            ObjectNode itemDocument = itemDocuments.addObject();
            itemDocument.put("item_code", item.itemCode());
            itemDocument.put("qty", item.quantity());
            itemDocument.put("rate", item.rate().setScale(2, RoundingMode.HALF_UP));
            itemDocument.put("warehouse", configuration.warehouse());
            itemDocument.put("delivery_date", today.plusDays(7).toString());
        }
        JsonNode data = sendJson(baseUri, "/api/resource/Sales%20Order", accessToken, "POST", document).get("data");
        return new ErpNextSalesOrderResult(
                requiredText(data, "name", "ERPNext did not return the created sales order name"),
                data.path("docstatus").asInt(0)
        );
    }

    public ErpNextSalesOrderResult submitSalesOrder(URI baseUri, String accessToken, String salesOrderName) {
        JsonNode message = submitDocument(baseUri, accessToken, "Sales Order", salesOrderName);
        return new ErpNextSalesOrderResult(
                requiredText(message, "name", "ERPNext did not return the submitted sales order name"),
                message.path("docstatus").asInt(1)
        );
    }

    public ErpNextSalesOrderResult getDeliveryNote(
            URI baseUri,
            String accessToken,
            String deliveryNoteName
    ) {
        JsonNode note = resourceDocument(baseUri, accessToken, "Delivery Note", deliveryNoteName);
        return new ErpNextSalesOrderResult(
                requiredText(note, "name", "ERPNext delivery note is missing its name"),
                note.path("docstatus").asInt(0)
        );
    }

    public boolean isSalesOrderFullyDelivered(URI baseUri, String accessToken, String salesOrderName) {
        JsonNode salesOrder = resourceDocument(baseUri, accessToken, "Sales Order", salesOrderName);
        JsonNode salesItems = salesOrder.get("items");
        if (salesItems == null || !salesItems.isArray() || salesItems.isEmpty()) return false;
        for (JsonNode salesItem : salesItems) {
            BigDecimal ordered = decimalValue(salesItem.get("qty"));
            BigDecimal delivered = decimalValue(salesItem.get("delivered_qty"));
            if (ordered == null || delivered == null || delivered.compareTo(ordered) < 0) return false;
        }
        return true;
    }

    public void ensureSalesOrderStockAvailable(
            URI baseUri,
            String accessToken,
            String salesOrderName
    ) {
        JsonNode salesOrder = resourceDocument(baseUri, accessToken, "Sales Order", salesOrderName);
        Map<String, BigDecimal> requiredByItemAndWarehouse = new LinkedHashMap<>();
        Map<String, String[]> references = new HashMap<>();
        for (JsonNode item : salesOrder.path("items")) {
            BigDecimal ordered = decimalValue(item.get("qty"));
            BigDecimal delivered = decimalValue(item.get("delivered_qty"));
            BigDecimal remaining = (ordered == null ? BigDecimal.ZERO : ordered)
                    .subtract(delivered == null ? BigDecimal.ZERO : delivered);
            if (remaining.signum() <= 0) continue;
            String itemCode = requiredText(item, "item_code", "ERPNext sales order item has no item code");
            String warehouse = requiredText(item, "warehouse", "ERPNext sales order item has no warehouse");
            String key = itemCode + "\u0000" + warehouse;
            requiredByItemAndWarehouse.merge(key, remaining, BigDecimal::add);
            references.put(key, new String[]{itemCode, warehouse});
        }

        for (Map.Entry<String, BigDecimal> requirement : requiredByItemAndWarehouse.entrySet()) {
            String[] reference = references.get(requirement.getKey());
            BigDecimal available = currentStockBalance(baseUri, accessToken, reference[0], reference[1]);
            if (available.compareTo(requirement.getValue()) < 0) {
                throw remoteFailure(
                        HttpStatus.CONFLICT,
                        "ERPNEXT_INSUFFICIENT_STOCK",
                        "ERPNext has " + available.stripTrailingZeros().toPlainString() + " units of "
                                + reference[0] + " available in " + reference[1] + "; "
                                + requirement.getValue().stripTrailingZeros().toPlainString() + " required"
                );
            }
        }
    }

    private BigDecimal currentStockBalance(
            URI baseUri,
            String accessToken,
            String itemCode,
            String warehouse
    ) {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("item_code", itemCode);
        query.put("warehouse", warehouse);
        JsonNode root = sendGet(
                baseUri,
                "/api/method/erpnext.stock.utils.get_stock_balance?" + encode(query),
                accessToken
        );
        JsonNode message = root.get("message");
        BigDecimal balance = message != null && message.isArray()
                ? decimalValue(message.path(0))
                : decimalValue(message);
        if (balance == null) {
            throw remoteFailure(
                    HttpStatus.BAD_GATEWAY,
                    "ERPNEXT_INVALID_RESPONSE",
                    "ERPNext returned an invalid stock balance"
            );
        }
        return balance;
    }

    public ErpNextSalesOrderResult createDeliveryNote(
            URI baseUri,
            String accessToken,
            String salesOrderName,
            String platformReference
    ) {
        JsonNode salesOrder = resourceDocument(baseUri, accessToken, "Sales Order", salesOrderName);
        ObjectNode document = deliveryNoteFromSalesOrder(salesOrder, salesOrderName, platformReference);
        JsonNode data = sendJson(baseUri, "/api/resource/Delivery%20Note", accessToken, "POST", document).get("data");
        return new ErpNextSalesOrderResult(
                requiredText(data, "name", "ERPNext did not return the created delivery note name"),
                data.path("docstatus").asInt(0)
        );
    }

    ObjectNode deliveryNoteFromSalesOrder(
            JsonNode salesOrder,
            String salesOrderName,
            String platformReference
    ) {
        ObjectNode document = objectMapper.createObjectNode();
        document.put("customer", requiredText(salesOrder, "customer", "ERPNext sales order has no customer"));
        document.put("company", requiredText(salesOrder, "company", "ERPNext sales order has no company"));
        document.put("remarks", platformReference);
        copyText(salesOrder, document, "currency");
        copyDecimal(salesOrder, document, "conversion_rate");
        copyText(salesOrder, document, "selling_price_list");
        copyText(salesOrder, document, "price_list_currency");
        copyDecimal(salesOrder, document, "plc_conversion_rate");
        ArrayNode deliveryItems = document.putArray("items");
        JsonNode salesItems = salesOrder.get("items");
        if (salesItems == null || !salesItems.isArray() || salesItems.isEmpty()) {
            throw remoteFailure(HttpStatus.CONFLICT, "ERPNEXT_ORDER_HAS_NO_ITEMS", "ERPNext sales order has no deliverable items");
        }
        for (JsonNode salesItem : salesItems) {
            BigDecimal ordered = decimalValue(salesItem.get("qty"));
            BigDecimal delivered = decimalValue(salesItem.get("delivered_qty"));
            BigDecimal remaining = (ordered == null ? BigDecimal.ZERO : ordered)
                    .subtract(delivered == null ? BigDecimal.ZERO : delivered);
            if (remaining.signum() <= 0) continue;
            ObjectNode deliveryItem = deliveryItems.addObject();
            deliveryItem.put("item_code", requiredText(salesItem, "item_code", "ERPNext sales order item has no item code"));
            deliveryItem.put("qty", remaining);
            deliveryItem.put("warehouse", requiredText(salesItem, "warehouse", "ERPNext sales order item has no warehouse"));
            deliveryItem.put("against_sales_order", salesOrderName);
            deliveryItem.put("so_detail", requiredText(salesItem, "name", "ERPNext sales order item has no identifier"));
            copyText(salesItem, deliveryItem, "item_name");
            copyText(salesItem, deliveryItem, "description");
            copyText(salesItem, deliveryItem, "uom");
            copyText(salesItem, deliveryItem, "stock_uom");
            copyDecimal(salesItem, deliveryItem, "conversion_factor");
            copyRequiredDecimal(salesItem, deliveryItem, "rate", "ERPNext sales order item has no rate");
            copyDecimal(salesItem, deliveryItem, "price_list_rate");
        }
        if (deliveryItems.isEmpty()) {
            throw remoteFailure(HttpStatus.CONFLICT, "ERPNEXT_ORDER_ALREADY_DELIVERED", "ERPNext sales order is already fully delivered");
        }
        return document;
    }

    public ErpNextSalesOrderResult refreshDraftDeliveryNoteFromSalesOrder(
            URI baseUri,
            String accessToken,
            String deliveryNoteName,
            String salesOrderName
    ) {
        JsonNode deliveryNote = resourceDocument(baseUri, accessToken, "Delivery Note", deliveryNoteName);
        int docstatus = deliveryNote.path("docstatus").asInt(0);
        if (docstatus != 0) return new ErpNextSalesOrderResult(deliveryNoteName, docstatus);

        JsonNode salesOrder = resourceDocument(baseUri, accessToken, "Sales Order", salesOrderName);
        Map<String, JsonNode> salesItems = new HashMap<>();
        for (JsonNode salesItem : salesOrder.path("items")) {
            salesItems.put(requiredText(salesItem, "name", "ERPNext sales order item has no identifier"), salesItem);
        }

        ObjectNode update = objectMapper.createObjectNode();
        copyText(salesOrder, update, "currency");
        copyDecimal(salesOrder, update, "conversion_rate");
        copyText(salesOrder, update, "selling_price_list");
        copyText(salesOrder, update, "price_list_currency");
        copyDecimal(salesOrder, update, "plc_conversion_rate");
        ArrayNode updatedItems = update.putArray("items");
        for (JsonNode deliveryItem : deliveryNote.path("items")) {
            String salesItemName = requiredText(
                    deliveryItem, "so_detail", "ERPNext delivery note item is not linked to a sales order item"
            );
            JsonNode salesItem = salesItems.get(salesItemName);
            if (salesItem == null) {
                throw remoteFailure(
                        HttpStatus.CONFLICT,
                        "ERPNEXT_DELIVERY_ITEM_MISMATCH",
                        "ERPNext delivery note item does not match its sales order"
                );
            }
            ObjectNode itemUpdate = updatedItems.addObject();
            itemUpdate.put("name", requiredText(deliveryItem, "name", "ERPNext delivery note item has no identifier"));
            itemUpdate.put("item_code", requiredText(deliveryItem, "item_code", "ERPNext delivery note item has no item code"));
            copyRequiredDecimal(deliveryItem, itemUpdate, "qty", "ERPNext delivery note item has no quantity");
            itemUpdate.put("warehouse", requiredText(deliveryItem, "warehouse", "ERPNext delivery note item has no warehouse"));
            itemUpdate.put("against_sales_order", salesOrderName);
            itemUpdate.put("so_detail", salesItemName);
            copyText(salesItem, itemUpdate, "uom");
            copyText(salesItem, itemUpdate, "stock_uom");
            copyDecimal(salesItem, itemUpdate, "conversion_factor");
            copyRequiredDecimal(salesItem, itemUpdate, "rate", "ERPNext sales order item has no rate");
            copyDecimal(salesItem, itemUpdate, "price_list_rate");
        }
        JsonNode data = sendJson(
                baseUri,
                "/api/resource/Delivery%20Note/" + urlEncode(deliveryNoteName),
                accessToken,
                "PUT",
                update
        ).get("data");
        return new ErpNextSalesOrderResult(
                requiredText(data, "name", "ERPNext did not return the updated delivery note name"),
                data.path("docstatus").asInt(0)
        );
    }

    public ErpNextSalesOrderResult submitDeliveryNote(URI baseUri, String accessToken, String deliveryNoteName) {
        JsonNode message = submitDocument(baseUri, accessToken, "Delivery Note", deliveryNoteName);
        return new ErpNextSalesOrderResult(
                requiredText(message, "name", "ERPNext did not return the submitted delivery note name"),
                message.path("docstatus").asInt(1)
        );
    }

    public ErpNextSalesOrderResult findSalesInvoiceByPlatformReference(
            URI baseUri,
            String accessToken,
            String platformReference
    ) {
        ArrayNode filters = objectMapper.createArrayNode();
        addFilter(filters, "po_no", "=", platformReference);
        JsonNode existing = resourceList(
                baseUri,
                accessToken,
                "Sales Invoice",
                List.of("name", "docstatus"),
                filters,
                1
        );
        if (existing.isEmpty()) return null;
        JsonNode invoice = existing.get(0);
        return new ErpNextSalesOrderResult(
                requiredText(invoice, "name", "ERPNext sales invoice is missing its name"),
                invoice.path("docstatus").asInt(0)
        );
    }

    public ErpNextSalesOrderResult getSalesInvoice(
            URI baseUri,
            String accessToken,
            String salesInvoiceName
    ) {
        JsonNode invoice = resourceDocument(baseUri, accessToken, "Sales Invoice", salesInvoiceName);
        return new ErpNextSalesOrderResult(
                requiredText(invoice, "name", "ERPNext sales invoice is missing its name"),
                invoice.path("docstatus").asInt(0)
        );
    }

    public ErpNextSalesOrderResult createSalesInvoice(
            URI baseUri,
            String accessToken,
            String salesOrderName,
            String deliveryNoteName,
            String platformReference
    ) {
        String mapperPath = deliveryNoteName == null
                ? "/api/method/erpnext.selling.doctype.sales_order.sales_order.make_sales_invoice"
                : "/api/method/erpnext.stock.doctype.delivery_note.delivery_note.make_sales_invoice";
        ObjectNode request = objectMapper.createObjectNode();
        request.put("source_name", deliveryNoteName == null ? salesOrderName : deliveryNoteName);
        JsonNode mapped = sendJson(baseUri, mapperPath, accessToken, "POST", request).get("message");
        if (mapped == null || !mapped.isObject()) {
            throw remoteFailure(
                    HttpStatus.BAD_GATEWAY,
                    "ERPNEXT_INVALID_RESPONSE",
                    "ERPNext returned an invalid mapped sales invoice"
            );
        }
        ObjectNode document = (ObjectNode) mapped.deepCopy();
        clearRemoteIdentity(document);
        document.put("po_no", platformReference);
        document.put("remarks", platformReference);
        JsonNode data = sendJson(
                baseUri,
                "/api/resource/Sales%20Invoice",
                accessToken,
                "POST",
                document
        ).get("data");
        return new ErpNextSalesOrderResult(
                requiredText(data, "name", "ERPNext did not return the created sales invoice name"),
                data.path("docstatus").asInt(0)
        );
    }

    public ErpNextSalesOrderResult submitSalesInvoice(
            URI baseUri,
            String accessToken,
            String salesInvoiceName
    ) {
        JsonNode message = submitDocument(baseUri, accessToken, "Sales Invoice", salesInvoiceName);
        return new ErpNextSalesOrderResult(
                requiredText(message, "name", "ERPNext did not return the submitted sales invoice name"),
                message.path("docstatus").asInt(1)
        );
    }

    public boolean isSalesOrderFullyBilled(URI baseUri, String accessToken, String salesOrderName) {
        JsonNode salesOrder = resourceDocument(baseUri, accessToken, "Sales Order", salesOrderName);
        BigDecimal billed = decimalValue(salesOrder.get("per_billed"));
        return billed != null && billed.compareTo(new BigDecimal("99.999")) >= 0;
    }

    public ErpNextSalesOrderResult findPaymentEntryByPlatformReference(
            URI baseUri,
            String accessToken,
            String platformReference,
            String salesInvoiceName
    ) {
        ArrayNode filters = objectMapper.createArrayNode();
        addFilter(filters, "reference_no", "=", platformReference);
        addFilter(filters, "payment_type", "=", "Receive");
        JsonNode existing = resourceList(
                baseUri,
                accessToken,
                "Payment Entry",
                List.of("name", "docstatus"),
                filters,
                20
        );
        for (JsonNode candidate : existing) {
            String name = requiredText(candidate, "name", "ERPNext payment entry is missing its name");
            JsonNode payment = resourceDocument(baseUri, accessToken, "Payment Entry", name);
            if (payment.path("docstatus").asInt(0) == 2) continue;
            JsonNode references = payment.get("references");
            if (references == null || !references.isArray()) continue;
            for (JsonNode reference : references) {
                if ("Sales Invoice".equals(optionalText(reference, "reference_doctype"))
                        && salesInvoiceName.equals(optionalText(reference, "reference_name"))) {
                    return new ErpNextSalesOrderResult(name, payment.path("docstatus").asInt(0));
                }
            }
        }
        return null;
    }

    public ErpNextSalesOrderResult getPaymentEntry(
            URI baseUri,
            String accessToken,
            String paymentEntryName
    ) {
        JsonNode payment = resourceDocument(baseUri, accessToken, "Payment Entry", paymentEntryName);
        return new ErpNextSalesOrderResult(
                requiredText(payment, "name", "ERPNext payment entry is missing its name"),
                payment.path("docstatus").asInt(0)
        );
    }

    public ErpNextSalesOrderResult createPaymentEntry(
            URI baseUri,
            String accessToken,
            String salesInvoiceName,
            String modeOfPayment,
            String receivingAccount,
            String receivingAccountCurrency,
            String platformReference
    ) {
        ObjectNode request = objectMapper.createObjectNode();
        request.put("dt", "Sales Invoice");
        request.put("dn", requireValue(salesInvoiceName, "ERPNext sales invoice is required"));
        JsonNode mapped = sendJson(
                baseUri,
                "/api/method/erpnext.accounts.doctype.payment_entry.payment_entry.get_payment_entry",
                accessToken,
                "POST",
                request
        ).get("message");
        ObjectNode document = paymentEntryFromMapped(
                mapped,
                modeOfPayment,
                receivingAccount,
                receivingAccountCurrency,
                platformReference
        );
        JsonNode data = sendJson(
                baseUri,
                "/api/resource/Payment%20Entry",
                accessToken,
                "POST",
                document
        ).get("data");
        return new ErpNextSalesOrderResult(
                requiredText(data, "name", "ERPNext did not return the created payment entry name"),
                data.path("docstatus").asInt(0)
        );
    }

    ObjectNode paymentEntryFromMapped(
            JsonNode mapped,
            String modeOfPayment,
            String receivingAccount,
            String receivingAccountCurrency,
            String platformReference
    ) {
        if (mapped == null || !mapped.isObject()) {
            throw remoteFailure(
                    HttpStatus.BAD_GATEWAY,
                    "ERPNEXT_INVALID_RESPONSE",
                    "ERPNext returned an invalid mapped payment entry"
            );
        }
        ObjectNode document = (ObjectNode) mapped.deepCopy();
        clearRemoteIdentity(document);
        document.put("mode_of_payment", requireValue(modeOfPayment, "ERPNext mode of payment is required"));
        document.put("paid_to", requireValue(receivingAccount, "ERPNext receiving account is required"));
        document.put(
                "paid_to_account_currency",
                requireValue(receivingAccountCurrency, "ERPNext receiving account currency is required")
        );
        document.put("reference_no", requireValue(platformReference, "Platform payment reference is required"));
        document.put("reference_date", LocalDate.now(java.time.Clock.systemUTC()).toString());
        document.put("remarks", platformReference);
        return document;
    }

    public ErpNextSalesOrderResult submitPaymentEntry(
            URI baseUri,
            String accessToken,
            String paymentEntryName
    ) {
        JsonNode message = submitDocument(baseUri, accessToken, "Payment Entry", paymentEntryName);
        return new ErpNextSalesOrderResult(
                requiredText(message, "name", "ERPNext did not return the submitted payment entry name"),
                message.path("docstatus").asInt(1)
        );
    }

    public boolean isSalesInvoicePaid(URI baseUri, String accessToken, String salesInvoiceName) {
        JsonNode invoice = resourceDocument(baseUri, accessToken, "Sales Invoice", salesInvoiceName);
        BigDecimal outstanding = decimalValue(invoice.get("outstanding_amount"));
        return invoice.path("docstatus").asInt(0) == 1
                && outstanding != null
                && outstanding.abs().compareTo(new BigDecimal("0.005")) < 0;
    }

    private JsonNode submitDocument(URI baseUri, String accessToken, String doctype, String name) {
        JsonNode document = resourceDocument(baseUri, accessToken, doctype, name);
        ObjectNode body = objectMapper.createObjectNode();
        body.set("doc", document);
        return sendJson(baseUri, "/api/method/frappe.client.submit", accessToken, "POST", body).get("message");
    }

    public void cancelSalesOrder(URI baseUri, String accessToken, String salesOrderName) {
        cancelDocument(baseUri, accessToken, "Sales Order", salesOrderName);
    }

    public void cancelDeliveryNote(URI baseUri, String accessToken, String deliveryNoteName) {
        cancelDocument(baseUri, accessToken, "Delivery Note", deliveryNoteName);
    }

    public void cancelSalesInvoice(URI baseUri, String accessToken, String salesInvoiceName) {
        cancelDocument(baseUri, accessToken, "Sales Invoice", salesInvoiceName);
    }

    public void cancelPaymentEntry(URI baseUri, String accessToken, String paymentEntryName) {
        cancelDocument(baseUri, accessToken, "Payment Entry", paymentEntryName);
    }

    private void cancelDocument(URI baseUri, String accessToken, String doctype, String name) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("doctype", doctype);
        body.put("name", name);
        sendJson(baseUri, "/api/method/frappe.client.cancel", accessToken, "POST", body);
    }

    private JsonNode resourceDocument(URI baseUri, String accessToken, String doctype, String name) {
        JsonNode data = sendGet(
                baseUri,
                "/api/resource/" + urlEncode(doctype) + "/" + urlEncode(name),
                accessToken
        ).get("data");
        if (data == null || !data.isObject()) {
            throw remoteFailure(HttpStatus.BAD_GATEWAY, "ERPNEXT_INVALID_RESPONSE", "ERPNext returned an invalid document response");
        }
        return data;
    }

    private JsonNode resourceList(
            URI baseUri,
            String accessToken,
            String doctype,
            List<String> fields,
            ArrayNode filters,
            int limit
    ) {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("fields", objectMapper.valueToTree(fields).toString());
        if (filters != null && !filters.isEmpty()) query.put("filters", filters.toString());
        query.put("limit_page_length", Integer.toString(limit));
        query.put("order_by", "modified asc");
        JsonNode data = sendGet(
                baseUri,
                "/api/resource/" + urlEncode(doctype) + "?" + encode(query),
                accessToken
        ).get("data");
        if (data == null || !data.isArray()) {
            throw remoteFailure(HttpStatus.BAD_GATEWAY, "ERPNEXT_INVALID_RESPONSE", "ERPNext returned an invalid resource response");
        }
        return data;
    }

    private void addFilter(ArrayNode filters, String field, String operator, String value) {
        ArrayNode filter = filters.addArray();
        filter.add(field);
        filter.add(operator);
        filter.add(value);
    }

    private void addFilter(ArrayNode filters, String field, String operator, int value) {
        ArrayNode filter = filters.addArray();
        filter.add(field);
        filter.add(operator);
        filter.add(value);
    }

    private ErpNextOAuthToken parseToken(JsonNode root) {
        String accessToken = requiredText(root, "access_token", "ERPNext did not issue an access token");
        long expiresIn = Math.max(60, root.path("expires_in").asLong(3600));
        return new ErpNextOAuthToken(
                accessToken,
                optionalText(root, "refresh_token"),
                expiresIn,
                optionalText(root, "scope")
        );
    }

    private JsonNode sendGet(URI baseUri, String pathAndQuery, String accessToken) {
        HttpRequest request = HttpRequest.newBuilder(endpoint(baseUri, pathAndQuery))
                .timeout(properties.getRequestTimeout())
                .header("Accept", "application/json")
                .header("Authorization", "Bearer " + requireValue(accessToken, "Access token is required"))
                .GET()
                .build();
        return send(request, baseUri);
    }

    private JsonNode sendForm(URI baseUri, String path, Map<String, String> form) {
        HttpRequest request = HttpRequest.newBuilder(endpoint(baseUri, path))
                .timeout(properties.getRequestTimeout())
                .header("Accept", "application/json")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(encode(form), StandardCharsets.UTF_8))
                .build();
        return send(request, baseUri);
    }

    private JsonNode sendJson(
            URI baseUri,
            String path,
            String accessToken,
            String method,
            JsonNode body
    ) {
        HttpRequest request = HttpRequest.newBuilder(endpoint(baseUri, path))
                .timeout(properties.getRequestTimeout())
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + requireValue(accessToken, "Access token is required"))
                .method(method, HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();
        return send(request, baseUri);
    }

    private JsonNode send(HttpRequest request, URI baseUri) {
        siteValidator.validateResolvedHost(baseUri);

        try {
            HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            byte[] body;
            try (InputStream input = response.body()) {
                body = input.readNBytes(properties.getMaxResponseBytes() + 1);
            }

            if (body.length > properties.getMaxResponseBytes()) {
                throw remoteFailure(HttpStatus.BAD_GATEWAY, "ERPNEXT_RESPONSE_TOO_LARGE", "ERPNext returned a response that is too large");
            }

            int status = response.statusCode();
            if (status == 401 || status == 403) {
                throw remoteFailure(HttpStatus.BAD_GATEWAY, "ERPNEXT_AUTHORIZATION_FAILED", "ERPNext rejected the connection or the user lacks permission");
            }
            if (status == 429) {
                throw remoteFailure(HttpStatus.SERVICE_UNAVAILABLE, "ERPNEXT_RATE_LIMITED", "ERPNext is temporarily rate limiting synchronization requests");
            }
            if (status < 200 || status >= 300) {
                String detail = safeRemoteError(body);
                throw remoteFailure(
                        HttpStatus.BAD_GATEWAY,
                        "ERPNEXT_REQUEST_FAILED",
                        "ERPNext returned HTTP " + status + " for " + request.method() + " " + request.uri().getPath()
                                + (detail == null ? "" : ": " + detail)
                );
            }

            if (body.length == 0) {
                return objectMapper.createObjectNode();
            }
            return objectMapper.readTree(body);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw remoteFailure(HttpStatus.SERVICE_UNAVAILABLE, "ERPNEXT_REQUEST_INTERRUPTED", "ERPNext request was interrupted");
        } catch (IOException exception) {
            throw remoteFailure(HttpStatus.SERVICE_UNAVAILABLE, "ERPNEXT_UNAVAILABLE", "ERPNext is temporarily unavailable");
        }
    }

    private URI endpoint(URI baseUri, String pathAndQuery) {
        Objects.requireNonNull(baseUri, "baseUri");
        if (!pathAndQuery.startsWith("/")) {
            throw new IllegalArgumentException("ERPNext endpoint must be absolute");
        }
        URI target = baseUri.resolve(pathAndQuery);
        if (!Objects.equals(baseUri.getHost(), target.getHost()) || !"https".equalsIgnoreCase(target.getScheme())) {
            throw remoteFailure(HttpStatus.BAD_REQUEST, "INVALID_ERPNEXT_ENDPOINT", "Invalid ERPNext endpoint");
        }
        return target;
    }

    private String encode(Map<String, String> values) {
        StringJoiner result = new StringJoiner("&");
        values.forEach((key, value) -> result.add(urlEncode(key) + "=" + urlEncode(value)));
        return result.toString();
    }

    private String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private String requiredText(JsonNode node, String field, String message) {
        String value = optionalText(node, field);
        if (value == null || value.isBlank()) {
            throw remoteFailure(HttpStatus.BAD_GATEWAY, "ERPNEXT_INVALID_RESPONSE", message);
        }
        return value;
    }

    private String optionalText(JsonNode node, String field) {
        if (node == null || node.get(field) == null || node.get(field).isNull()) {
            return null;
        }
        String value = node.get(field).asText();
        return value == null || value.isBlank() ? null : value.trim();
    }

    private List<String> stringArray(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            String value = item.asText();
            if (value != null && !value.isBlank()) {
                values.add(value.trim());
            }
        }
        return List.copyOf(values);
    }

    private BigDecimal decimalValue(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        try {
            return node.decimalValue();
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private void copyText(JsonNode source, ObjectNode target, String field) {
        String value = optionalText(source, field);
        if (value != null) target.put(field, value);
    }

    private void copyDecimal(JsonNode source, ObjectNode target, String field) {
        BigDecimal value = decimalValue(source == null ? null : source.get(field));
        if (value != null) target.put(field, value);
    }

    private void copyRequiredDecimal(JsonNode source, ObjectNode target, String field, String message) {
        BigDecimal value = decimalValue(source == null ? null : source.get(field));
        if (value == null) {
            throw remoteFailure(HttpStatus.BAD_GATEWAY, "ERPNEXT_INVALID_RESPONSE", message);
        }
        target.put(field, value);
    }

    private void clearRemoteIdentity(JsonNode node) {
        if (node == null) return;
        if (node instanceof ObjectNode object) {
            object.remove("name");
            object.remove("owner");
            object.remove("creation");
            object.remove("modified");
            object.remove("modified_by");
            object.remove("parent");
            object.remove("parentfield");
            object.remove("parenttype");
            object.remove("__islocal");
            object.remove("__unsaved");
            object.remove("__last_sync_on");
            if (object.has("docstatus")) object.put("docstatus", 0);
        }
        for (JsonNode child : node) clearRemoteIdentity(child);
    }

    private String safeRemoteError(byte[] body) {
        if (body == null || body.length == 0) return null;
        try {
            JsonNode root = objectMapper.readTree(body);
            String direct = firstSafeMessage(root, "_error_message", "message");
            if (direct != null) return direct;
            String serverMessages = optionalText(root, "_server_messages");
            if (serverMessages == null) return null;
            JsonNode messages = objectMapper.readTree(serverMessages);
            if (!messages.isArray()) return null;
            for (JsonNode encoded : messages) {
                JsonNode message = encoded.isTextual() ? objectMapper.readTree(encoded.asText()) : encoded;
                String value = firstSafeMessage(message, "message", "title");
                if (value != null) return value;
            }
        } catch (RuntimeException ignored) {
            return null;
        }
        return null;
    }

    private String firstSafeMessage(JsonNode node, String... fields) {
        for (String field : fields) {
            String value = optionalText(node, field);
            if (value == null) continue;
            value = value.replaceAll("<[^>]*>", " ").replaceAll("\\s+", " ").trim();
            if (!value.isBlank()) return value.substring(0, Math.min(value.length(), 500));
        }
        return null;
    }

    private Instant instantValue(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String value = node.asText();
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(value.replace(" ", "T") + (value.endsWith("Z") ? "" : "Z")).toInstant();
        } catch (DateTimeParseException exception) {
            return null;
        }
    }

    private String requireValue(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        return value.trim();
    }

    private ErpNextIntegrationException remoteFailure(HttpStatus status, String code, String message) {
        return new ErpNextIntegrationException(status, code, message);
    }
}
