package com.homestay.homestay.controller.api;

import com.homestay.homestay.dto.sepay.SepayWebhookPayload;
import com.homestay.homestay.entity.Booking;
import com.homestay.homestay.entity.Invoice;
import com.homestay.homestay.entity.User;
import com.homestay.homestay.security.SecurityUserAdvice;
import com.homestay.homestay.service.BookingService;
import com.homestay.homestay.service.InvoiceService;
import com.homestay.homestay.service.RealtimeEventService;
import com.homestay.homestay.service.SepayPaymentService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.Map;

@RestController
@RequestMapping("/api/payment")
public class PaymentApiController {

    private final SepayPaymentService sepayPaymentService;
    private final BookingService bookingService;
    private final InvoiceService invoiceService;
    private final RealtimeEventService realtimeEventService;
    private final SecurityUserAdvice securityUserAdvice;

    public PaymentApiController(SepayPaymentService sepayPaymentService,
                                BookingService bookingService,
                                InvoiceService invoiceService,
                                RealtimeEventService realtimeEventService,
                                SecurityUserAdvice securityUserAdvice) {
        this.sepayPaymentService = sepayPaymentService;
        this.bookingService = bookingService;
        this.invoiceService = invoiceService;
        this.realtimeEventService = realtimeEventService;
        this.securityUserAdvice = securityUserAdvice;
    }

    private void assertCanAccessBooking(Booking booking) {
        if (Boolean.TRUE.equals(securityUserAdvice.isStaffOrAdmin())) {
            return;
        }
        User currentUser = securityUserAdvice.getCurrentUser();
        if (currentUser == null || currentUser.getEmail() == null
                || booking.getCustomer() == null || booking.getCustomer().getEmail() == null
                || !booking.getCustomer().getEmail().equalsIgnoreCase(currentUser.getEmail())) {
            throw new AccessDeniedException("Bạn không có quyền truy cập thông tin thanh toán của đơn đặt phòng này.");
        }
    }

    @PostMapping("/sepay-webhook")
    public ResponseEntity<Map<String, Object>> handleSepayWebhook(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody SepayWebhookPayload payload) {

        if (!sepayPaymentService.isValidApiKey(authHeader)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "success", false,
                    "message", "Unauthorized: Thiếu hoặc sai SePay API Key"
            ));
        }

        boolean success = sepayPaymentService.processWebhook(payload, authHeader);
        return ResponseEntity.ok(Map.of(
                "success", success,
                "message", success ? "Xử lý giao dịch SePay thành công" : "Bỏ qua hoặc không khớp giao dịch / số tiền chưa đủ"
        ));
    }

    @GetMapping("/vietqr/{bookingId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    public ResponseEntity<Map<String, Object>> getVietQr(@PathVariable("bookingId") Long bookingId) {
        Booking booking = bookingService.findById(bookingId);
        BigDecimal roomTotal = invoiceService.calculateRoomTotal(booking);
        BigDecimal serviceTotal = invoiceService.calculateServiceTotal(booking);
        BigDecimal discountAmount = invoiceService.calculateDiscountAmount(booking, roomTotal, serviceTotal);
        BigDecimal grandTotal = roomTotal.add(serviceTotal).subtract(discountAmount);
        if (grandTotal.compareTo(BigDecimal.ZERO) < 0) {
            grandTotal = BigDecimal.ZERO;
        }
        BigDecimal depositDeducted = invoiceService.calculateDepositDeducted(booking);
        BigDecimal remainingDue = invoiceService.calculateRemainingDue(booking, grandTotal);

        String qrUrl = sepayPaymentService.generateVietQrUrl(bookingId, remainingDue);

        return ResponseEntity.ok(Map.of(
                "bookingId", bookingId,
                "customerName", booking.getCustomer().getFullName(),
                "grandTotal", grandTotal,
                "depositDeducted", depositDeducted,
                "amount", remainingDue,
                "bankName", sepayPaymentService.getBankName(),
                "bankAccount", sepayPaymentService.getBankAccount(),
                "accountName", sepayPaymentService.getAccountName(),
                "content", sepayPaymentService.getTransferContent(bookingId),
                "qrUrl", qrUrl
        ));
    }

    @GetMapping("/status/{bookingId}")
    public ResponseEntity<Map<String, Object>> checkPaymentStatus(@PathVariable("bookingId") Long bookingId) {
        Booking booking = bookingService.findById(bookingId);
        assertCanAccessBooking(booking);
        Invoice existingInvoice = invoiceService.findByBookingId(bookingId);
        boolean isPaid = existingInvoice != null
                || "PAID".equalsIgnoreCase(booking.getStatus())
                || "CHECKED_OUT".equalsIgnoreCase(booking.getStatus());

        boolean depositPaid = Boolean.TRUE.equals(booking.getDepositPaid());
        if (!depositPaid && ("PENDING".equalsIgnoreCase(booking.getStatus())
                || "BOOKED".equalsIgnoreCase(booking.getStatus())
                || "CHECKED_IN".equalsIgnoreCase(booking.getStatus()))) {
            BigDecimal reqDep = (booking.getDepositAmount() != null && booking.getDepositAmount().compareTo(BigDecimal.ZERO) > 0)
                    ? booking.getDepositAmount()
                    : bookingService.calculateRequiredDeposit(booking.getRoom(), booking.getCheckIn(), booking.getCheckOut());
            depositPaid = sepayPaymentService.checkDepositTransactionFromSepayApi(bookingId, reqDep);
            if (depositPaid) {
                booking = bookingService.findById(bookingId);
            }
        }

        if (!isPaid && "CHECKED_IN".equalsIgnoreCase(booking.getStatus())) {
            BigDecimal roomTotal = invoiceService.calculateRoomTotal(booking);
            BigDecimal serviceTotal = invoiceService.calculateServiceTotal(booking);
            BigDecimal discountAmount = invoiceService.calculateDiscountAmount(booking, roomTotal, serviceTotal);
            BigDecimal grandTotal = roomTotal.add(serviceTotal).subtract(discountAmount);
            if (grandTotal.compareTo(BigDecimal.ZERO) < 0) {
                grandTotal = BigDecimal.ZERO;
            }
            BigDecimal remainingDue = invoiceService.calculateRemainingDue(booking, grandTotal);
            isPaid = sepayPaymentService.checkTransactionFromSepayApi(bookingId, remainingDue);
            if (isPaid) {
                booking = bookingService.findById(bookingId);
            }
        }

        return ResponseEntity.ok(Map.of(
                "bookingId", bookingId,
                "paid", isPaid,
                "depositPaid", Boolean.TRUE.equals(booking.getDepositPaid()),
                "status", booking.getStatus()
        ));
    }

    @PostMapping("/request-cash/{bookingId}")
    public ResponseEntity<Map<String, Object>> requestCashPayment(@PathVariable("bookingId") Long bookingId) {
        Booking booking = bookingService.findById(bookingId);
        assertCanAccessBooking(booking);
        if (realtimeEventService != null) {
            String msg = String.format("Khách hàng %s (Đơn #%d - Phòng %s) chọn THANH TOÁN TIỀN MẶT tại quầy. Vui lòng thu tiền và bấm Xác nhận Thanh toán!",
                    booking.getCustomer().getFullName(),
                    booking.getId(),
                    booking.getRoom().getRoomNumber());
            realtimeEventService.publishBookingEvent("BOOKING_CASH_REQUEST", booking, msg);
        }
        return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Đã gửi thông báo thanh toán tiền mặt đến Quản lý / Admin! Vui lòng thanh toán tại quầy lễ tân để Admin xác nhận."
        ));
    }
}
