package com.homestay.homestay.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.homestay.homestay.dto.sepay.SepayWebhookPayload;
import com.homestay.homestay.entity.Booking;
import com.homestay.homestay.entity.Invoice;
import com.homestay.homestay.repository.BookingRepository;
import com.homestay.homestay.repository.InvoiceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class SepayPaymentService {

    private static final Logger log = LoggerFactory.getLogger(SepayPaymentService.class);

    private final BookingRepository bookingRepository;
    private final InvoiceRepository invoiceRepository;
    private final InvoiceService invoiceService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @Value("${sepay.bank.name:MBBank}")
    private String bankName;

    @Value("${sepay.bank.account:0123456789}")
    private String bankAccount;

    @Value("${sepay.bank.account-name:HOMESTAY PRO}")
    private String accountName;

    @Value("${sepay.api.key:}")
    private String sepayApiKey;

    @Value("${sepay.transfer.prefix:HOMESTAY}")
    private String transferPrefix;

    public SepayPaymentService(BookingRepository bookingRepository,
                               InvoiceRepository invoiceRepository,
                               InvoiceService invoiceService) {
        this.bookingRepository = bookingRepository;
        this.invoiceRepository = invoiceRepository;
        this.invoiceService = invoiceService;
    }

    public String getBankName() {
        return bankName;
    }

    public String getBankAccount() {
        return bankAccount;
    }

    public String getAccountName() {
        return accountName;
    }

    public String getTransferContent(Long bookingId) {
        String prefix = (transferPrefix != null && !transferPrefix.isBlank()) ? transferPrefix.trim() : "HOMESTAY";
        return prefix + bookingId;
    }

    public String getDepositTransferContent(Long bookingId) {
        return "COC" + bookingId;
    }

    public String generateVietQrUrl(Long bookingId, BigDecimal amount) {
        String content = getTransferContent(bookingId);
        return buildVietQrUrl(content, amount);
    }

    public String generateDepositVietQrUrl(Long bookingId, BigDecimal depositAmount) {
        String content = getDepositTransferContent(bookingId);
        return buildVietQrUrl(content, depositAmount);
    }

    private String buildVietQrUrl(String content, BigDecimal amount) {
        String encodedContent = URLEncoder.encode(content, StandardCharsets.UTF_8);
        long amt = (amount != null && amount.compareTo(BigDecimal.ZERO) > 0) ? amount.longValue() : 0L;

        // URL chuẩn sinh mã QR SePay (MBBank / VietQR)
        return "https://qr.sepay.vn/img?acc=" + URLEncoder.encode(bankAccount.trim(), StandardCharsets.UTF_8) +
                "&bank=" + URLEncoder.encode(bankName.trim(), StandardCharsets.UTF_8) +
                "&amount=" + amt +
                "&des=" + encodedContent;
    }

    /**
     * Xác thực Authorization header từ SePay Webhook theo chuẩn constant-time.
     * Bắt buộc phải cấu hình sepay.api.key và request phải gửi đúng header "Apikey <key>" hoặc "Bearer <key>".
     */
    public boolean isValidApiKey(String apiKeyHeader) {
        if (sepayApiKey == null || sepayApiKey.trim().isEmpty()) {
            log.error("SePay Webhook bị từ chối: sepay.api.key chưa được cấu hình trên máy chủ!");
            return false;
        }
        if (apiKeyHeader == null || apiKeyHeader.trim().isEmpty()) {
            log.warn("SePay Webhook bị từ chối: Thiếu Authorization header.");
            return false;
        }
        String trimmedHeader = apiKeyHeader.trim();
        String providedKey;
        if (trimmedHeader.regionMatches(true, 0, "Apikey ", 0, 7)) {
            providedKey = trimmedHeader.substring(7).trim();
        } else if (trimmedHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
            providedKey = trimmedHeader.substring(7).trim();
        } else {
            log.warn("SePay Webhook bị từ chối: Định dạng Authorization header không hợp lệ.");
            return false;
        }

        byte[] expectedBytes = sepayApiKey.trim().getBytes(StandardCharsets.UTF_8);
        byte[] providedBytes = providedKey.getBytes(StandardCharsets.UTF_8);
        boolean matched = MessageDigest.isEqual(expectedBytes, providedBytes);
        if (!matched) {
            log.warn("SePay Webhook bị từ chối: Sai API Key.");
        }
        return matched;
    }

    @Transactional
    public boolean processWebhook(SepayWebhookPayload payload, String apiKeyHeader) {
        if (!isValidApiKey(apiKeyHeader)) {
            return false;
        }

        if (payload == null || !"in".equalsIgnoreCase(payload.getTransferType())) {
            log.info("Bỏ qua giao dịch SePay (không phải giao dịch nạp/nhận tiền): {}", payload);
            return false;
        }

        String content = payload.getContent();
        if (content == null || content.isEmpty()) {
            content = payload.getDescription();
        }

        if (content == null) {
            return false;
        }

        log.info("Nhận SePay Webhook - Nội dung: {}, Số tiền: {}", content, payload.getTransferAmount());

        // 1. Kiểm tra chuyển khoản ĐẶT CỌC 5% (nội dung COC<bookingId>)
        Pattern depositPattern = Pattern.compile("(?i)COC[\\s\\-_]*0*(\\d+)");
        Matcher depositMatcher = depositPattern.matcher(content);
        if (depositMatcher.find()) {
            Long bookingId = Long.parseLong(depositMatcher.group(1));
            Optional<Booking> optBooking = bookingRepository.findById(bookingId);
            if (optBooking.isPresent()) {
                Booking booking = optBooking.get();
                if (!Boolean.TRUE.equals(booking.getDepositPaid())
                        && ("PENDING".equalsIgnoreCase(booking.getStatus())
                            || "BOOKED".equalsIgnoreCase(booking.getStatus())
                            || "CHECKED_IN".equalsIgnoreCase(booking.getStatus()))) {
                    BigDecimal requiredDeposit = booking.getDepositAmount() != null ? booking.getDepositAmount() : BigDecimal.ZERO;
                    if (payload.getTransferAmount() == null || payload.getTransferAmount().compareTo(requiredDeposit) < 0) {
                        log.warn("SePay Webhook CỌC bị từ chối: Số tiền chuyển ({}) nhỏ hơn tiền cọc 5% ({}) cho Booking #{}",
                                payload.getTransferAmount(), requiredDeposit, bookingId);
                        return false;
                    }
                    booking.setDepositPaid(true);
                    booking.setDepositPaidAt(java.time.LocalDateTime.now());
                    booking.setDepositForfeited(false);
                    bookingRepository.save(booking);
                    log.info("SePay Webhook: Đã xác nhận tự động đặt cọc 5% ({}) cho Booking #{}", requiredDeposit, bookingId);
                    return true;
                }
            }
            return false;
        }

        // 2. Kiểm tra chuyển khoản THANH TOÁN PHẦN CÒN LẠI / CUỐI KỲ (HOMESTAY<bookingId>)
        String prefix = (transferPrefix != null && !transferPrefix.isBlank()) ? transferPrefix.trim() : "HOMESTAY";
        Pattern pattern = Pattern.compile("(?i)(?:" + Pattern.quote(prefix) + "|HOMESTAY|HD|BOOKING)[\\s\\-_]*0*(\\d+)");
        Matcher matcher = pattern.matcher(content);

        if (matcher.find()) {
            Long bookingId = Long.parseLong(matcher.group(1));
            Optional<Booking> optBooking = bookingRepository.findById(bookingId);
            if (optBooking.isPresent()) {
                Booking booking = optBooking.get();
                if ("CHECKED_IN".equals(booking.getStatus())) {
                    BigDecimal roomTotal = invoiceService.calculateRoomTotal(booking);
                    BigDecimal serviceTotal = invoiceService.calculateServiceTotal(booking);
                    BigDecimal discountAmount = invoiceService.calculateDiscountAmount(booking, roomTotal, serviceTotal);
                    if (roomTotal == null) roomTotal = BigDecimal.ZERO;
                    if (serviceTotal == null) serviceTotal = BigDecimal.ZERO;
                    if (discountAmount == null) discountAmount = BigDecimal.ZERO;
                    BigDecimal grandTotal = roomTotal.add(serviceTotal).subtract(discountAmount);
                    if (grandTotal.compareTo(BigDecimal.ZERO) < 0) {
                        grandTotal = BigDecimal.ZERO;
                    }
                    BigDecimal depositDeducted = (Boolean.TRUE.equals(booking.getDepositPaid()) && booking.getDepositAmount() != null)
                            ? booking.getDepositAmount().max(BigDecimal.ZERO)
                            : BigDecimal.ZERO;
                    BigDecimal remainingDue = grandTotal.subtract(depositDeducted);
                    if (remainingDue.compareTo(BigDecimal.ZERO) < 0) {
                        remainingDue = BigDecimal.ZERO;
                    }

                    if (payload.getTransferAmount() == null || payload.getTransferAmount().compareTo(remainingDue) < 0) {
                        log.warn("SePay Webhook bị từ chối: Số tiền chuyển ({}) nhỏ hơn số tiền còn lại cần thanh toán ({}) cho Booking #{}",
                                payload.getTransferAmount(), remainingDue, bookingId);
                        return false;
                    }

                    Invoice invoice = invoiceService.checkOutAndCreateInvoice(bookingId, "QR SePay (MB Bank)");
                    invoice.setPaymentReference(payload.getReferenceCode() != null ? payload.getReferenceCode() : String.valueOf(payload.getId()));
                    invoiceRepository.save(invoice);
                    log.info("SePay Webhook: Đã tự động tạo hóa đơn và chuyển trạng thái Đã thanh toán cho Booking #{}", bookingId);
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * Chủ động kiểm tra lịch sử giao dịch từ SePay User API (nếu đã cấu hình sepay.api.key)
     * Giúp tự động xác nhận thanh toán ngay cả khi chạy trên localhost không có public webhook.
     */
    @Transactional
    public boolean checkTransactionFromSepayApi(Long bookingId, BigDecimal expectedAmount) {
        if (sepayApiKey == null || sepayApiKey.trim().isEmpty()) {
            return false;
        }
        Optional<Booking> optBooking = bookingRepository.findById(bookingId);
        if (optBooking.isEmpty() || !"CHECKED_IN".equalsIgnoreCase(optBooking.get().getStatus())) {
            return invoiceRepository.findByBookingId(bookingId).isPresent();
        }

        try {
            String url = "https://my.sepay.vn/userapi/transactions/list?account_number="
                    + URLEncoder.encode(bankAccount.trim(), StandardCharsets.UTF_8) + "&limit=20";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Authorization", "Bearer " + sepayApiKey.trim())
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200 && response.body() != null) {
                JsonNode root = objectMapper.readTree(response.body());
                JsonNode transactions = root.path("transactions");
                if (transactions.isArray()) {
                    String prefix = (transferPrefix != null && !transferPrefix.isBlank()) ? transferPrefix.trim() : "HOMESTAY";
                    Pattern pattern = Pattern.compile("(?i)(?:" + Pattern.quote(prefix) + "|HOMESTAY|HD|BOOKING)\\s*0*" + bookingId + "(?!\\d)");

                    for (JsonNode tx : transactions) {
                        String txContent = tx.path("transaction_content").asText("");
                        double amountIn = tx.path("amount_in").asDouble(0.0);
                        String refCode = tx.path("reference_number").asText(tx.path("id").asText("SEPAY"));

                        if (pattern.matcher(txContent).find() && amountIn >= expectedAmount.doubleValue()) {
                            Invoice invoice = invoiceService.checkOutAndCreateInvoice(bookingId, "QR SePay (MB Bank)");
                            invoice.setPaymentReference(refCode);
                            invoiceRepository.save(invoice);
                            log.info("SePay API Polling: Đã xác nhận giao dịch {} và chuyển Booking #{} sang Đã thanh toán!", refCode, bookingId);
                            return true;
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.debug("Không thể truy vấn SePay API: {}", ex.getMessage());
        }
        return false;
    }

    /**
     * Chủ động kiểm tra giao dịch ĐẶT CỌC 5% (nội dung COC<bookingId>) từ SePay User API
     */
    @Transactional
    public boolean checkDepositTransactionFromSepayApi(Long bookingId, BigDecimal expectedDeposit) {
        if (sepayApiKey == null || sepayApiKey.trim().isEmpty()) {
            return false;
        }
        Optional<Booking> optBooking = bookingRepository.findById(bookingId);
        if (optBooking.isEmpty()) {
            return false;
        }
        Booking booking = optBooking.get();
        if (Boolean.TRUE.equals(booking.getDepositPaid())) {
            return true;
        }
        if (!"PENDING".equalsIgnoreCase(booking.getStatus())
                && !"BOOKED".equalsIgnoreCase(booking.getStatus())
                && !"CHECKED_IN".equalsIgnoreCase(booking.getStatus())) {
            return false;
        }

        try {
            String url = "https://my.sepay.vn/userapi/transactions/list?account_number="
                    + URLEncoder.encode(bankAccount.trim(), StandardCharsets.UTF_8) + "&limit=20";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Authorization", "Bearer " + sepayApiKey.trim())
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200 && response.body() != null) {
                JsonNode root = objectMapper.readTree(response.body());
                JsonNode transactions = root.path("transactions");
                if (transactions.isArray()) {
                    Pattern pattern = Pattern.compile("(?i)COC[\\s\\-_]*0*" + bookingId + "(?!\\d)");
                    double minAmt = expectedDeposit != null ? expectedDeposit.doubleValue() : 0.0;

                    for (JsonNode tx : transactions) {
                        String txContent = tx.path("transaction_content").asText("");
                        double amountIn = tx.path("amount_in").asDouble(0.0);

                        if (pattern.matcher(txContent).find() && amountIn >= minAmt && amountIn > 0) {
                            booking.setDepositPaid(true);
                            booking.setDepositPaidAt(java.time.LocalDateTime.now());
                            booking.setDepositForfeited(false);
                            bookingRepository.save(booking);
                            log.info("SePay API Polling: Đã xác nhận giao dịch cọc 5% cho Booking #{}!", bookingId);
                            return true;
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.debug("Không thể truy vấn SePay API cho cọc 5%: {}", ex.getMessage());
        }
        return false;
    }
}
