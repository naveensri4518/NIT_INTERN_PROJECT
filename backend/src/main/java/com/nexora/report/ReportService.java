package com.nexora.report;

import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Builds reports from database records. Each request runs its queries in a read-only transaction, so every figure in a
 * report comes from one consistent view of the database.
 */
@Service
public class ReportService {

    private final SalesReports sales;
    private final GstReports gst;
    private final PurchaseReports purchases;
    private final StockReports stock;
    private final ProductionReports production;

    public ReportService(SalesReports sales, GstReports gst, PurchaseReports purchases, StockReports stock,
                         ProductionReports production) {
        this.sales = sales;
        this.gst = gst;
        this.purchases = purchases;
        this.stock = stock;
        this.production = production;
    }

    /** One entry of the report list. */
    public record CatalogueEntry(String id, String title, String category, String description, List<String> filters) {
    }

    public List<CatalogueEntry> catalogue() {
        return java.util.Arrays.stream(ReportType.values())
                .map(type -> new CatalogueEntry(type.slug(), type.title(), type.category(), type.description(),
                        type.filterLabels()))
                .toList();
    }

    @Transactional(readOnly = true)
    public Report.Document run(ReportType type, ReportFilter filter) {
        Report.Built built = switch (type) {
            case MONTHLY_SALES_REGISTER -> sales.monthlySalesRegister(filter);
            case CUSTOMER_SALES -> sales.customerSales(filter);
            case PRODUCT_SALES -> sales.productSales(filter);
            case GST_OUTWARD_SUMMARY -> gst.gstOutwardSummary(filter);
            case PURCHASE_REGISTER -> purchases.purchaseRegister(filter);
            case RAW_MATERIAL_STOCK -> stock.stockSummary(StockReports.Kind.RAW, filter);
            case PACKAGING_STOCK -> stock.stockSummary(StockReports.Kind.PACKAGING, filter);
            case FINISHED_GOODS_STOCK -> stock.stockSummary(StockReports.Kind.FINISHED, filter);
            case STOCK_LEDGER -> stock.stockLedger(filter);
            case PRODUCTION_REPORT -> production.productionReport(filter);
            case CONSUMPTION_VARIANCE -> production.plannedVersusActual(filter);
            case YIELD_WASTAGE -> production.yieldAndWastage(filter);
            case COST_PER_PACKET -> production.costPerPacket(filter);
            case CUSTOMER_COLLECTIONS -> sales.collections(filter);
            case OUTSTANDING_RECEIVABLES -> sales.outstandingReceivables(filter);
            case RECEIVABLES_AGEING -> sales.receivablesAgeing(filter);
        };
        List<String> notes = new java.util.ArrayList<>(built.notes());
        notes.add(0, "Figures are read from the database when this report is run. They are not typed in or estimated.");
        return new Report.Document(type.slug(), type.title(), type.description(), filter.describe(type),
                built.sections(), notes, Instant.now());
    }
}
