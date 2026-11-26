package com.nexora.service;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.nexora.config.CompanyProperties;
import com.nexora.entity.Invoice;
import com.nexora.entity.InvoiceItem;
import com.nexora.enums.InvoiceStatus;
import com.nexora.enums.SupplyType;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.InvoiceRepository;
import com.nexora.security.Access;
import com.nexora.util.AmountInWords;
import com.nexora.util.IndianFormat;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Renders a posted invoice as an A4 PDF. The document carries the same figures as the stored invoice. It does not
 * recalculate anything, so the PDF always matches the record.
 */
@Service
public class InvoicePdfService {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MMM-yyyy");
    private static final Color HEADER_FILL = new Color(245, 245, 244);
    private static final Color RULE = new Color(180, 180, 180);
    private static final Color CANCELLED_RED = new Color(190, 18, 60);

    private final InvoiceRepository invoices;
    private final InvoiceBalanceService balances;
    private final CompanyProperties company;

    public InvoicePdfService(InvoiceRepository invoices, InvoiceBalanceService balances, CompanyProperties company) {
        this.invoices = invoices;
        this.balances = balances;
        this.company = company;
    }

    @PreAuthorize(Access.INVOICE_READERS)
    @Transactional(readOnly = true)
    public byte[] render(Long invoiceId) {
        Invoice invoice = invoices.findById(invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice " + invoiceId + " was not found."));
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Document document = new Document(PageSize.A4, 36, 36, 36, 40);
            PdfWriter.getInstance(document, out);
            document.open();
            writeInvoice(document, invoice);
            document.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Could not render invoice " + invoice.getInvoiceNo(), ex);
        }
    }

    private void writeInvoice(Document document, Invoice invoice) throws Exception {
        Font title = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16);
        Font bold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9);
        Font normal = FontFactory.getFont(FontFactory.HELVETICA, 9);
        Font small = FontFactory.getFont(FontFactory.HELVETICA, 7.5f);
        Font smallBold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7.5f);

        boolean cancelled = invoice.getStatus() == InvoiceStatus.CANCELLED;
        if (cancelled) {
            Paragraph banner = new Paragraph("CANCELLED: " + invoice.getCancelReason(),
                    FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, CANCELLED_RED));
            banner.setAlignment(Element.ALIGN_CENTER);
            document.add(banner);
        }
        Paragraph heading = new Paragraph("TAX INVOICE", title);
        heading.setAlignment(Element.ALIGN_CENTER);
        heading.setSpacingAfter(8);
        document.add(heading);

        // Seller block.
        document.add(line(company.name(), FontFactory.getFont(FontFactory.HELVETICA_BOLD, 13)));
        document.add(line(company.address(), normal));
        document.add(line("GSTIN: " + company.gstin() + "    State: " + company.stateName() + " (" + company.stateCode() + ")", normal));
        document.add(spacer(8));

        // Invoice and buyer details side by side.
        PdfPTable top = new PdfPTable(new float[]{1.1f, 1f});
        top.setWidthPercentage(100);
        top.addCell(noBorderCell(
                labelValue("Bill to", invoice.getBuyerName(), bold, normal)
                        + "\n" + (invoice.getBuyerBillingAddress() == null ? "" : invoice.getBuyerBillingAddress())
                        + "\nGSTIN: " + (invoice.getCustomerGstin() == null ? "Unregistered" : invoice.getCustomerGstin())
                        + "\nState: " + invoice.getBuyerStateName() + " (" + invoice.getPlaceOfSupply() + ")",
                normal, bold));
        PdfPTable meta = new PdfPTable(new float[]{1.2f, 1f});
        metaRow(meta, "Invoice no.", invoice.getInvoiceNo(), bold, normal);
        metaRow(meta, "Financial year", invoice.getFinancialYear(), bold, normal);
        metaRow(meta, "Invoice date", DATE.format(invoice.getInvoiceDate()), bold, normal);
        metaRow(meta, "Due date", DATE.format(invoice.getDueDate()), bold, normal);
        metaRow(meta, "Place of supply", invoice.getPlaceOfSupplyName() + " (" + invoice.getPlaceOfSupply() + ")", bold, normal);
        metaRow(meta, "Supply", invoice.getSupplyType() == SupplyType.INTRA_STATE ? "Intra-state (CGST + SGST)" : "Inter-state (IGST)", bold, normal);
        PdfPCell metaCell = new PdfPCell(meta);
        metaCell.setBorder(Rectangle.NO_BORDER);
        top.addCell(metaCell);
        top.setSpacingAfter(10);
        document.add(top);

        // Line items.
        boolean intra = invoice.getSupplyType() == SupplyType.INTRA_STATE;
        float[] widths = {0.35f, 2.6f, 0.8f, 0.6f, 0.8f, 1f, 0.65f, 0.8f, 0.8f, 0.8f, 1f};
        PdfPTable items = new PdfPTable(widths);
        items.setWidthPercentage(100);
        items.setHeaderRows(1);
        for (String head : new String[]{"Sl", "Description", "HSN", "Qty", "Rate", "Taxable", "GST %", "CGST", "SGST", "IGST", "Amount"}) {
            items.addCell(cell(head, smallBold, HEADER_FILL, Element.ALIGN_CENTER));
        }
        int sl = 1;
        for (InvoiceItem item : invoice.getItems()) {
            items.addCell(cell(String.valueOf(sl++), small, null, Element.ALIGN_CENTER));
            items.addCell(cell(item.getProductName(), small, null, Element.ALIGN_LEFT));
            items.addCell(cell(item.getHsnCode(), small, null, Element.ALIGN_CENTER));
            items.addCell(cell(quantity(item.getQuantity()) + " " + item.getUnitCode(), small, null, Element.ALIGN_RIGHT));
            items.addCell(cell(IndianFormat.money(item.getUnitPrice()), small, null, Element.ALIGN_RIGHT));
            items.addCell(cell(IndianFormat.money(item.getTaxableAmount()), small, null, Element.ALIGN_RIGHT));
            items.addCell(cell(item.getGstRate().stripTrailingZeros().toPlainString() + "%", small, null, Element.ALIGN_CENTER));
            items.addCell(cell(intra ? IndianFormat.money(item.getCgstAmount()) : "-", small, null, Element.ALIGN_RIGHT));
            items.addCell(cell(intra ? IndianFormat.money(item.getSgstAmount()) : "-", small, null, Element.ALIGN_RIGHT));
            items.addCell(cell(intra ? "-" : IndianFormat.money(item.getIgstAmount()), small, null, Element.ALIGN_RIGHT));
            items.addCell(cell(IndianFormat.money(item.getLineTotal()), small, null, Element.ALIGN_RIGHT));
        }
        document.add(items);
        document.add(spacer(6));

        // Totals, in words, and the payment position.
        PdfPTable totals = new PdfPTable(new float[]{2.4f, 1f});
        totals.setWidthPercentage(60);
        totals.setHorizontalAlignment(Element.ALIGN_RIGHT);
        totalRow(totals, "Taxable value", IndianFormat.money(invoice.getTaxableTotal()), normal, bold);
        if (intra) {
            totalRow(totals, "CGST", IndianFormat.money(invoice.getCgstTotal()), normal, bold);
            totalRow(totals, "SGST", IndianFormat.money(invoice.getSgstTotal()), normal, bold);
        } else {
            totalRow(totals, "IGST", IndianFormat.money(invoice.getIgstTotal()), normal, bold);
        }
        totalRow(totals, "Invoice total", IndianFormat.money(invoice.getGrandTotal()), bold, bold);
        document.add(totals);
        document.add(spacer(6));

        Paragraph words = new Paragraph("Amount in words: " + AmountInWords.rupees(invoice.getGrandTotal()), normal);
        words.setSpacingAfter(6);
        document.add(words);

        var balance = balances.of(invoice);
        if (!cancelled) {
            document.add(line("Received against this invoice: " + IndianFormat.money(balance.paid())
                    + "    Credited: " + IndianFormat.money(balance.credited())
                    + "    Balance due: " + IndianFormat.money(balance.outstanding()), bold));
        }
        document.add(spacer(10));

        Paragraph terms = new Paragraph("Payment is due by " + DATE.format(invoice.getDueDate())
                + ". Please quote the invoice number with every payment. This is a computer-generated tax invoice.", small);
        terms.setSpacingAfter(6);
        document.add(terms);
        Paragraph footer = new Paragraph("For " + company.name(), normal);
        footer.setAlignment(Element.ALIGN_RIGHT);
        document.add(footer);
    }

    private static Paragraph line(String text, Font font) {
        Paragraph paragraph = new Paragraph(text == null ? "" : text, font);
        paragraph.setSpacingAfter(2);
        return paragraph;
    }

    private static Paragraph spacer(float height) {
        Paragraph paragraph = new Paragraph(" ");
        paragraph.setSpacingBefore(0);
        paragraph.setSpacingAfter(height);
        return paragraph;
    }

    private static PdfPCell cell(String text, Font font, Color fill, int align) {
        PdfPCell cell = new PdfPCell(new Phrase(text == null ? "" : text, font));
        cell.setHorizontalAlignment(align);
        cell.setPadding(4);
        cell.setBorderColor(RULE);
        if (fill != null) {
            cell.setBackgroundColor(fill);
        }
        return cell;
    }

    private static PdfPCell noBorderCell(String text, Font normal, Font bold) {
        PdfPCell cell = new PdfPCell(new Phrase(text, normal));
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPaddingRight(12);
        return cell;
    }

    private static String labelValue(String label, String value, Font bold, Font normal) {
        return label.toUpperCase() + "\n" + (value == null ? "" : value);
    }

    private static void metaRow(PdfPTable table, String label, String value, Font bold, Font normal) {
        PdfPCell labelCell = new PdfPCell(new Phrase(label, bold));
        labelCell.setBorderColor(RULE);
        labelCell.setPadding(3);
        table.addCell(labelCell);
        PdfPCell valueCell = new PdfPCell(new Phrase(value == null ? "" : value, normal));
        valueCell.setBorderColor(RULE);
        valueCell.setPadding(3);
        table.addCell(valueCell);
    }

    private static void totalRow(PdfPTable table, String label, String value, Font labelFont, Font valueFont) {
        PdfPCell labelCell = new PdfPCell(new Phrase(label, labelFont));
        labelCell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        labelCell.setBorderColor(RULE);
        labelCell.setPadding(4);
        table.addCell(labelCell);
        PdfPCell valueCell = new PdfPCell(new Phrase(value, valueFont));
        valueCell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        valueCell.setBorderColor(RULE);
        valueCell.setPadding(4);
        table.addCell(valueCell);
    }

    private static String quantity(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}
