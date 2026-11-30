package com.homestay.homestay.controller.api;

import com.homestay.homestay.dto.PaymentDto;
import com.homestay.homestay.dto.api.InvoiceApiResponse;
import com.homestay.homestay.service.InvoiceService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/invoices")
@PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
public class InvoiceApiController {

    private final InvoiceService invoiceService;

    public InvoiceApiController(InvoiceService invoiceService) {
        this.invoiceService = invoiceService;
    }

    @GetMapping
    public ResponseEntity<Page<InvoiceApiResponse>> getInvoices(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "10") int size) {
        Page<InvoiceApiResponse> result = invoiceService
                .filterInvoices(keyword, PageRequest.of(page, size))
                .map(InvoiceApiResponse::from);
        return ResponseEntity.ok(result);
    }

    @GetMapping("/{id}")
    public ResponseEntity<InvoiceApiResponse> getInvoiceById(@PathVariable("id") Long id) {
        return ResponseEntity.ok(InvoiceApiResponse.from(invoiceService.findById(id)));
    }

    @PostMapping("/checkout")
    public ResponseEntity<InvoiceApiResponse> checkout(
            @RequestParam("bookingId") Long bookingId,
            @RequestBody(required = false) PaymentDto paymentDto) {
        String method = (paymentDto != null && paymentDto.getPaymentMethod() != null) ? paymentDto.getPaymentMethod() : "Tiền mặt";
        return ResponseEntity.ok(InvoiceApiResponse.from(invoiceService.checkOutAndCreateInvoice(bookingId, method)));
    }
}
