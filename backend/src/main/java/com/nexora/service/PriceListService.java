package com.nexora.service;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.pricelist.PriceListDtos.PriceListItemRequest;
import com.nexora.dto.pricelist.PriceListDtos.PriceListRequest;
import com.nexora.dto.pricelist.PriceListDtos.PriceListResponse;
import com.nexora.dto.pricelist.PriceListDtos.PriceListUpdateRequest;
import com.nexora.entity.PriceList;
import com.nexora.entity.PriceListItem;
import com.nexora.entity.Product;
import com.nexora.enums.CustomerType;
import com.nexora.exception.ConflictException;
import com.nexora.exception.FieldValidationException;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.PriceListItemRepository;
import com.nexora.repository.PriceListRepository;
import com.nexora.repository.ProductRepository;
import com.nexora.security.Access;
import com.nexora.util.MasterSpecifications;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dated selling price schedules. Two active lists of the same customer type cannot overlap in time, so every sale date
 * has at most one price per customer type.
 */
@Service
public class PriceListService {

    private final PriceListRepository priceLists;
    private final PriceListItemRepository priceListItems;
    private final ProductRepository products;
    private final MasterReferenceGuard references;
    private final AuditService audit;

    public PriceListService(PriceListRepository priceLists,
                            PriceListItemRepository priceListItems,
                            ProductRepository products,
                            MasterReferenceGuard references,
                            AuditService audit) {
        this.priceLists = priceLists;
        this.priceListItems = priceListItems;
        this.products = products;
        this.references = references;
        this.audit = audit;
    }

    @PreAuthorize(Access.COMMERCIAL_READERS)
    @Transactional(readOnly = true)
    public PageResponse<PriceListResponse> list(String query, CustomerType type, Boolean active, Pageable pageable) {
        Specification<PriceList> spec = MasterSpecifications.<PriceList>textContains(query, "name", "code")
                .and(MasterSpecifications.<PriceList>equalTo("customerType", type))
                .and(MasterSpecifications.<PriceList>activeEquals(active));
        return PageResponse.from(priceLists.findAll(spec, pageable).map(PriceListResponse::from));
    }

    @PreAuthorize(Access.COMMERCIAL_READERS)
    @Transactional(readOnly = true)
    public PriceListResponse get(Long id) {
        return PriceListResponse.from(find(id));
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public PriceListResponse create(PriceListRequest request) {
        String code = MasterRules.code(request.code());
        if (priceLists.existsByCode(code)) {
            throw new ConflictException("Price list code " + code + " already exists.");
        }
        PriceList list = new PriceList();
        list.setCode(code);
        apply(list, request.name(), request.customerType(), request.effectiveFrom(), request.effectiveTo(),
                request.notes(), request.active(), request.items(), null);
        PriceList saved = priceLists.save(list);
        audit.record("PRICE_LIST_CREATED", "PRICE_LIST", String.valueOf(saved.getId()),
                code + " with " + saved.getItems().size() + " prices");
        return PriceListResponse.from(saved);
    }

    /** The code is fixed after creation. Updating replaces all price lines. */
    @PreAuthorize(Access.ADMIN)
    @Transactional
    public PriceListResponse update(Long id, PriceListUpdateRequest request) {
        PriceList list = find(id);
        apply(list, request.name(), request.customerType(), request.effectiveFrom(), request.effectiveTo(),
                request.notes(), request.active(), request.items(), id);
        audit.record("PRICE_LIST_UPDATED", "PRICE_LIST", String.valueOf(id), list.getCode());
        return PriceListResponse.from(list);
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public PriceListResponse setActive(Long id, boolean active) {
        PriceList list = find(id);
        if (active) {
            requireNoOverlap(list, list.getCustomerType(), list.getEffectiveFrom(), list.getEffectiveTo());
        }
        list.setActive(active);
        audit.record(active ? "PRICE_LIST_ACTIVATED" : "PRICE_LIST_DEACTIVATED", "PRICE_LIST", String.valueOf(id),
                list.getCode());
        return PriceListResponse.from(list);
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public void delete(Long id) {
        PriceList list = find(id);
        references.requireUnreferenced(MasterReferenceGuard.Master.PRICE_LIST, id, "Price list " + list.getCode());
        priceLists.delete(list);
        audit.record("PRICE_LIST_DELETED", "PRICE_LIST", String.valueOf(id), list.getCode());
    }

    /**
     * Price for a product on a sale date, for a customer type. A list written for that type wins over an all-customer
     * list, and among lists of equal scope the one that started most recently wins. Empty when no list covers the date.
     */
    @Transactional(readOnly = true)
    public Optional<BigDecimal> resolveUnitPrice(Long productId, CustomerType customerType, LocalDate onDate) {
        return resolveQuote(productId, customerType, onDate).map(PriceQuote::unitPrice);
    }

    /** Price and the list it came from, so the order screen can show where a price comes from. */
    @Transactional(readOnly = true)
    public Optional<PriceQuote> resolveQuote(Long productId, CustomerType customerType, LocalDate onDate) {
        return priceListItems.findActiveForProduct(productId).stream()
                .filter(item -> appliesTo(item.getPriceList(), customerType, onDate))
                .min(Comparator.<PriceListItem, Integer>comparing(item -> item.getPriceList().getCustomerType() == null ? 1 : 0)
                        .thenComparing(item -> item.getPriceList().getEffectiveFrom(), Comparator.reverseOrder()))
                .map(item -> new PriceQuote(item.getUnitPrice(), item.getPriceList().getCode()));
    }

    /** A selling price and the code of the price list it came from. */
    public record PriceQuote(BigDecimal unitPrice, String priceListCode) {
    }

    private static boolean appliesTo(PriceList list, CustomerType customerType, LocalDate onDate) {
        boolean typeMatches = list.getCustomerType() == null || list.getCustomerType() == customerType;
        boolean started = !list.getEffectiveFrom().isAfter(onDate);
        boolean notEnded = list.getEffectiveTo() == null || !list.getEffectiveTo().isBefore(onDate);
        return typeMatches && started && notEnded;
    }

    private void apply(PriceList list, String name, CustomerType type, LocalDate from, LocalDate to, String notes,
                       Boolean active, List<PriceListItemRequest> lines, Long selfId) {
        if (to != null && to.isBefore(from)) {
            throw new FieldValidationException("effectiveTo", "must not be before the start date");
        }
        boolean willBeActive = active == null ? list.isActive() || list.getId() == null : active;
        if (willBeActive) {
            requireNoOverlap(list, type, from, to);
        }

        Set<Long> seen = new HashSet<>();
        List<PriceListItem> newLines = new java.util.ArrayList<>();
        for (PriceListItemRequest line : lines) {
            if (!seen.add(line.productId())) {
                throw new FieldValidationException("items", "a product appears more than once in this price list");
            }
            Product product = products.findById(line.productId())
                    .orElseThrow(() -> new FieldValidationException("items", "product " + line.productId() + " does not exist"));
            if (!product.isActive()) {
                throw new FieldValidationException("items", product.getSku() + " is inactive");
            }
            PriceListItem item = new PriceListItem();
            item.setPriceList(list);
            item.setProduct(product);
            item.setUnitPrice(line.unitPrice());
            newLines.add(item);
        }

        list.setName(name.trim());
        list.setCustomerType(type);
        list.setEffectiveFrom(from);
        list.setEffectiveTo(to);
        list.setNotes(notes == null || notes.isBlank() ? null : notes.trim());
        if (active != null) {
            list.setActive(active);
        }
        // Replace the lines. Flush the removals first, so re-adding a product does not collide with its old row.
        list.getItems().clear();
        priceLists.saveAndFlush(list);
        list.getItems().addAll(newLines);
        priceLists.saveAndFlush(list);
    }

    private void requireNoOverlap(PriceList self, CustomerType type, LocalDate from, LocalDate to) {
        for (PriceList other : priceLists.findByActiveTrue()) {
            if (self != null && other.getId() != null && other.getId().equals(self.getId())) {
                continue;
            }
            if (other.getCustomerType() != type) {
                continue;
            }
            if (overlaps(from, to, other.getEffectiveFrom(), other.getEffectiveTo())) {
                throw new ConflictException("The dates overlap with active price list " + other.getCode()
                        + ". Set different dates or deactivate that list first.");
            }
        }
    }

    /** Two date ranges overlap. A missing end date means the range is open-ended. */
    static boolean overlaps(LocalDate fromA, LocalDate toA, LocalDate fromB, LocalDate toB) {
        boolean aStartsBeforeBEnds = toB == null || !fromA.isAfter(toB);
        boolean bStartsBeforeAEnds = toA == null || !fromB.isAfter(toA);
        return aStartsBeforeBEnds && bStartsBeforeAEnds;
    }

    private PriceList find(Long id) {
        return priceLists.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Price list " + id + " was not found."));
    }
}