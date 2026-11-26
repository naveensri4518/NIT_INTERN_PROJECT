package com.nexora.report;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.nexora.exception.BusinessRuleException;
import com.nexora.util.IndianFormat;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CreationHelper;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Sheet;
import org.springframework.stereotype.Component;

/**
 * Exports a report as CSV, Excel (one sheet per section) or PDF. All three formats are written from the same
 * document, so they show the same figures. The export does not recalculate anything.
 */
@Component
public class ReportExporter {

    /** Export formats, with the file extension and media type of each. */
    public enum Format {
        CSV("csv", "text/csv; charset=UTF-8"),
        XLSX("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
        PDF("pdf", "application/pdf");

        private final String extension;
        private final String mediaType;

        Format(String extension, String mediaType) {
            this.extension = extension;
            this.mediaType = mediaType;
        }

        public String extension() {
            return extension;
        }

        public String mediaType() {
            return mediaType;
        }

        public static Format parse(String value) {
            for (Format format : values()) {
                if (format.extension.equalsIgnoreCase(value)) {
                    return format;
                }
            }
            throw new BusinessRuleException("Unknown export format " + value + ". Use csv, xlsx or pdf.");
        }
    }

    private static final DateTimeFormatter DATE_PDF = DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("dd-MMM-yyyy HH:mm", Locale.ENGLISH);

    public byte[] export(Report.Document document, Format format) {
        return switch (format) {
            case CSV -> csv(document);
            case XLSX -> xlsx(document);
            case PDF -> pdf(document);
        };
    }

    // ----- CSV -----------------------------------------------------------------

    byte[] csv(Report.Document doc) {
        StringBuilder out = new StringBuilder();
        line(out, "Report", doc.title());
        line(out, "Description", doc.description());
        line(out, "Generated (IST)", TIMESTAMP.format(doc.generatedAt().atZone(java.time.ZoneId.of("Asia/Kolkata"))));
        for (Map.Entry<String, String> filter : doc.filters().entrySet()) {
            line(out, filter.getKey(), filter.getValue());
        }
        for (String note : doc.notes()) {
            line(out, "Note", note);
        }
        for (Report.Section section : doc.sections()) {
            out.append("\r\n");
            line(out, "Section", section.title());
            if (section.note() != null) {
                line(out, "Section note", section.note());
            }
            List<Report.Column> columns = section.columns();
            out.append(columns.stream().map(c -> escape(c.label())).reduce((a, b) -> a + "," + b).orElse("")).append("\r\n");
            for (List<Object> row : section.rows()) {
                csvRow(out, columns, row);
            }
            if (section.totals() != null) {
                csvRow(out, columns, section.totals());
            }
        }
        // A BOM lets Excel open the file with the right encoding for the rupee and dash characters.
        byte[] body = out.toString().getBytes(StandardCharsets.UTF_8);
        byte[] withBom = new byte[body.length + 3];
        withBom[0] = (byte) 0xEF;
        withBom[1] = (byte) 0xBB;
        withBom[2] = (byte) 0xBF;
        System.arraycopy(body, 0, withBom, 3, body.length);
        return withBom;
    }

    private static void csvRow(StringBuilder out, List<Report.Column> columns, List<Object> row) {
        for (int i = 0; i < columns.size(); i++) {
            if (i > 0) {
                out.append(',');
            }
            out.append(escape(plain(row.get(i), columns.get(i).kind())));
        }
        out.append("\r\n");
    }

    private static void line(StringBuilder out, String key, String value) {
        out.append(escape(key)).append(',').append(escape(value == null ? "" : value)).append("\r\n");
    }

    /** RFC 4180 escaping: quote the field when it holds a comma, a quote or a line break, and double the quotes. */
    static String escape(String value) {
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    /** Plain value for CSV. Numbers keep full precision so spreadsheets can total them. */
    static String plain(Object value, Report.Kind kind) {
        if (value == null) {
            return "";
        }
        if (value instanceof BigDecimal decimal) {
            return decimal.toPlainString();
        }
        if (value instanceof LocalDate date) {
            return date.toString();
        }
        return value.toString();
    }

    // ----- Excel ---------------------------------------------------------------

    byte[] xlsx(Report.Document doc) {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles styles = new Styles(workbook);
            Sheet summary = workbook.createSheet("Summary");
            int r = 0;
            r = textRow(summary, r, doc.title(), styles.bold);
            r = textRow(summary, r, doc.description(), null);
            r = textRow(summary, r, "Generated (IST): " + TIMESTAMP.format(doc.generatedAt().atZone(java.time.ZoneId.of("Asia/Kolkata"))), null);
            for (Map.Entry<String, String> filter : doc.filters().entrySet()) {
                r = textRow(summary, r, filter.getKey() + ": " + filter.getValue(), null);
            }
            r++;
            for (String note : doc.notes()) {
                r = textRow(summary, r, note, null);
            }
            summary.setColumnWidth(0, 120 * 256);

            Set<String> names = new HashSet<>(Set.of("Summary"));
            for (Report.Section section : doc.sections()) {
                Sheet sheet = workbook.createSheet(uniqueSheetName(section.title(), names));
                names.add(sheet.getSheetName());
                int row = 0;
                row = textRow(sheet, row, section.title(), styles.bold);
                if (section.note() != null) {
                    row = textRow(sheet, row, section.note(), styles.italic);
                }
                row++;
                Row header = sheet.createRow(row++);
                for (int c = 0; c < section.columns().size(); c++) {
                    Cell cell = header.createCell(c);
                    cell.setCellValue(section.columns().get(c).label());
                    cell.setCellStyle(styles.header);
                }
                for (List<Object> values : section.rows()) {
                    row = excelRow(sheet, row, section.columns(), values, styles, null);
                }
                if (section.totals() != null) {
                    row = excelRow(sheet, row, section.columns(), section.totals(), styles, styles.bold);
                }
                for (int c = 0; c < section.columns().size(); c++) {
                    sheet.autoSizeColumn(c);
                    if (sheet.getColumnWidth(c) > 60 * 256) {
                        sheet.setColumnWidth(c, 60 * 256);
                    }
                }
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("The Excel export could not be written", ex);
        }
    }

    private static int excelRow(Sheet sheet, int rowIndex, List<Report.Column> columns, List<Object> values,
                                Styles styles, CellStyle override) {
        Row row = sheet.createRow(rowIndex);
        for (int c = 0; c < columns.size(); c++) {
            Cell cell = row.createCell(c);
            Object value = values.get(c);
            Report.Kind kind = columns.get(c).kind();
            if (value == null) {
                cell.setBlank();
            } else if (value instanceof BigDecimal decimal) {
                cell.setCellValue(decimal.doubleValue());
                cell.setCellStyle(override != null ? override : styles.number(kind));
            } else if (value instanceof Number number) {
                cell.setCellValue(number.doubleValue());
                cell.setCellStyle(override != null ? override : styles.number(kind));
            } else if (value instanceof LocalDate date) {
                cell.setCellValue(date);
                cell.setCellStyle(override != null ? override : styles.date);
            } else {
                cell.setCellValue(value.toString());
                if (override != null) {
                    cell.setCellStyle(override);
                }
            }
        }
        return rowIndex + 1;
    }

    private static int textRow(Sheet sheet, int rowIndex, String text, CellStyle style) {
        Row row = sheet.createRow(rowIndex);
        Cell cell = row.createCell(0);
        cell.setCellValue(text == null ? "" : text);
        if (style != null) {
            cell.setCellStyle(style);
        }
        return rowIndex + 1;
    }

    /** Sheet names are at most 31 characters, cannot contain []:*?/\ and must be unique in the workbook. */
    static String uniqueSheetName(String title, Set<String> taken) {
        String base = title.replaceAll("[\\[\\]:*?/\\\\]", " ").trim();
        if (base.length() > 28) {
            base = base.substring(0, 28);
        }
        String name = base;
        int suffix = 2;
        while (taken.contains(name)) {
            name = base + " " + suffix++;
        }
        return name;
    }

    /** Cell styles shared across one workbook. */
    private static final class Styles {
        final CellStyle bold;
        final CellStyle italic;
        final CellStyle header;
        final CellStyle date;
        private final CellStyle money;
        private final CellStyle quantity;
        private final CellStyle integer;
        private final CellStyle percent;

        Styles(XSSFWorkbook workbook) {
            org.apache.poi.ss.usermodel.Font boldFont = workbook.createFont();
            boldFont.setBold(true);
            org.apache.poi.ss.usermodel.Font italicFont = workbook.createFont();
            italicFont.setItalic(true);
            CreationHelper helper = workbook.getCreationHelper();

            bold = workbook.createCellStyle();
            bold.setFont(boldFont);
            italic = workbook.createCellStyle();
            italic.setFont(italicFont);
            header = workbook.createCellStyle();
            header.setFont(boldFont);
            header.setWrapText(true);
            date = workbook.createCellStyle();
            date.setDataFormat(helper.createDataFormat().getFormat("dd-mmm-yyyy"));
            money = workbook.createCellStyle();
            money.setDataFormat(helper.createDataFormat().getFormat("#,##0.00"));
            quantity = workbook.createCellStyle();
            quantity.setDataFormat(helper.createDataFormat().getFormat("#,##0.000"));
            integer = workbook.createCellStyle();
            integer.setDataFormat(helper.createDataFormat().getFormat("0"));
            percent = workbook.createCellStyle();
            percent.setDataFormat(helper.createDataFormat().getFormat("0.00"));
        }

        CellStyle number(Report.Kind kind) {
            return switch (kind) {
                case MONEY -> money;
                case QUANTITY -> quantity;
                case INTEGER -> integer;
                case PERCENT -> percent;
                default -> null;
            };
        }
    }

    // ----- PDF -----------------------------------------------------------------

    byte[] pdf(Report.Document doc) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document pdf = new Document(PageSize.A4.rotate(), 36, 36, 40, 40);
        try {
            PdfWriter.getInstance(pdf, out);
            pdf.open();
            Font title = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14);
            Font heading = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11);
            Font small = FontFactory.getFont(FontFactory.HELVETICA, 8);
            Font smallBold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8);
            Font note = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 8);

            pdf.add(new Paragraph(doc.title(), title));
            pdf.add(new Paragraph(doc.description(), small));
            pdf.add(new Paragraph("Generated (IST): " + TIMESTAMP.format(doc.generatedAt().atZone(java.time.ZoneId.of("Asia/Kolkata"))), small));
            for (Map.Entry<String, String> filter : doc.filters().entrySet()) {
                pdf.add(new Paragraph(filter.getKey() + ": " + filter.getValue(), small));
            }
            pdf.add(new Paragraph(" ", small));
            for (String text : doc.notes()) {
                pdf.add(new Paragraph(text, note));
            }
            for (Report.Section section : doc.sections()) {
                pdf.add(new Paragraph(" ", small));
                pdf.add(new Paragraph(section.title(), heading));
                if (section.note() != null) {
                    pdf.add(new Paragraph(section.note(), note));
                }
                pdf.add(table(section, small, smallBold));
            }
            pdf.close();
        } catch (com.lowagie.text.DocumentException ex) {
            throw new IllegalStateException("The PDF export could not be written", ex);
        }
        return out.toByteArray();
    }

    private static PdfPTable table(Report.Section section, Font body, Font bold) {
        List<Report.Column> columns = section.columns();
        PdfPTable table = new PdfPTable(columns.size());
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        float[] widths = new float[columns.size()];
        for (int c = 0; c < columns.size(); c++) {
            // Text columns get more room, so names and descriptions wrap less than numbers do.
            int longest = columns.get(c).label().length();
            for (List<Object> row : section.rows()) {
                longest = Math.max(longest, Math.min(40, pdfText(row.get(c), columns.get(c).kind()).length()));
            }
            widths[c] = Math.max(6, Math.min(longest, 40));
        }
        table.setWidths(widths);
        for (Report.Column column : columns) {
            table.addCell(cell(column.label(), bold, Element.ALIGN_LEFT, true));
        }
        for (List<Object> row : section.rows()) {
            addRow(table, columns, row, body, false);
        }
        if (section.totals() != null) {
            addRow(table, columns, section.totals(), bold, true);
        }
        return table;
    }

    private static void addRow(PdfPTable table, List<Report.Column> columns, List<Object> row, Font font, boolean total) {
        for (int c = 0; c < columns.size(); c++) {
            Report.Kind kind = columns.get(c).kind();
            int align = switch (kind) {
                case MONEY, QUANTITY, INTEGER, PERCENT -> Element.ALIGN_RIGHT;
                default -> Element.ALIGN_LEFT;
            };
            table.addCell(cell(pdfText(row.get(c), kind), font, align, total));
        }
    }

    private static PdfPCell cell(String text, Font font, int align, boolean shaded) {
        PdfPCell cell = new PdfPCell(new Paragraph(text, font));
        cell.setHorizontalAlignment(align);
        cell.setPadding(3);
        if (shaded) {
            cell.setBackgroundColor(new java.awt.Color(235, 235, 235));
        }
        return cell;
    }

    /** Formatted value for the PDF, with Indian digit grouping. */
    static String pdfText(Object value, Report.Kind kind) {
        if (value == null) {
            return "—";
        }
        if (value instanceof BigDecimal decimal) {
            int places = switch (kind) {
                case QUANTITY -> 3;
                case INTEGER -> 0;
                default -> 2;
            };
            return IndianFormat.decimal(decimal, places);
        }
        if (value instanceof LocalDate date) {
            return DATE_PDF.format(date);
        }
        if (value instanceof Number number) {
            return number.toString();
        }
        return value.toString();
    }
}
