package com.homestay.homestay.dto.api;

import com.homestay.homestay.entity.Invoice;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class InvoiceApiResponse {
    private Long id;
    private Long bookingId;
    private String customerName;
    private String customerPhone;
    private String roomNumber;
    private BigDecimal roomTotal;
    private BigDecimal serviceTotal;
    private BigDecimal discountAmount;
    private BigDecimal depositDeducted;
    private BigDecimal remainingAmount;
    private BigDecimal total;
    private String paymentMethod;
    private String paymentReference;
    private LocalDateTime paidAt;

    public static InvoiceApiResponse from(Invoice invoice) {
        InvoiceApiResponse dto = new InvoiceApiResponse();
        dto.setId(invoice.getId());
        if (invoice.getBooking() != null) {
            dto.setBookingId(invoice.getBooking().getId());
            if (invoice.getBooking().getCustomer() != null) {
                dto.setCustomerName(invoice.getBooking().getCustomer().getFullName());
                dto.setCustomerPhone(invoice.getBooking().getCustomer().getPhone());
            }
            if (invoice.getBooking().getRoom() != null) {
                dto.setRoomNumber(invoice.getBooking().getRoom().getRoomNumber());
            }
        }
        dto.setRoomTotal(invoice.getRoomTotal());
        dto.setServiceTotal(invoice.getServiceTotal());
        dto.setDiscountAmount(invoice.getDiscountAmount());
        dto.setDepositDeducted(invoice.getDepositDeducted());
        dto.setRemainingAmount(invoice.getRemainingAmount());
        dto.setTotal(invoice.getTotal());
        dto.setPaymentMethod(invoice.getPaymentMethod());
        dto.setPaymentReference(invoice.getPaymentReference());
        dto.setPaidAt(invoice.getPaidAt());
        return dto;
    }
}
