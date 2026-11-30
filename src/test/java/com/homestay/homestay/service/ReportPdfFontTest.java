package com.homestay.homestay.service;

import com.homestay.homestay.dto.report.*;
import com.homestay.homestay.entity.RoomType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.awt.Font;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class ReportPdfFontTest {

    @Test
    @DisplayName("Font Roboto-Regular và Roboto-Bold hỗ trợ đầy đủ ký tự tiếng Việt Unicode")
    void testRobotoFontsSupportVietnamese() throws Exception {
        String vnSample = "BÁO CÁO DANH SÁCH PHÒNG ĐÃ THANH TOÁN Ngày xuất báo cáo Số phòng Loại phòng Giá mỗi đêm (VNĐ) Trạng thái Phòng đơn Standard Trống Bảo trì Đang có khách";

        try (InputStream regularStream = new ClassPathResource("fonts/Roboto-Regular.ttf").getInputStream();
             InputStream boldStream = new ClassPathResource("fonts/Roboto-Bold.ttf").getInputStream()) {
            Font regular = Font.createFont(Font.TRUETYPE_FONT, regularStream);
            Font bold = Font.createFont(Font.TRUETYPE_FONT, boldStream);

            assertEquals(-1, regular.canDisplayUpTo(vnSample), "Roboto-Regular bị thiếu ký tự tiếng Việt");
            assertEquals(-1, bold.canDisplayUpTo(vnSample), "Roboto-Bold bị thiếu ký tự tiếng Việt");
        }
    }

    @Test
    @DisplayName("Xuất PDF Hóa đơn (invoice_detail.jrxml) có Watermark ĐÃ THANH TOÁN và font Roboto Unicode")
    void testExportPaidInvoiceWithWatermark() {
        ReportService reportService = new ReportService();
        InvoiceReportItem line1 = new InvoiceReportItem("Tiền thuê phòng 203 (Phòng đôi Deluxe)", 2, new BigDecimal("550000"), new BigDecimal("1100000"));
        InvoiceReportItem line2 = new InvoiceReportItem("Set tiệc nướng BBQ sân vườn", 1, new BigDecimal("350000"), new BigDecimal("350000"));

        Map<String, Object> params = new HashMap<>();
        params.put("title", "HÓA ĐƠN THANH TOÁN DỊCH VỤ");
        params.put("invoiceId", "8");
        params.put("customerName", "Võ Nhựt Thanh");
        params.put("phone", "0909556688");
        params.put("roomNumber", "203");
        params.put("dates", "30/11/2026 - 02/12/2026");
        params.put("roomTotal", "1,100,000 VNĐ");
        params.put("serviceTotal", "350,000 VNĐ");
        params.put("discountAmount", "0 VNĐ");
        params.put("grandTotal", "1,450,000 VNĐ");
        params.put("paymentMethod", "QR SePay (MB Bank)");
        params.put("paidAt", "30/11/2026 15:10");
        params.put("isPaid", true);

        byte[] pdfBytes = reportService.exportPdf("invoice_detail.jrxml", params, List.of(line1, line2));

        assertNotNull(pdfBytes);
        assertTrue(pdfBytes.length > 12000, "Hóa đơn PDF có ảnh Watermark ĐÃ THANH TOÁN phải > 12KB");
        String pdfText = new String(pdfBytes, StandardCharsets.ISO_8859_1);
        assertTrue(pdfText.startsWith("%PDF-"));
        assertTrue(pdfText.contains("Roboto"));
        assertTrue(pdfText.contains("Identity-H"));
        assertTrue(pdfText.contains("/XObject"), "Hóa đơn PDF phải nhúng đối tượng ảnh Watermark ĐÃ THANH TOÁN");
    }

    @Test
    @DisplayName("Biên dịch và xuất thành công toàn bộ 6 báo cáo quản trị PDF với giao diện mới")
    void testExportAllManagementReports() {
        ReportService reportService = new ReportService();

        // 1. rooms.jrxml
        byte[] roomsPdf = reportService.exportPdf("rooms.jrxml",
                Map.of("title", "BÁO CÁO DANH SÁCH PHÒNG", "generatedDate", "30/11/2026"),
                List.of(new RoomReportItem("103", "Phòng đơn Standard", new BigDecimal("350000"), "AVAILABLE")));
        assertTrue(new String(roomsPdf, StandardCharsets.ISO_8859_1).startsWith("%PDF-"));

        // 2. bookings.jrxml
        byte[] bookingsPdf = reportService.exportPdf("bookings.jrxml",
                Map.of("title", "BÁO CÁO DANH SÁCH ĐẶT PHÒNG", "generatedDate", "30/11/2026"),
                List.of(new BookingReportItem(1L, "Nguyễn Minh Anh", "0912345601", "103", "30/11/2026", "02/12/2026", "PAID")));
        assertTrue(new String(bookingsPdf, StandardCharsets.ISO_8859_1).startsWith("%PDF-"));

        // 3. monthly_revenue.jrxml
        byte[] revenuePdf = reportService.exportPdf("monthly_revenue.jrxml",
                Map.of("title", "BÁO CÁO DOANH THU THEO THÁNG", "generatedDate", "30/11/2026", "totalRevenueAll", "5,450,000 VNĐ"),
                List.of(new RevenueReportItem("11/2026", 7L, new BigDecimal("4200000"), new BigDecimal("1250000"), new BigDecimal("5450000"))));
        assertTrue(new String(revenuePdf, StandardCharsets.ISO_8859_1).startsWith("%PDF-"));

        // 4. room_occupancy.jrxml
        byte[] occupancyPdf = reportService.exportPdf("room_occupancy.jrxml",
                Map.of("title", "BÁO CÁO CÔNG SUẤT PHÒNG", "generatedDate", "30/11/2026 15:15"),
                List.of(new OccupancyReportItem("Phòng đôi Deluxe", 4L, 2L, "50.0%")));
        assertTrue(new String(occupancyPdf, StandardCharsets.ISO_8859_1).startsWith("%PDF-"));

        // 5. room_types.jrxml
        RoomType rt = new RoomType();
        rt.setId(1L);
        rt.setName("Phòng đôi Deluxe");
        rt.setPricePerNight(new BigDecimal("550000"));
        rt.setCapacity(2);
        rt.setDescription("Giường đôi King-size, ban công view vườn");
        byte[] roomTypesPdf = reportService.exportPdf("room_types.jrxml",
                Map.of("title", "DANH SÁCH HẠNG PHÒNG & BẢNG GIÁ", "generatedDate", "30/11/2026"),
                List.of(rt));
        assertTrue(new String(roomTypesPdf, StandardCharsets.ISO_8859_1).startsWith("%PDF-"));

        // 6. services.jrxml
        byte[] servicesPdf = reportService.exportPdf("services.jrxml",
                Map.of("title", "BÁO CÁO DANH SÁCH DỊCH VỤ", "generatedDate", "30/11/2026"),
                List.of(new ServiceReportItem(1L, "Set tiệc nướng BBQ sân vườn", new BigDecimal("350000"), "Set")));
        assertTrue(new String(servicesPdf, StandardCharsets.ISO_8859_1).startsWith("%PDF-"));
    }
}
