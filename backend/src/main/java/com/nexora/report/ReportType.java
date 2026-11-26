package com.nexora.report;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The reports the system offers. slug is the stable identifier used in URLs. filters lists the filters each report
 * uses. A filter that is not listed for a report is ignored by it.
 */
public enum ReportType {

    MONTHLY_SALES_REGISTER("sales-register", "Monthly sales register", "Sales",
            "Invoices and credit notes by month, with tax split by CGST, SGST and IGST.",
            FilterKind.DATE_RANGE, FilterKind.CUSTOMER, FilterKind.TRANSACTION_TYPE),
    CUSTOMER_SALES("customer-sales", "Customer-wise sales", "Sales",
            "Invoiced and credited value for each customer.",
            FilterKind.DATE_RANGE, FilterKind.CUSTOMER),
    PRODUCT_SALES("product-sales", "Product-wise sales", "Sales",
            "Quantity and value invoiced and credited for each finished product.",
            FilterKind.DATE_RANGE, FilterKind.CUSTOMER, FilterKind.PRODUCT),
    GST_OUTWARD_SUMMARY("gst-outward-summary", "GST outward supply summary", "GST",
            "Outward supplies by category and rate, the GSTR-3B 3.1(a) totals, and the HSN summary. Mapped to the "
                    + "GSTR-1 and GSTR-3B tables. Not a filed return.",
            FilterKind.DATE_RANGE, FilterKind.CUSTOMER),
    PURCHASE_REGISTER("purchase-register", "Purchase register", "Purchases",
            "Received purchases with the supplier and each material line.",
            FilterKind.DATE_RANGE, FilterKind.SUPPLIER, FilterKind.TRANSACTION_TYPE),
    RAW_MATERIAL_STOCK("raw-material-stock", "Raw material stock summary", "Stock",
            "Opening, movements and closing quantity and weighted average value of each raw material.",
            FilterKind.DATE_RANGE),
    PACKAGING_STOCK("packaging-stock", "Packaging stock summary", "Stock",
            "Opening, movements and closing quantity and weighted average value of each packaging item.",
            FilterKind.DATE_RANGE),
    FINISHED_GOODS_STOCK("finished-goods-stock", "Finished goods stock summary", "Stock",
            "Opening, movements and closing quantity of each finished product.",
            FilterKind.DATE_RANGE, FilterKind.PRODUCT),
    STOCK_LEDGER("stock-ledger", "Stock ledger", "Stock",
            "Every stock movement in the period with the running balance of its item.",
            FilterKind.DATE_RANGE, FilterKind.PRODUCT, FilterKind.TRANSACTION_TYPE),
    PRODUCTION_REPORT("production-report", "Production report", "Production",
            "Completed production runs with expected and good output and yield variance.",
            FilterKind.DATE_RANGE, FilterKind.PRODUCT),
    CONSUMPTION_VARIANCE("planned-vs-actual-consumption", "Planned versus actual consumption", "Production",
            "Planned and actual material issued for each run, with the variance, and totals by material.",
            FilterKind.DATE_RANGE, FilterKind.PRODUCT, FilterKind.TRANSACTION_TYPE),
    YIELD_WASTAGE("yield-and-wastage", "Yield and wastage report", "Production",
            "Yield of each product, and damaged quantity as a share of the material issued.",
            FilterKind.DATE_RANGE, FilterKind.PRODUCT),
    COST_PER_PACKET("cost-per-packet", "Cost per packet report", "Costing",
            "Run cost, cost per packet and margin for each costed run, with totals by product.",
            FilterKind.DATE_RANGE, FilterKind.PRODUCT),
    CUSTOMER_COLLECTIONS("customer-collections", "Customer collections", "Receivables",
            "Payments received in the period by customer and by mode, with the amount applied to invoices and the "
                    + "advance held.",
            FilterKind.DATE_RANGE, FilterKind.CUSTOMER, FilterKind.TRANSACTION_TYPE),
    OUTSTANDING_RECEIVABLES("outstanding-receivables", "Outstanding receivables", "Receivables",
            "Open invoices as of a date, after credit notes and active payments.",
            FilterKind.AS_OF, FilterKind.CUSTOMER),
    RECEIVABLES_AGEING("receivables-ageing", "Receivables ageing", "Receivables",
            "Outstanding balance by customer, grouped by days past the due date, as of a date.",
            FilterKind.AS_OF, FilterKind.CUSTOMER);

    /** Filters a report can use. */
    public enum FilterKind {
        DATE_RANGE("Date range"),
        AS_OF("As-of date"),
        CUSTOMER("Customer"),
        PRODUCT("Product"),
        SUPPLIER("Supplier"),
        TRANSACTION_TYPE("Transaction type");

        private final String label;

        FilterKind(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private final String slug;
    private final String title;
    private final String category;
    private final String description;
    private final Set<FilterKind> filters;

    ReportType(String slug, String title, String category, String description, FilterKind first,
               FilterKind... rest) {
        this.slug = slug;
        this.title = title;
        this.category = category;
        this.description = description;
        this.filters = java.util.EnumSet.of(first, rest);
    }

    public String slug() {
        return slug;
    }

    public String title() {
        return title;
    }

    public String category() {
        return category;
    }

    public String description() {
        return description;
    }

    public Set<FilterKind> filters() {
        return filters;
    }

    public static ReportType fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(type -> type.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new com.nexora.exception.ResourceNotFoundException("Report " + slug + " does not exist."));
    }

    /** Filter labels for the catalogue, in display order. */
    public List<String> filterLabels() {
        return filters.stream().map(FilterKind::label).collect(Collectors.toList());
    }
}
