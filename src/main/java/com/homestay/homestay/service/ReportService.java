package com.homestay.homestay.service;

import net.sf.jasperreports.engine.*;
import net.sf.jasperreports.engine.data.JRBeanCollectionDataSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ReportService {

    // Biên dịch .jrxml khá chậm nên chỉ làm 1 lần rồi lưu lại
    private final Map<String, JasperReport> cache = new ConcurrentHashMap<>();

    public byte[] exportPdf(String jrxmlName, Map<String, Object> params, Collection<?> data) {
        try {
            JasperReport report = cache.computeIfAbsent(jrxmlName, this::compile);
            Map<String, Object> safeParams = new HashMap<>(params != null ? params : Map.of());

            // Tự động tạo ảnh Watermark chéo "ĐÃ THANH TOÁN" khi hóa đơn đã thanh toán
            if (Boolean.TRUE.equals(safeParams.get("isPaid")) && !safeParams.containsKey("paidWatermark")) {
                String paidAt = safeParams.get("paidAt") != null ? String.valueOf(safeParams.get("paidAt")) : "";
                safeParams.put("paidWatermark", createPaidWatermarkImage(paidAt));
            }

            JasperPrint print = JasperFillManager.fillReport(
                    report, safeParams, new JRBeanCollectionDataSource(data));
            return JasperExportManager.exportReportToPdf(print);
        } catch (JRException e) {
            throw new IllegalStateException("Lỗi xuất báo cáo " + jrxmlName + ": " + e.getMessage(), e);
        }
    }

    /**
     * Vẽ con dấu Watermark chéo bán trong suốt "ĐÃ THANH TOÁN" chuẩn tiếng Việt bằng font Roboto-Bold
     */
    public BufferedImage createPaidWatermarkImage(String paidDateText) {
        int width = 520;
        int height = 340;
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

            Font baseBold = loadRobotoBoldFont();
            Font mainFont = baseBold.deriveFont(Font.BOLD, 42f);
            Font subFont = baseBold.deriveFont(Font.BOLD, 15f);

            // Xoay nghiêng -26 độ đúng chuẩn con dấu hóa đơn
            AffineTransform orig = g.getTransform();
            g.translate(width / 2.0, height / 2.0);
            g.rotate(Math.toRadians(-26));

            // Màu đỏ son bán trong suốt (opacity ~17%) nổi bật nhưng không che chữ hóa đơn
            Color stampColor = new Color(220, 38, 38, 44);
            g.setColor(stampColor);

            int boxW = 430;
            int boxH = 112;
            int x = -boxW / 2;
            int y = -boxH / 2;

            // Khung viền kép đặc trưng của con dấu ĐÃ THANH TOÁN
            g.setStroke(new BasicStroke(5.5f));
            g.drawRoundRect(x, y, boxW, boxH, 18, 18);
            g.setStroke(new BasicStroke(2.0f));
            g.drawRoundRect(x + 8, y + 8, boxW - 16, boxH - 16, 12, 12);

            // Dòng chính: ĐÃ THANH TOÁN
            g.setFont(mainFont);
            String mainText = "ĐÃ THANH TOÁN";
            FontMetrics fmMain = g.getFontMetrics();
            int mainX = -fmMain.stringWidth(mainText) / 2;
            int mainY = 4;
            g.drawString(mainText, mainX, mainY);

            // Dòng phụ: HOMESTAY PRO • ngày thanh toán
            g.setFont(subFont);
            String subText = (paidDateText != null && !paidDateText.isBlank() && !"-".equals(paidDateText))
                    ? "HOMESTAY PRO  •  " + paidDateText
                    : "HOMESTAY PRO  •  PAID";
            FontMetrics fmSub = g.getFontMetrics();
            int subX = -fmSub.stringWidth(subText) / 2;
            int subY = 34;
            g.drawString(subText, subX, subY);

            g.setTransform(orig);
        } finally {
            g.dispose();
        }
        return img;
    }

    private Font loadRobotoBoldFont() {
        try (InputStream is = new ClassPathResource("fonts/Roboto-Bold.ttf").getInputStream()) {
            return Font.createFont(Font.TRUETYPE_FONT, is);
        } catch (Exception e) {
            return new Font("SansSerif", Font.BOLD, 40);
        }
    }

    private JasperReport compile(String jrxmlName) {
        // Đọc bằng stream (không dùng File) để chạy được cả khi đóng gói jar
        try (InputStream in = new ClassPathResource("reports/" + jrxmlName).getInputStream()) {
            return JasperCompileManager.compileReport(in);
        } catch (Exception e) {
            throw new IllegalStateException("Không biên dịch được " + jrxmlName + ": " + e.getMessage(), e);
        }
    }
}
