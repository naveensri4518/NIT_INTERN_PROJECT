package com.nexora.service;

import com.nexora.dto.sales.SalesOrderDtos.ProductQuoteResponse;
import com.nexora.entity.Customer;
import com.nexora.entity.Product;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.CustomerRepository;
import com.nexora.repository.ProductRepository;
import com.nexora.security.Access;
import com.nexora.service.PriceListService.PriceQuote;
import com.nexora.util.MasterSpecifications;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Product search for order entry. Each product comes with the selling price for the chosen customer and the stock that
 * can still be promised. The price is the one the order will use on submission.
 */
@Service
public class SalesCatalogService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private final ProductRepository products;
    private final CustomerRepository customers;
    private final PriceListService priceLists;
    private final StockAvailabilityService availability;

    public SalesCatalogService(ProductRepository products,
                               CustomerRepository customers,
                               PriceListService priceLists,
                               StockAvailabilityService availability) {
        this.products = products;
        this.customers = customers;
        this.priceLists = priceLists;
        this.availability = availability;
    }

    @PreAuthorize(Access.COMMERCIAL_READERS)
    @Transactional(readOnly = true)
    public List<ProductQuoteResponse> search(Long customerId, String query, int limit) {
        Customer customer = customers.findById(customerId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer " + customerId + " was not found."));
        LocalDate today = LocalDate.now(BUSINESS_ZONE);
        return products.findAll(MasterSpecifications.<Product>textContains(query, "sku", "name")
                        .and(MasterSpecifications.<Product>activeEquals(true)),
                        PageRequest.of(0, limit, Sort.by("sku")))
                .map(product -> quote(product, customer, today))
                .getContent();
    }

    private ProductQuoteResponse quote(Product product, Customer customer, LocalDate today) {
        PriceQuote quote = priceLists.resolveQuote(product.getId(), customer.getCustomerType(), today)
                .orElseGet(() -> new PriceQuote(product.getSellingPrice(), null));
        BigDecimal available = availability.available(product.getId(), null);
        return new ProductQuoteResponse(
                product.getId(),
                product.getSku(),
                product.getName(),
                product.getUnit().getCode(),
                product.getPackSize(),
                product.getGstRate(),
                quote.unitPrice(),
                quote.priceListCode() == null ? "PRODUCT_MASTER" : "PRICE_LIST " + quote.priceListCode(),
                available,
                available.signum() > 0);
    }
}