package com.homestay.homestay.controller;

import com.homestay.homestay.dto.AddBookingServiceDto;
import com.homestay.homestay.dto.PaymentDto;
import com.homestay.homestay.entity.Booking;
import com.homestay.homestay.entity.BookingServiceItem;
import com.homestay.homestay.entity.Invoice;
import com.homestay.homestay.exception.BusinessException;
import com.homestay.homestay.service.BookingService;
import com.homestay.homestay.service.InvoiceService;
import com.homestay.homestay.service.SepayPaymentService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Controller
public class InvoiceController {

    private final InvoiceService invoiceService;
    private final BookingService bookingService;
    private final SepayPaymentService sepayPaymentService;

    public InvoiceController(InvoiceService invoiceService,
                             BookingService bookingService,
                             SepayPaymentService sepayPaymentService) {
        this.invoiceService = invoiceService;
        this.bookingService = bookingService;
        this.sepayPaymentService = sepayPaymentService;
    }

    @GetMapping("/invoices")
    public String list(@RequestParam(value = "keyword", required = false) String keyword,
                       @RequestParam(value = "page", defaultValue = "0") int page,
                       @RequestParam(value = "size", defaultValue = "10") int size,
                       Model model) {
        Page<Invoice> invoicePage = invoiceService.filterInvoices(keyword, PageRequest.of(page, size));
        model.addAttribute("title", "Quản lý hóa đơn");
        model.addAttribute("invoicePage", invoicePage);
        model.addAttribute("keyword", keyword);
        return "invoices/list";
    }

    @GetMapping("/invoices/{id}")
    public String detail(@PathVariable("id") Long id, Model model) {
        Invoice invoice = invoiceService.findById(id);
        List<BookingServiceItem> bookingServices = invoiceService.getBookingServices(invoice.getBooking().getId());

        model.addAttribute("title", "Chi tiết hóa đơn #" + invoice.getId());
        model.addAttribute("invoice", invoice);
        model.addAttribute("bookingServices", bookingServices);
        return "invoices/detail";
    }

    @PostMapping("/invoices/checkout")
    public String checkout(@RequestParam("bookingId") Long bookingId,
                           @ModelAttribute("paymentDto") PaymentDto paymentDto,
                           RedirectAttributes redirectAttributes) {
        try {
            Invoice invoice = invoiceService.checkOutAndCreateInvoice(bookingId, paymentDto.getPaymentMethod());
            redirectAttributes.addFlashAttribute("successMessage",
                    "Đã thanh toán hóa đơn #" + invoice.getId() + " thành công! Trạng thái đơn đã chuyển sang Đã thanh toán và lưu vào lịch sử hệ thống.");
        } catch (BusinessException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/bookings/" + bookingId;
    }

    @PostMapping("/bookings/{bookingId}/services")
    public String addService(@PathVariable("bookingId") Long bookingId,
                             @Valid @ModelAttribute("addServiceDto") AddBookingServiceDto dto,
                             BindingResult result,
                             RedirectAttributes redirectAttributes) {
        if (result.hasErrors()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Vui lòng chọn dịch vụ và nhập số lượng hợp lệ.");
            return "redirect:/bookings/" + bookingId;
        }

        try {
            invoiceService.addServiceToBooking(bookingId, dto);
            redirectAttributes.addFlashAttribute("successMessage", "Thêm dịch vụ vào đơn đặt phòng thành công!");
        } catch (BusinessException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/bookings/" + bookingId;
    }

    @PostMapping("/bookings/services/{id}/delete")
    public String removeService(@PathVariable("id") Long id,
                                @RequestParam("bookingId") Long bookingId,
                                RedirectAttributes redirectAttributes) {
        try {
            invoiceService.removeServiceFromBooking(id);
            redirectAttributes.addFlashAttribute("successMessage", "Đã hủy dịch vụ khỏi đơn đặt phòng!");
        } catch (BusinessException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/bookings/" + bookingId;
    }

    // ==================== AJAX API THÊM / XÓA DỊCH VỤ KHÔNG RELOAD TRANG ====================

    @PostMapping("/api/bookings/{bookingId}/services")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> addServiceAjax(@PathVariable("bookingId") Long bookingId,
                                                              @RequestBody AddBookingServiceDto dto) {
        if (dto == null || dto.getServiceId() == null || dto.getQuantity() == null || dto.getQuantity() < 1) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "message", "Vui lòng chọn dịch vụ và nhập số lượng tối thiểu là 1."
            ));
        }
        try {
            invoiceService.addServiceToBooking(bookingId, dto);
            return ResponseEntity.ok(buildBookingServicesSummary(bookingId, "Đã thêm dịch vụ vào đơn đặt phòng."));
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "message", ex.getMessage() != null ? ex.getMessage() : "Không thể thêm dịch vụ."
            ));
        }
    }

    @DeleteMapping("/api/bookings/{bookingId}/services/{bsId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> removeServiceAjax(@PathVariable("bookingId") Long bookingId,
                                                                 @PathVariable("bsId") Long bsId) {
        try {
            invoiceService.removeServiceFromBooking(bsId);
            return ResponseEntity.ok(buildBookingServicesSummary(bookingId, "Đã xóa dịch vụ khỏi đơn đặt phòng."));
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "message", ex.getMessage() != null ? ex.getMessage() : "Không thể xóa dịch vụ."
            ));
        }
    }

    private Map<String, Object> buildBookingServicesSummary(Long bookingId, String message) {
        Booking booking = bookingService.findById(bookingId);
        List<BookingServiceItem> bookingServices = invoiceService.getBookingServices(bookingId);

        BigDecimal roomTotal = invoiceService.calculateRoomTotal(booking);
        BigDecimal serviceTotal = invoiceService.calculateServiceTotal(booking);
        BigDecimal discountAmount = invoiceService.calculateDiscountAmount(booking, roomTotal, serviceTotal);
        BigDecimal grandTotal = roomTotal.add(serviceTotal).subtract(discountAmount);
        if (grandTotal.compareTo(BigDecimal.ZERO) < 0) {
            grandTotal = BigDecimal.ZERO;
        }
        BigDecimal depositDeducted = invoiceService.calculateDepositDeducted(booking);
        BigDecimal remainingDue = invoiceService.calculateRemainingDue(booking, grandTotal);

        List<Map<String, Object>> items = new ArrayList<>();
        for (BookingServiceItem bs : bookingServices) {
            Map<String, Object> row = new HashMap<>();
            row.put("id", bs.getId());
            row.put("serviceName", bs.getService().getName());
            row.put("unit", bs.getService().getUnit());
            row.put("quantity", bs.getQuantity());
            row.put("unitPrice", bs.getUnitPrice());
            row.put("lineTotal", bs.getUnitPrice().multiply(BigDecimal.valueOf(bs.getQuantity())));
            items.add(row);
        }

        Map<String, Object> res = new HashMap<>();
        res.put("success", true);
        res.put("message", message);
        res.put("items", items);
        res.put("roomTotal", roomTotal);
        res.put("serviceTotal", serviceTotal);
        res.put("discountAmount", discountAmount);
        res.put("grandTotal", grandTotal);
        res.put("depositDeducted", depositDeducted);
        res.put("remainingDue", remainingDue);
        res.put("sepayQrUrl", sepayPaymentService.generateVietQrUrl(bookingId, remainingDue));
        return res;
    }
}
