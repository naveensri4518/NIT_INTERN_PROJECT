package com.nexora.controller;

import com.nexora.report.ReportExporter;
import com.nexora.report.ReportExporter.Format;
import com.nexora.report.ReportFilter;
import com.nexora.report.ReportService;
import com.nexora.report.ReportService.CatalogueEntry;
import com.nexora.report.ReportType;
import com.nexora.report.Report;
import com.nexora.security.Access;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Management reports. Every endpoint is read-only. Reports are built from the database at request time, and exports
 * are generated from the same data as the screen.
 */
@RestController
@RequestMapping("/api/reports")
@PreAuthorize(Access.REPORT_READERS)
public class ReportController {

    private final ReportService reports;
    private final ReportExporter exporter;

    public ReportController(ReportService reports, ReportExporter exporter) {
        this.reports = reports;
        this.exporter = exporter;
    }

    /** The reports available, with the filters each one uses. */
    @GetMapping
    public List<CatalogueEntry> catalogue() {
        return reports.catalogue();
    }

    @GetMapping("/{slug}")
    public Report.Document run(@PathVariable String slug, @RequestParam(required = false) LocalDate from,
                               @RequestParam(required = false) LocalDate to,
                               @RequestParam(required = false) Long customerId,
                               @RequestParam(required = false) Long productId,
                               @RequestParam(required = false) Long supplierId,
                               @RequestParam(required = false) String transactionType) {
        return reports.run(ReportType.fromSlug(slug), filter(from, to, customerId, productId, supplierId, transactionType));
    }

    @GetMapping("/{slug}/export")
    public ResponseEntity<byte[]> export(@PathVariable String slug,
                                         @RequestParam(defaultValue = "xlsx") String format,
                                         @RequestParam(required = false) LocalDate from,
                                         @RequestParam(required = false) LocalDate to,
                                         @RequestParam(required = false) Long customerId,
                                         @RequestParam(required = false) Long productId,
                                         @RequestParam(required = false) Long supplierId,
                                         @RequestParam(required = false) String transactionType) {
        ReportType type = ReportType.fromSlug(slug);
        Format exportFormat = Format.parse(format);
        Report.Document document = reports.run(type,
                filter(from, to, customerId, productId, supplierId, transactionType));
        String fileName = slug + "-" + document.generatedAt().toString().substring(0, 10) + "." + exportFormat.extension();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
                .contentType(MediaType.parseMediaType(exportFormat.mediaType()))
                .body(exporter.export(document, exportFormat));
    }

    private static ReportFilter filter(LocalDate from, LocalDate to, Long customerId, Long productId, Long supplierId,
                                       String transactionType) {
        return new ReportFilter(from, to, customerId, productId, supplierId, transactionType);
    }
}
