package com.homestay.homestay.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.awt.Font;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class ReportPdfFontTest {

    public static class TestRoomRow {
        private final String roomNumber;
        private final String roomTypeName;
        private final BigDecimal pricePerNight;
        private final String status;

        public TestRoomRow(String roomNumber, String roomTypeName, BigDecimal pricePerNight, String status) {
            this.roomNumber = roomNumber;
            this.roomTypeName = roomTypeName;
            this.pricePerNight = pricePerNight;
            this.status = status;
        }

        public String getRoomNumber() { return roomNumber; }
        public String getRoomTypeName() { return roomTypeName; }
        public BigDecimal getPricePerNight() { return pricePerNight; }
        public String getStatus() { return status; }
    }

    @Test
    @DisplayName("Font Roboto-Regular và Roboto-Bold hỗ trợ đầy đủ ký tự tiếng Việt Unicode")
    void testRobotoFontsSupportVietnamese() throws Exception {
        String vnSample = "BÁO CÁO DANH SÁCH PHÒNG Ngày xuất báo cáo Số phòng Loại phòng Giá mỗi đêm (VNĐ) Trạng thái Phòng đơn Standard Trống Bảo trì Đang có khách";

        try (InputStream regularStream = new ClassPathResource("fonts/Roboto-Regular.ttf").getInputStream();
             InputStream boldStream = new ClassPathResource("fonts/Roboto-Bold.ttf").getInputStream()) {
            Font regular = Font.createFont(Font.TRUETYPE_FONT, regularStream);
            Font bold = Font.createFont(Font.TRUETYPE_FONT, boldStream);

            assertEquals(-1, regular.canDisplayUpTo(vnSample), "Roboto-Regular bị thiếu ký tự tiếng Việt");
            assertEquals(-1, bold.canDisplayUpTo(vnSample), "Roboto-Bold bị thiếu ký tự tiếng Việt");
        }
    }

    @Test
    @DisplayName("Xuất PDF báo cáo rooms.jrxml nhúng thành công font Roboto (Identity-H) cho tiếng Việt")
    void testExportRoomsPdfEmbedsRobotoFont() {
        ReportService reportService = new ReportService();
        TestRoomRow r1 = new TestRoomRow("103", "Phòng đơn Standard", new BigDecimal("350000"), "AVAILABLE");
        TestRoomRow r2 = new TestRoomRow("405", "Phòng đôi Deluxe", new BigDecimal("550000"), "MAINTENANCE");

        byte[] pdfBytes = reportService.exportPdf(
                "rooms.jrxml",
                Map.of("title", "BÁO CÁO DANH SÁCH PHÒNG", "generatedDate", "30/11/2026"),
                List.of(r1, r2)
        );

        assertNotNull(pdfBytes);
        assertTrue(pdfBytes.length > 5000, "File PDF phải chứa font Roboto nhúng (> 5KB)");
        String pdfText = new String(pdfBytes, StandardCharsets.ISO_8859_1);
        assertTrue(pdfText.startsWith("%PDF-"), "Dữ liệu xuất ra phải đúng chuẩn PDF");
        assertTrue(pdfText.contains("Roboto"), "PDF phải nhúng font Roboto thay vì fallback về Helvetica");
        assertTrue(pdfText.contains("Identity-H"), "PDF phải dùng bảng mã Unicode Identity-H cho tiếng Việt");
    }
}
