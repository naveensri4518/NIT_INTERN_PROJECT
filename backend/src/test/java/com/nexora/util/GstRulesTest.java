package com.nexora.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.nexora.enums.DocumentType;
import com.nexora.enums.SupplyType;
import com.nexora.service.DocumentNumbering;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** GST rules from the NIT benchmark, plus the number and amount formats printed on invoices. */
class GstRulesTest {

    private static BigDecimal d(String value) {
        return new BigDecimal(value);
    }

    @Test
    void benchmarkRetailerSameStateSplitsFivePercentIntoTwoAndAHalf() {
        // 150 × ₹50 = ₹7,500. GST 5 %, same state: CGST 2.5 % = ₹187.50, SGST 2.5 % = ₹187.50.
        GstCalculator.TaxSplit split = GstCalculator.split(d("7500"), d("5"), SupplyType.INTRA_STATE);
        assertEquals(0, split.cgst().compareTo(d("187.50")));
        assertEquals(0, split.sgst().compareTo(d("187.50")));
        assertEquals(0, split.igst().compareTo(BigDecimal.ZERO));
        assertEquals(0, split.total().compareTo(d("375")));
    }

    @Test
    void interstateSupplyCarriesTheWholeTaxAsIgst() {
        // Distributor in Karnataka on 120 × ₹50 = ₹6,000 at 5 %: IGST ₹300.
        GstCalculator.TaxSplit split = GstCalculator.split(d("6000"), d("5"), SupplyType.INTER_STATE);
        assertEquals(0, split.igst().compareTo(d("300")));
        assertEquals(0, split.cgst().compareTo(BigDecimal.ZERO));
        assertEquals(0, split.sgst().compareTo(BigDecimal.ZERO));
    }

    @Test
    void oddPaiseGoToSgstSoTheHalvesAlwaysAddUpToTheTax() {
        // Tax 0.05 splits as CGST 0.03 (half-up of 0.025) and SGST 0.02.
        GstCalculator.TaxSplit split = GstCalculator.split(d("1"), d("5"), SupplyType.INTRA_STATE);
        assertEquals(0, split.cgst().compareTo(d("0.03")));
        assertEquals(0, split.sgst().compareTo(d("0.02")));
        assertEquals(0, split.total().compareTo(d("0.05")));
    }

    @Test
    void taxIsRoundedToPaise() {
        // 99.99 at 18 % is 17.9982, which rounds to 18.00.
        assertEquals(0, GstCalculator.tax(d("99.99"), d("18")).compareTo(d("18.00")));
    }

    @Test
    void financialYearRunsFromFirstAprilToThirtyFirstMarch() {
        assertEquals("2026-27", FinancialYear.of(LocalDate.of(2026, 4, 1)));
        assertEquals("2026-27", FinancialYear.of(LocalDate.of(2026, 11, 25)));
        assertEquals("2026-27", FinancialYear.of(LocalDate.of(2027, 3, 31)));
        assertEquals("2025-26", FinancialYear.of(LocalDate.of(2026, 3, 31)));
        assertEquals("2000-01", FinancialYear.of(LocalDate.of(2000, 4, 1)));
    }

    @Test
    void invoiceNumbersCarryTypeFinancialYearAndFourDigitSequence() {
        assertEquals("INV/2026-27/0001", DocumentNumbering.format(DocumentType.INVOICE, "2026-27", 1));
        assertEquals("CN/2026-27/0042", DocumentNumbering.format(DocumentType.CREDIT_NOTE, "2026-27", 42));
        assertEquals("PAY/2026-27/1234", DocumentNumbering.format(DocumentType.PAYMENT, "2026-27", 1234));
    }

    @Test
    void amountsAreWrittenInIndianWords() {
        assertEquals("Seven Thousand Eight Hundred Seventy Five Rupees Only", AmountInWords.rupees(d("7875")));
        assertEquals("One Hundred Eighty Seven Rupees and Fifty Paise Only", AmountInWords.rupees(d("187.50")));
        assertEquals("One Rupee Only", AmountInWords.rupees(d("1")));
        assertEquals("One Lakh Rupees Only", AmountInWords.rupees(d("100000")));
        assertEquals("One Crore Rupees Only", AmountInWords.rupees(d("10000000")));
        assertEquals("Zero Rupees Only", AmountInWords.rupees(d("0")));
    }

    @Test
    void moneyUsesIndianDigitGrouping() {
        assertEquals("7,875.00", IndianFormat.money(d("7875")));
        assertEquals("1,25,000.00", IndianFormat.money(d("125000")));
        assertEquals("12,34,567.50", IndianFormat.money(d("1234567.5")));
        assertEquals("0.00", IndianFormat.money(d("0")));
        assertEquals("-3,875.00", IndianFormat.money(d("-3875")));
    }
}
