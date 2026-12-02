package com.homestay.homestay.dto.api;

import com.homestay.homestay.entity.Booking;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class BookingApiResponse {
    private Long id;
    private Long customerId;
    private String customerName;
    private String customerPhone;
    private String customerEmail;
    private Long roomId;
    private String roomNumber;
    private String roomTypeName;
    private LocalDate checkIn;
    private LocalDate checkOut;
    private String status;
    private String bookingSource;
    private BigDecimal depositAmount;
    private Boolean depositPaid;
    private Boolean depositForfeited;
    private String note;
    private String appliedVoucherCode;
    private Integer discountPercent;
    private LocalDateTime createdAt;

    public static BookingApiResponse from(Booking booking) {
        BookingApiResponse dto = new BookingApiResponse();
        dto.setId(booking.getId());
        if (booking.getCustomer() != null) {
            dto.setCustomerId(booking.getCustomer().getId());
            dto.setCustomerName(booking.getCustomer().getFullName());
            dto.setCustomerPhone(booking.getCustomer().getPhone());
            dto.setCustomerEmail(booking.getCustomer().getEmail());
        }
        if (booking.getRoom() != null) {
            dto.setRoomId(booking.getRoom().getId());
            dto.setRoomNumber(booking.getRoom().getRoomNumber());
            if (booking.getRoom().getRoomType() != null) {
                dto.setRoomTypeName(booking.getRoom().getRoomType().getName());
            }
        }
        dto.setCheckIn(booking.getCheckIn());
        dto.setCheckOut(booking.getCheckOut());
        dto.setStatus(booking.getStatus());
        dto.setBookingSource(booking.getBookingSource());
        dto.setDepositAmount(booking.getDepositAmount());
        dto.setDepositPaid(booking.getDepositPaid());
        dto.setDepositForfeited(booking.getDepositForfeited());
        dto.setNote(booking.getNote());
        dto.setAppliedVoucherCode(booking.getAppliedVoucherCode());
        dto.setDiscountPercent(booking.getDiscountPercent());
        dto.setCreatedAt(booking.getCreatedAt());
        return dto;
    }
}
