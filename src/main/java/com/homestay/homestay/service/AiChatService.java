package com.homestay.homestay.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.homestay.homestay.entity.Booking;
import com.homestay.homestay.entity.Room;
import com.homestay.homestay.entity.RoomType;
import com.homestay.homestay.entity.ServiceItem;
import com.homestay.homestay.repository.BookingRepository;
import com.homestay.homestay.repository.RoomRepository;
import com.homestay.homestay.repository.RoomTypeRepository;
import com.homestay.homestay.repository.ServiceItemRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.DecimalFormat;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AiChatService {

    private static final Logger log = LoggerFactory.getLogger(AiChatService.class);
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final RoomTypeRepository roomTypeRepository;
    private final RoomRepository roomRepository;
    private final ServiceItemRepository serviceItemRepository;

    @Autowired(required = false)
    private BookingRepository bookingRepository;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    @Value("${gemini.api.key:}")
    private String geminiApiKey;

    @Value("${gemini.model:gemini-3.5-flash-lite}")
    private String geminiModel;

    public AiChatService(RoomTypeRepository roomTypeRepository,
                         RoomRepository roomRepository,
                         ServiceItemRepository serviceItemRepository) {
        this.roomTypeRepository = roomTypeRepository;
        this.roomRepository = roomRepository;
        this.serviceItemRepository = serviceItemRepository;
    }

    public String reply(String userMessage) {
        return reply(userMessage, null);
    }

    public String reply(String userMessage, List<Map<String, String>> history) {
        if (userMessage == null || userMessage.trim().isEmpty()) {
            return "Xin chào! Em là Trợ lý AI của <strong>Homestay Pro</strong>. Em có thể tư vấn chọn phòng theo số người, kiểm tra lịch phòng trống, tính tổng chi phí phòng + dịch vụ hoặc hỗ trợ thanh toán ạ!";
        }

        // Ưu tiên gọi trực tiếp Google Gemini API kèm toàn bộ ngữ cảnh dữ liệu thực tế từ DB
        if (geminiApiKey != null && !geminiApiKey.trim().isEmpty() && !geminiApiKey.equalsIgnoreCase("YOUR_GEMINI_API_KEY")) {
            try {
                String aiResponse = callGeminiApi(userMessage.trim(), history);
                if (aiResponse != null && !aiResponse.isBlank()) {
                    return aiResponse;
                }
            } catch (Throwable e) {
                log.warn("Gemini API gặp sự cố, chuyển sang chế độ tư vấn dự phòng nội bộ: {}", e.getMessage());
            }
        }

        // Dự phòng khi không có mạng hoặc chưa cấu hình Gemini API Key
        return generateExpertResponse(userMessage);
    }

    private String callGeminiApi(String userMessage, List<Map<String, String>> history) throws Exception {
        String key = geminiApiKey.trim();
        String systemPrompt = buildHomestaySystemInstruction();

        // Xây dựng mảng hội thoại nhiều lượt (multi-turn)
        List<Map<String, Object>> contents = new ArrayList<>();
        if (history != null && !history.isEmpty()) {
            int start = Math.max(0, history.size() - 8);
            for (int i = start; i < history.size(); i++) {
                Map<String, String> turn = history.get(i);
                String text = turn.get("text");
                if (text == null || text.isBlank()) continue;
                String role = "assistant".equalsIgnoreCase(turn.get("role")) ? "model" : "user";
                contents.add(Map.of(
                        "role", role,
                        "parts", List.of(Map.of("text", text))
                ));
            }
        }
        contents.add(Map.of(
                "role", "user",
                "parts", List.of(Map.of("text", userMessage))
        ));

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("systemInstruction", Map.of(
                "parts", List.of(Map.of("text", systemPrompt))
        ));
        payload.put("contents", contents);
        payload.put("generationConfig", Map.of(
                "temperature", 0.5,
                "maxOutputTokens", 1024
        ));

        String jsonBody = objectMapper.writeValueAsString(payload);

        // Danh sách model ưu tiên tốc độ nhanh & ổn định (tự động chuyển model kế tiếp nếu model chính bận/timeout)
        LinkedHashSet<String> modelsToTry = new LinkedHashSet<>();
        if (geminiModel != null && !geminiModel.isBlank()) {
            modelsToTry.add(geminiModel.trim());
        }
        modelsToTry.add("gemini-3.5-flash-lite");
        modelsToTry.add("gemini-flash-lite-latest");
        modelsToTry.add("gemini-3.1-flash-lite");
        modelsToTry.add("gemini-3.5-flash");

        for (String model : modelsToTry) {
            try {
                String url = "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent?key=" + key;
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(Duration.ofSeconds(15))
                        .header("Content-Type", "application/json; charset=UTF-8")
                        .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                        .build();

                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (response.statusCode() >= 200 && response.statusCode() < 300 && response.body() != null) {
                    JsonNode root = objectMapper.readTree(response.body());
                    JsonNode candidates = root.path("candidates");
                    if (candidates.isArray() && !candidates.isEmpty()) {
                        JsonNode parts = candidates.get(0).path("content").path("parts");
                        if (parts.isArray() && !parts.isEmpty()) {
                            StringBuilder fullText = new StringBuilder();
                            for (JsonNode part : parts) {
                                String t = part.path("text").asText(null);
                                if (t != null && !t.isBlank()) {
                                    fullText.append(t);
                                }
                            }
                            String rawText = fullText.toString().trim();
                            if (!rawText.isEmpty()) {
                                log.info("Gemini AI đã trả lời thành công bằng model: {}", model);
                                return formatMarkdownToHtml(rawText);
                            }
                        }
                    }
                } else {
                    log.warn("Gemini model {} trả về HTTP {}, thử model dự phòng tiếp theo...", model, response.statusCode());
                }
            } catch (Exception ex) {
                log.warn("Gemini model {} gặp lỗi ({}), thử model dự phòng tiếp theo...", model, ex.getMessage());
            }
        }
        return null;
    }

    private String buildHomestaySystemInstruction() {
        DecimalFormat cur = new DecimalFormat("#,##0");
        LocalDate today = LocalDate.now();
        List<RoomType> roomTypes = roomTypeRepository.findAll();
        List<Room> rooms = roomRepository.findAll();
        List<ServiceItem> services = serviceItemRepository.findAll();
        List<Booking> allBookings = (bookingRepository != null) ? bookingRepository.findAll() : Collections.emptyList();

        StringBuilder ctx = new StringBuilder();
        ctx.append("Bạn là Trợ lý AI lễ tân chuyên nghiệp, thân thiện và thông minh của khu nghỉ dưỡng Homestay Pro.\n");
        ctx.append("Ngày hôm nay là: ").append(today.format(DATE_FMT)).append(".\n\n");

        ctx.append("=== QUY TẮC BẮT BUỘC ===\n");
        ctx.append("1. CHỈ sử dụng dữ liệu thực tế của Homestay Pro bên dưới để tư vấn phòng, kiểm tra lịch trống, báo giá, tính tổng chi phí (tiền phòng x số đêm + dịch vụ - mã giảm giá nếu khách hỏi) và hướng dẫn đặt phòng/thanh toán.\n");
        ctx.append("2. KHÔNG BAO GIỜ bịa đặt hạng phòng, số phòng, giá tiền hoặc dịch vụ không có trong dữ liệu.\n");
        ctx.append("3. TUYỆT ĐỐI KHÔNG tiết lộ tên, số điện thoại, email hay CCCD của các khách hàng khác đang ở hoặc đã đặt phòng.\n");
        ctx.append("4. Nếu khách hỏi các chủ đề hoàn toàn không liên quan đến lưu trú, du lịch, đặt phòng hoặc dịch vụ của Homestay Pro (ví dụ: viết code, giải bài tập, chính trị...), hãy từ chối thật khéo léo, ngắn gọn và mời khách hỏi về phòng nghỉ hoặc dịch vụ tại Homestay Pro.\n");
        ctx.append("5. Trả lời bằng tiếng Việt tự nhiên, lịch sự (xưng 'em' và gọi 'quý khách'), rõ ràng, súc tích, có gạch đầu dòng dễ đọc.\n\n");

        ctx.append("=== 1. CÁC HẠNG PHÒNG & BẢNG GIÁ NIÊM YẾT ===\n");
        for (RoomType rt : roomTypes) {
            List<String> availNums = rooms.stream()
                    .filter(r -> r.getRoomType() != null && r.getRoomType().getId().equals(rt.getId()) && "AVAILABLE".equalsIgnoreCase(r.getStatus()))
                    .map(Room::getRoomNumber)
                    .toList();
            ctx.append("- ").append(rt.getName())
                    .append(" | Giá: ").append(cur.format(rt.getPricePerNight())).append(" VNĐ/đêm")
                    .append(" | Sức chứa tối đa: ").append(rt.getCapacity()).append(" người")
                    .append(" | Hiện đang trống hôm nay: ").append(availNums.size()).append(" phòng")
                    .append(availNums.isEmpty() ? "" : " (Phòng " + String.join(", ", availNums) + ")")
                    .append(" | Tiện nghi: ").append(rt.getDescription() != null ? rt.getDescription() : "Đầy đủ tiện nghi")
                    .append("\n");
        }

        ctx.append("\n=== 2. CHI TIẾT TỪNG PHÒNG & LỊCH ĐÃ ĐẶT SẮP TỚI ===\n");
        for (Room r : rooms) {
            String statusVi = switch (r.getStatus() != null ? r.getStatus().toUpperCase() : "") {
                case "AVAILABLE" -> "Đang trống (Sẵn sàng đón khách)";
                case "OCCUPIED" -> "Đang có khách lưu trú";
                case "MAINTENANCE" -> "Đang bảo trì (Tạm ngưng nhận khách)";
                default -> r.getStatus();
            };
            ctx.append("- Phòng ").append(r.getRoomNumber())
                    .append(" (").append(r.getRoomType().getName())
                    .append(", ").append(cur.format(r.getRoomType().getPricePerNight())).append(" VNĐ/đêm, tối đa ")
                    .append(r.getRoomType().getCapacity()).append(" người): ").append(statusVi);

            List<String> busyRanges = allBookings.stream()
                    .filter(b -> b.getRoom() != null && b.getRoom().getId().equals(r.getId()))
                    .filter(b -> b.getStatus() != null && List.of("PENDING", "BOOKED", "CHECKED_IN", "PAID").contains(b.getStatus().toUpperCase()))
                    .filter(b -> b.getCheckOut() != null && !b.getCheckOut().isBefore(today))
                    .map(b -> b.getCheckIn().format(DATE_FMT) + " -> " + b.getCheckOut().format(DATE_FMT))
                    .toList();
            if (!busyRanges.isEmpty()) {
                ctx.append(" | Lịch đã có khách đặt: ").append(String.join("; ", busyRanges));
            }
            ctx.append("\n");
        }

        ctx.append("\n=== 3. MENU DỊCH VỤ ĐI KÈM ===\n");
        for (ServiceItem s : services) {
            ctx.append("- ").append(s.getName())
                    .append(": ").append(cur.format(s.getUnitPrice())).append(" VNĐ / ").append(s.getUnit()).append("\n");
        }

        ctx.append("\n=== 4. QUY TRÌNH ĐẶT PHÒNG, THANH TOÁN & ƯU ĐÃI ===\n");
        ctx.append("- Đặt phòng trực tuyến: Khách chọn ngày nhận - trả phòng trên trang chủ hoặc mục 'Đặt phòng mới' (không chọn ngày quá khứ, tối thiểu 1 đêm). Sau khi gửi yêu cầu, lễ tân sẽ xác nhận đơn.\n");
        ctx.append("- Thanh toán: Hỗ trợ chuyển khoản quét mã VietQR SePay (MB Bank) tự động xác nhận ngay lập tức, tiền mặt tại quầy hoặc thẻ ngân hàng.\n");
        ctx.append("- Ưu đãi: Khách hàng có mã Voucher giảm giá (5% - 10%) có thể nhập trực tiếp khi tạo đơn đặt phòng.\n");

        return ctx.toString();
    }

    private String formatMarkdownToHtml(String text) {
        // Escape HTML cơ bản trước khi chuyển đổi Markdown sang HTML an toàn
        String escaped = text
                .replace("\r\n", "\n")
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
        // Tiêu đề Markdown ### ... -> thẻ div in đậm gọn gàng
        escaped = escaped.replaceAll("(?m)^#{1,3}\\s+(.+)$", "<div class='fw-bold text-primary mt-2 mb-1'>$1</div>");
        // Đường kẻ ngang --- -> <hr/>
        escaped = escaped.replaceAll("(?m)^-{3,}$", "<hr class='my-2'/>");
        // **bold** -> <strong>bold</strong>
        escaped = escaped.replaceAll("\\*\\*(.+?)\\*\\*", "<strong>$1</strong>");
        // Danh sách đầu dòng * hoặc - -> •
        escaped = escaped.replaceAll("(?m)^\\s*[\\*\\-]\\s+", "• ");
        // *italic* -> <em>italic</em>
        escaped = escaped.replaceAll("\\*(.+?)\\*", "<em>$1</em>");
        // Xuống dòng -> <br/>
        return escaped.replace("\n", "<br/>")
                .replace("<br/><hr class='my-2'/><br/>", "<hr class='my-2'/>")
                .replace("</div><br/>", "</div>");
    }

    private String generateExpertResponse(String message) {
        String lower = message.toLowerCase();
        List<RoomType> roomTypes = roomTypeRepository.findAll();
        List<Room> rooms = roomRepository.findAll();
        List<ServiceItem> services = serviceItemRepository.findAll();
        DecimalFormat cur = new DecimalFormat("#,##0 VNĐ");

        Pattern peoplePattern = Pattern.compile("(\\d+)\\s*(?:người|khách|bạn|thành viên|pax)");
        Matcher matcher = peoplePattern.matcher(lower);
        Integer peopleCount = null;
        if (matcher.find()) {
            peopleCount = Integer.parseInt(matcher.group(1));
        }

        StringBuilder sb = new StringBuilder();

        if (peopleCount != null) {
            sb.append("Dạ với đoàn <strong>").append(peopleCount).append(" người</strong>, em xin tư vấn các lựa chọn phòng phù hợp nhất tại Homestay Pro:<br/><br/>");

            List<RoomType> suitable = new ArrayList<>();
            for (RoomType rt : roomTypes) {
                if (rt.getCapacity() >= peopleCount) {
                    suitable.add(rt);
                }
            }

            if (suitable.isEmpty()) {
                sb.append("Hiện tại loại phòng lớn nhất của homestay có sức chứa tối đa cho 4 người. Quý khách có thể cân nhắc đặt <strong>2 phòng</strong> để có không gian thoải mái nhất nhé!<br/>");
            } else {
                for (RoomType rt : suitable) {
                    List<String> availableRoomNums = rooms.stream()
                            .filter(r -> r.getRoomType().getId().equals(rt.getId()) && "AVAILABLE".equalsIgnoreCase(r.getStatus()))
                            .map(Room::getRoomNumber)
                            .toList();

                    sb.append("✨ <strong>").append(rt.getName()).append("</strong><br/>")
                            .append("• Giá niêm yết: <strong>").append(cur.format(rt.getPricePerNight())).append("/đêm</strong><br/>")
                            .append("• Sức chứa tối đa: ").append(rt.getCapacity()).append(" người<br/>")
                            .append("• Tiện ích: ").append(rt.getDescription() != null ? rt.getDescription() : "Đầy đủ tiện nghi").append("<br/>")
                            .append("• Tình trạng hiện tại: <em>")
                            .append(!availableRoomNums.isEmpty()
                                    ? "Còn " + availableRoomNums.size() + " phòng trống (Phòng " + String.join(", ", availableRoomNums) + ")"
                                    : "Tạm hết phòng ngay lúc này")
                            .append("</em><br/><br/>");
                }
            }

            sb.append("💡 Quý khách có thể bấm nút <strong>Đặt phòng ngay</strong> trên thẻ phòng hoặc chọn ngày nhận - trả để giữ phòng ạ!");
            return sb.toString();
        }

        if (lower.contains("trống") || lower.contains("còn phòng") || lower.contains("giá") || lower.contains("phòng") || lower.contains("loại phòng") || lower.contains("bảng giá")) {
            sb.append("Dạ đây là bảng giá và tình trạng phòng hiện tại ở Homestay Pro ạ:<br/><br/>");
            for (RoomType rt : roomTypes) {
                List<String> availNums = rooms.stream()
                        .filter(r -> r.getRoomType().getId().equals(rt.getId()) && "AVAILABLE".equalsIgnoreCase(r.getStatus()))
                        .map(Room::getRoomNumber)
                        .toList();
                sb.append("🏨 <strong>").append(rt.getName()).append("</strong>: <strong>").append(cur.format(rt.getPricePerNight())).append("/đêm</strong>")
                        .append(" (Tối đa ").append(rt.getCapacity()).append(" người)<br/>")
                        .append("• Trạng thái: ")
                        .append(!availNums.isEmpty()
                                ? "Còn trống " + availNums.size() + " phòng (" + String.join(", ", availNums) + ")"
                                : "Đang kín phòng")
                        .append("<br/><br/>");
            }
            sb.append("Quý khách đi mấy người để em tư vấn phòng tối ưu chi phí nhất ạ?");
            return sb.toString();
        }

        if (lower.contains("dịch vụ") || lower.contains("ăn") || lower.contains("xe") || lower.contains("giặt") || lower.contains("bbq")) {
            sb.append("Dạ Homestay Pro có các dịch vụ tiện ích phục vụ quý khách trong kỳ nghỉ:<br/><br/>");
            for (ServiceItem s : services) {
                sb.append("• <strong>").append(s.getName()).append("</strong>: <strong>").append(cur.format(s.getUnitPrice())).append("</strong> / ").append(s.getUnit()).append("<br/>");
            }
            return sb.toString();
        }

        long totalAvailable = rooms.stream().filter(r -> "AVAILABLE".equalsIgnoreCase(r.getStatus())).count();
        return "Xin chào quý khách! Hiện tại Homestay Pro đang có <strong>" + totalAvailable + " phòng trống sẵn sàng đón khách</strong>. " +
                "Quý khách có thể hỏi em về gợi ý phòng theo số người, báo giá, dịch vụ đi kèm hoặc cách thanh toán ạ!";
    }
}
