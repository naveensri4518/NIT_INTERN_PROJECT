package com.nexora.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nexora.exception.BusinessRuleException;
import com.nexora.report.ReportExporter.Format;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Export formats: CSV escaping, valid Excel and PDF files, Indian digit grouping, and sheet names. */
class ReportExporterTest {

    private final ReportExporter exporter = new ReportExporter();

    private static Report.Document document() {
        var columns = List.of(new Report.Column("Customer", Report.Kind.TEXT),
                new Report.Column("Invoice total", Report.Kind.MONEY),
                new Report.Column("Date", Report.Kind.DATE));
        List<List<Object>> rows = List.of(
                Arrays.asList("Sharma, Stores \"North\"", new BigDecimal("123456.5"), LocalDate.of(2026, 11, 20)),
                Arrays.asList("Kumar", new BigDecimal("7875.00"), null));
        Report.Section section = new Report.Section("Sales", "A note", columns, rows,
                Report.totals(columns, rows, 1));
        return new Report.Document("sales-register", "Monthly sales register", "Description",
                Map.of("Period", "2026-04-01 to 2026-11-25"), List.of(section), List.of("A note for the report"),
                Instant.parse("2026-11-25T06:00:00Z"));
    }

    @Test
    void csvQuotesFieldsWithCommasAndQuotesAndKeepsFullPrecision() {
        String csv = new String(exporter.export(document(), Format.CSV), StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("\uFEFF"), "CSV starts with a byte order mark for spreadsheet software");
        assertTrue(csv.contains("\"Sharma, Stores \"\"North\"\"\""), "fields with commas and quotes are escaped");
        assertTrue(csv.contains("123456.5"), "numbers are written without grouping so they stay numeric");
        assertTrue(csv.contains("Total"), "the total row is written");
    }

    @Test
    void excelFileIsAnOoxmlWorkbook() {
        byte[] bytes = exporter.export(document(), Format.XLSX);
        // An .xlsx file is a zip archive, so it starts with "PK".
        assertEquals('P', bytes[0]);
        assertEquals('K', bytes[1]);
    }

    @Test
    void pdfFileStartsWithThePdfSignature() {
        byte[] bytes = exporter.export(document(), Format.PDF);
        assertEquals("%PDF", new String(bytes, 0, 4, StandardCharsets.US_ASCII));
    }

    @Test
    void pdfAmountsUseIndianGroupingAndTwoDecimals() {
        assertEquals("1,23,456.50", ReportExporter.pdfText(new BigDecimal("123456.5"), Report.Kind.MONEY));
        assertEquals("7,875.00", ReportExporter.pdfText(new BigDecimal("7875"), Report.Kind.MONEY));
        assertEquals("—", ReportExporter.pdfText(null, Report.Kind.MONEY));
    }

    @Test
    void sheetNamesStayWithinExcelLimitsAndAreUnique() {
        HashSet<String> taken = new HashSet<>();
        String first = ReportExporter.uniqueSheetName("Outward supplies by GSTR-1 table: a very long title", taken);
        taken.add(first);
        String second = ReportExporter.uniqueSheetName("Outward supplies by GSTR-1 table: a very long title", taken);
        assertTrue(first.length() <= 31 && second.length() <= 31);
        assertTrue(!first.equals(second));
        assertTrue(!first.contains(":"));
    }

    @Test
    void unknownFormatIsRefused() {
        assertThrows(BusinessRuleException.class, () -> Format.parse("docx"));
    }
}
