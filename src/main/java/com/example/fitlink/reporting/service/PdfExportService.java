package com.example.fitlink.reporting.service;

import com.example.fitlink.reporting.dto.ReportingDtos.CoachEarningsResponse;
import com.example.fitlink.reporting.dto.ReportingDtos.GymRevenueResponse;
import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** US-31 — earnings/revenue reports as a downloadable PDF, for a coach's or
 *  gym's own records (e.g. to share with an accountant). */
@Service
public class PdfExportService {

    private static final Font TITLE_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18);
    private static final Font SUBTITLE_FONT = FontFactory.getFont(FontFactory.HELVETICA, 11);
    private static final Font HEADER_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11);
    private static final Font CELL_FONT = FontFactory.getFont(FontFactory.HELVETICA, 11);
    private static final Font TOTAL_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12);

    public byte[] generateCoachEarningsPdf(String coachName, String periodLabel, CoachEarningsResponse earnings) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Document doc = new Document();
            PdfWriter.getInstance(doc, out);
            doc.open();

            addHeader(doc, "FitLink Earnings Report", coachName, periodLabel);

            PdfPTable table = newTable();
            addRow(table, "Category", "Amount (EGP)", HEADER_FONT);
            addRow(table, "Session earnings (" + earnings.sessionCount() + " bookings)",
                    format(earnings.sessionEarnings()), CELL_FONT);
            addRow(table, "Package sales (" + earnings.packageCount() + " packages)",
                    format(earnings.packageEarnings()), CELL_FONT);
            addRow(table, "Class share (" + earnings.classCount() + " places)",
                    format(earnings.classEarnings()), CELL_FONT);
            addRow(table, "Total", format(earnings.totalEarnings()), TOTAL_FONT);
            doc.add(table);

            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException("Could not generate earnings PDF", e);
        }
    }

    public byte[] generateGymRevenuePdf(String gymName, String periodLabel, GymRevenueResponse revenue) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Document doc = new Document();
            PdfWriter.getInstance(doc, out);
            doc.open();

            addHeader(doc, "FitLink Revenue Report", gymName, periodLabel);

            PdfPTable table = newTable();
            addRow(table, "Category", "Amount (EGP)", HEADER_FONT);
            addRow(table, "Membership revenue", format(revenue.membershipRevenue()), CELL_FONT);
            addRow(table, "Class revenue", format(revenue.classRevenue()), CELL_FONT);
            addRow(table, "Penalty receipts", format(revenue.penaltyReceipts()), CELL_FONT);
            addRow(table, "Coach revenue share", format(revenue.coachRevenueShare()), CELL_FONT);
            addRow(table, "Total", format(revenue.totalRevenue()), TOTAL_FONT);
            doc.add(table);

            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException("Could not generate revenue PDF", e);
        }
    }

    private void addHeader(Document doc, String title, String subjectName, String periodLabel) throws Exception {
        doc.add(new Paragraph(title, TITLE_FONT));
        doc.add(new Paragraph(subjectName, SUBTITLE_FONT));
        doc.add(new Paragraph("Period: " + periodLabel, SUBTITLE_FONT));
        doc.add(new Paragraph("Generated: " + LocalDate.now().format(DateTimeFormatter.ofPattern("MMMM d, yyyy")), SUBTITLE_FONT));
        doc.add(Chunk.NEWLINE);
    }

    private PdfPTable newTable() {
        PdfPTable table = new PdfPTable(2);
        table.setWidthPercentage(100);
        return table;
    }

    private void addRow(PdfPTable table, String label, String value, Font font) {
        PdfPCell left = new PdfPCell(new Paragraph(label, font));
        PdfPCell right = new PdfPCell(new Paragraph(value, font));
        left.setPadding(6);
        right.setPadding(6);
        table.addCell(left);
        table.addCell(right);
    }

    private String format(BigDecimal amount) {
        return amount == null ? "0.00" : amount.setScale(2, java.math.RoundingMode.HALF_UP).toString();
    }
}
