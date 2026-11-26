package com.nexora.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexora.dto.admin.UserDtos.UserCreateRequest;
import com.nexora.dto.master.MasterDtos.CustomerRequest;
import com.nexora.dto.master.MasterDtos.MaterialRequest;
import com.nexora.dto.master.MasterDtos.ProductRequest;
import com.nexora.enums.CustomerType;
import com.nexora.enums.RoleCode;
import com.nexora.enums.ValuationMethod;
import com.nexora.repository.ProductCategoryRepository;
import com.nexora.repository.UnitOfMeasureRepository;
import com.nexora.service.CustomerService;
import com.nexora.service.MaterialService;
import com.nexora.service.ProductService;
import com.nexora.service.UserService;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Shared fixtures for the API tests. Each test class provisions one active account per role, plus a customer, a
 * product and a raw material. Names are unique per run, so the tests can share a database across runs.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class AbstractApiTest {

    protected static final String PASSWORD = "Test-Pass-2026";

    private static final AtomicLong SEQUENCE = new AtomicLong();

    @Autowired protected MockMvc mvc;
    @Autowired protected ObjectMapper json;
    @Autowired protected UserService userService;
    @Autowired protected com.nexora.repository.UserRepository userRepository;
    @Autowired protected CustomerService customerService;
    @Autowired protected ProductService productService;
    @Autowired protected MaterialService materialService;
    @Autowired protected UnitOfMeasureRepository units;
    @Autowired protected ProductCategoryRepository categories;
    @Value("${app.jwt.secret}") protected String jwtSecret;

    /** Username of the provisioned account for each role. */
    protected final Map<RoleCode, String> accounts = new EnumMap<>(RoleCode.class);
    private final Map<RoleCode, String> roleTokens = new EnumMap<>(RoleCode.class);

    protected Long customerId;
    protected Long productId;
    protected Long rawMaterialId;
    protected Long categoryId;
    protected Long pieceUnitId;
    protected Long kgUnitId;

    @BeforeAll
    void provisionFixtures() {
        asAdministrator(this::createFixtures);
    }

    /** Fixture records are created as an administrator, the same way the seed loads them. */
    private static void asAdministrator(Runnable work) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "fixtures", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        try {
            work.run();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void createFixtures() {
        for (RoleCode role : RoleCode.values()) {
            String username = unique(role.name().toLowerCase(Locale.ROOT).substring(0, 3));
            userService.create(new UserCreateRequest(username, username + "@test.local", "Test " + role,
                    PASSWORD, Set.of(role)));
            accounts.put(role, username);
        }
        categoryId = categories.findByCode("MUR").orElseThrow().getId();
        pieceUnitId = units.findByCode("PKT").orElseThrow().getId();
        kgUnitId = units.findByCode("KG").orElseThrow().getId();
        customerId = customerService.create(new CustomerRequest(code("C"), unique("Test customer "), CustomerType.RETAILER,
                null, "1 Test Street", "Tamil Nadu", "33", "Madurai", null, null, BigDecimal.ZERO, true)).id();
        productId = productService.create(new ProductRequest(code("P"), unique("Test product "), categoryId, pieceUnitId,
                new BigDecimal("200"), "2106", new BigDecimal("5"), new BigDecimal("100"), true)).id();
        rawMaterialId = materialService.createRaw(new MaterialRequest(code("M"), unique("Raw material "), kgUnitId,
                BigDecimal.ZERO, ValuationMethod.WEIGHTED_AVERAGE, BigDecimal.ONE, null, BigDecimal.ZERO, true)).id();
    }

    /** A unique lowercase name, safe for usernames and e-mail local parts. */
    protected static String unique(String prefix) {
        return prefix.toLowerCase(Locale.ROOT) + Long.toString(System.currentTimeMillis() % 2_176_782_336L, 36)
                + SEQUENCE.incrementAndGet();
    }

    /** A unique upper-case code, at most 20 characters. */
    protected static String code(String prefix) {
        return prefix + Long.toString(System.currentTimeMillis() % 2_176_782_336L, 36).toUpperCase(Locale.ROOT)
                + SEQUENCE.incrementAndGet();
    }

    /** Returns a bearer token for the provisioned account of the role, signing in once per class. */
    protected String token(RoleCode role) {
        return roleTokens.computeIfAbsent(role, r -> tokenFor(accounts.get(r)));
    }

    protected String tokenFor(String username) {
        MvcResult result = login(username, PASSWORD);
        return body(result).get("accessToken").asText();
    }

    protected MvcResult login(String username, String password) {
        return send(MockMvcRequestBuilders.post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("username", username, "password", password))));
    }

    /** Creates an account with the given role and returns its username. */
    protected String newAccount(RoleCode role) {
        String username = unique(role.name().toLowerCase(Locale.ROOT).substring(0, 3));
        userService.create(new UserCreateRequest(username, username + "@test.local", "Test " + role,
                PASSWORD, Set.of(role)));
        return username;
    }

    protected Long userId(String username) {
        return userRepository.findByUsername(username).orElseThrow().getId();
    }

    /** Sends a request and returns only the HTTP status. A null token sends no Authorization header. */
    protected int status(String token, HttpMethod method, String url, Object body) {
        return send(request(token, method, url, body)).getResponse().getStatus();
    }

    protected MvcResult call(String token, HttpMethod method, String url, Object body) {
        return send(request(token, method, url, body));
    }

    protected MockHttpServletRequestBuilder request(String token, HttpMethod method, String url, Object body) {
        MockHttpServletRequestBuilder builder = MockMvcRequestBuilders.request(method, url);
        if (token != null) {
            builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(toJson(body));
        }
        return builder;
    }

    protected MvcResult send(MockHttpServletRequestBuilder builder) {
        try {
            return mvc.perform(builder).andReturn();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    protected JsonNode body(MvcResult result) {
        try {
            return json.readTree(result.getResponse().getContentAsString());
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    protected String toJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    // ----- Request bodies used across tests ------------------------------------

    protected Map<String, Object> customerBody() {
        return Map.of("code", code("C"), "name", "Customer " + unique("c"), "customerType", "RETAILER",
                "billingAddress", "1 Test Street", "state", "Tamil Nadu", "stateCode", "33",
                "creditLimit", 0, "active", true);
    }

    protected Map<String, Object> supplierBody() {
        return Map.of("code", code("S"), "name", "Supplier " + unique("s"), "address", "1 Test Road",
                "state", "Tamil Nadu", "stateCode", "33", "phone", "0452-111111", "active", true);
    }

    protected Map<String, Object> productBody() {
        return Map.of("sku", code("P"), "name", "Product " + unique("p"), "categoryId", categoryId,
                "unitId", pieceUnitId, "packSize", 200, "hsnCode", "2106", "gstRate", 5,
                "sellingPrice", 95, "active", true);
    }

    protected Map<String, Object> materialBody() {
        return Map.of("sku", code("M"), "name", "Material " + unique("m"), "unitId", kgUnitId,
                "reorderLevel", 0, "valuationMethod", "FIFO", "standardCost", 1, "gstRate", 0, "active", true);
    }

    protected Map<String, Object> unitBody() {
        return Map.of("code", code("U").substring(0, 8), "name", "Unit " + unique("u"), "unitType", "COUNT");
    }

    protected Map<String, Object> bomBody() {
        return Map.of("productId", productId, "batchOutputQuantity", 10,
                "items", java.util.List.of(Map.of("itemType", "RAW_MATERIAL", "itemId", rawMaterialId,
                        "quantity", 1, "wastagePercent", 0)));
    }

    protected Map<String, Object> adjustmentBody() {
        return Map.of("itemType", "RAW_MATERIAL", "itemId", rawMaterialId, "quantity", 1,
                "reason", "Permission test");
    }

    protected Map<String, Object> orderBody() {
        return Map.of("customerId", customerId, "orderDate", "2026-11-25",
                "items", java.util.List.of(Map.of("productId", productId, "quantity", 2)));
    }

    protected Map<String, Object> userCreateBody(RoleCode role) {
        String username = unique("nu");
        return Map.of("username", username, "email", username + "@test.local", "fullName", "New user",
                "password", PASSWORD, "roles", java.util.List.of(role.name()));
    }

    /**
     * Creates a SUBMITTED order as a salesman and returns its id. The fixture product is stocked first, so the order
     * can be approved in full. Stock is added with an administrator adjustment.
     */
    protected long createOrderAsSalesman() {
        call(token(RoleCode.ADMIN), HttpMethod.POST, "/api/inventory/adjustments", Map.of("itemType", "FINISHED_PRODUCT",
                "itemId", productId, "quantity", 1000, "reason", "Stock for order tests"));
        MvcResult result = call(token(RoleCode.SALESMAN), HttpMethod.POST, "/api/sales-orders", orderBody());
        return body(result).get("id").asLong();
    }

    /** Creates a SUBMITTED order and approves it as an administrator. Returns its id. */
    protected long createApprovedOrder() {
        long orderId = createOrderAsSalesman();
        status(token(RoleCode.ADMIN), HttpMethod.POST, "/api/sales-orders/" + orderId + "/approve", null);
        return orderId;
    }
}
