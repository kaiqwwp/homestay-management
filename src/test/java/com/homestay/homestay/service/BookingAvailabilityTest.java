package com.homestay.homestay.service;

import com.homestay.homestay.dto.BookingDto;
import com.homestay.homestay.entity.Booking;
import com.homestay.homestay.entity.Customer;
import com.homestay.homestay.entity.Room;
import com.homestay.homestay.entity.RoomType;
import com.homestay.homestay.exception.BusinessException;
import com.homestay.homestay.repository.BookingRepository;
import com.homestay.homestay.repository.CustomerRepository;
import com.homestay.homestay.repository.RoomRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class BookingAvailabilityTest {

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private RoomRepository roomRepository;

    @Mock
    private EmailService emailService;

    @InjectMocks
    private BookingService bookingService;

    private Customer customer;
    private Room room;

    @BeforeEach
    void setUp() {
        customer = new Customer();
        customer.setId(1L);
        customer.setFullName("Nguyễn Văn A");
        customer.setEmail("nguyenvana@gmail.com");

        RoomType roomType = new RoomType();
        roomType.setName("Phòng đơn");
        roomType.setPricePerNight(new BigDecimal("500000"));

        room = new Room();
        room.setId(10L);
        room.setRoomNumber("101");
        room.setRoomType(roomType);
        room.setStatus("AVAILABLE");
    }

    @Test
    @DisplayName("Ném BusinessException nếu ngày nhận/trả trong quá khứ hoặc ngày trả <= ngày nhận")
    void testValidateBookingDatesInvalid() {
        LocalDate checkIn = LocalDate.now().plusDays(2);
        LocalDate checkOut = LocalDate.now().plusDays(1);

        assertThrows(BusinessException.class, () -> {
            bookingService.validateBookingDates(checkIn, checkOut);
        });

        assertThrows(BusinessException.class, () -> {
            bookingService.validateBookingDates(checkIn, checkIn);
        });

        // Kiểm tra không cho phép chọn ngày nhận phòng trong quá khứ
        assertThrows(BusinessException.class, () -> {
            bookingService.validateBookingDates(LocalDate.now().minusDays(1), LocalDate.now().plusDays(1));
        });
    }

    @Test
    @DisplayName("Ném BusinessException nếu phòng đã có người đặt trong khoảng ngày trùng lịch")
    void testCreateBookingConflict() {
        BookingDto dto = new BookingDto();
        dto.setCustomerId(1L);
        dto.setRoomId(10L);
        dto.setCheckIn(LocalDate.now().plusDays(1));
        dto.setCheckOut(LocalDate.now().plusDays(5));

        when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
        when(roomRepository.findById(10L)).thenReturn(Optional.of(room));

        Booking existing = new Booking();
        existing.setId(99L);
        when(bookingRepository.findConflictingBookings(eq(10L), eq(dto.getCheckIn()), eq(dto.getCheckOut()), isNull()))
                .thenReturn(List.of(existing));

        assertThrows(BusinessException.class, () -> {
            bookingService.create(dto);
        });
    }

    @Test
    @DisplayName("Tạo đơn đặt phòng nội bộ thành công khi không bị trùng lịch")
    void testCreateBookingSuccess() {
        BookingDto dto = new BookingDto();
        dto.setCustomerId(1L);
        dto.setRoomId(10L);
        dto.setCheckIn(LocalDate.now().plusDays(3));
        dto.setCheckOut(LocalDate.now().plusDays(5));

        when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
        when(roomRepository.findById(10L)).thenReturn(Optional.of(room));
        when(bookingRepository.findConflictingBookings(eq(10L), eq(dto.getCheckIn()), eq(dto.getCheckOut()), isNull()))
                .thenReturn(Collections.emptyList());
        when(bookingRepository.save(any(Booking.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Booking created = bookingService.create(dto);

        assertNotNull(created);
        assertEquals("BOOKED", created.getStatus());
        assertNotNull(created.getCreatedAt());
        assertEquals(dto.getCheckIn(), created.getCheckIn());
        assertEquals(dto.getCheckOut(), created.getCheckOut());
    }

    @Test
    @DisplayName("Khách hàng đặt phòng trực tuyến bắt đầu ở trạng thái chờ duyệt (PENDING)")
    void testCreateCustomerBookingStartsPending() {
        BookingDto dto = new BookingDto();
        dto.setCustomerFullName("Võ Nhựt Thanh");
        dto.setCustomerPhone("0909556688");
        dto.setCustomerEmail("kodvnt61@gmail.com");
        dto.setCustomerIdNumber("012345678963");
        dto.setRoomId(10L);
        dto.setCheckIn(LocalDate.now().plusDays(2));
        dto.setCheckOut(LocalDate.now().plusDays(4));

        when(customerRepository.findFirstByPhone("0909556688")).thenReturn(Optional.of(customer));
        when(customerRepository.save(any(Customer.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(roomRepository.findById(10L)).thenReturn(Optional.of(room));
        when(bookingRepository.findConflictingBookings(eq(10L), eq(dto.getCheckIn()), eq(dto.getCheckOut()), isNull()))
                .thenReturn(Collections.emptyList());
        when(bookingRepository.save(any(Booking.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Booking created = bookingService.create(dto);

        assertNotNull(created);
        assertEquals("PENDING", created.getStatus());
    }

    @Test
    @DisplayName("Admin duyệt đơn (approve): chuyển từ PENDING sang BOOKED và ghi nhận approvedAt")
    void testApproveBooking() {
        Booking booking = new Booking();
        booking.setId(50L);
        booking.setStatus("PENDING");
        booking.setCustomer(customer);
        booking.setRoom(room);
        booking.setCheckIn(LocalDate.now().plusDays(1));
        booking.setCheckOut(LocalDate.now().plusDays(2));

        when(bookingRepository.findById(50L)).thenReturn(Optional.of(booking));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Booking approved = bookingService.approve(50L);

        assertEquals("BOOKED", approved.getStatus());
        assertNotNull(approved.getApprovedAt());
    }

    @Test
    @DisplayName("Admin từ chối đơn (reject): chuyển sang REJECTED và sinh mã Voucher đền bù DENBU10")
    void testRejectBookingGeneratesVoucher() {
        Booking booking = new Booking();
        booking.setId(51L);
        booking.setStatus("PENDING");
        booking.setCustomer(customer);
        booking.setRoom(room);

        when(bookingRepository.findById(51L)).thenReturn(Optional.of(booking));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Booking rejected = bookingService.reject(51L, "Phòng bảo trì đột xuất", 10);

        assertEquals("REJECTED", rejected.getStatus());
        assertEquals("Phòng bảo trì đột xuất", rejected.getRejectReason());
        assertEquals(10, rejected.getCompensationDiscount());
        assertNotNull(rejected.getCompensationCode());
        assertTrue(rejected.getCompensationCode().startsWith("DENBU10-"));
        assertNotNull(rejected.getRejectedAt());
    }

    @Test
    @DisplayName("Nhận phòng (Check-in): chuyển booking từ BOOKED sang CHECKED_IN và room sang OCCUPIED")
    void testCheckIn() {
        Booking booking = new Booking();
        booking.setId(50L);
        booking.setStatus("BOOKED");
        booking.setRoom(room);

        when(bookingRepository.findById(50L)).thenReturn(Optional.of(booking));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Booking result = bookingService.checkIn(50L);

        assertEquals("CHECKED_IN", result.getStatus());
        assertNotNull(result.getCheckedInAt());
        assertEquals("OCCUPIED", room.getStatus());
        verify(roomRepository).save(room);
    }

    @Test
    @DisplayName("Giải phóng phòng sau khi đã PAID (completeCheckoutAndReleaseRoom): chuyển sang CHECKED_OUT và mở khóa phòng AVAILABLE")
    void testReleaseRoomAfterPaid() {
        room.setStatus("OCCUPIED");
        Booking booking = new Booking();
        booking.setId(50L);
        booking.setStatus("PAID");
        booking.setRoom(room);

        when(bookingRepository.findById(50L)).thenReturn(Optional.of(booking));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Booking result = bookingService.completeCheckoutAndReleaseRoom(50L);

        assertEquals("CHECKED_OUT", result.getStatus());
        assertNotNull(result.getCheckedOutAt());
        assertEquals("AVAILABLE", room.getStatus());
        verify(roomRepository).save(room);
    }

    @Test
    @DisplayName("Hủy đơn đặt phòng khi đang BOOKED chuyển sang CANCELLED")
    void testCancelBooking() {
        Booking booking = new Booking();
        booking.setId(50L);
        booking.setStatus("BOOKED");

        when(bookingRepository.findById(50L)).thenReturn(Optional.of(booking));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Booking result = bookingService.cancel(50L);

        assertEquals("CANCELLED", result.getStatus());
        assertFalse(Boolean.TRUE.equals(result.getDepositForfeited()));
    }

    @Test
    @DisplayName("Admin/Staff đặt hộ qua Hotline/OTA bỏ qua PENDING -> chuyển thẳng BOOKED chờ Check-in và tính đúng cọc 5%")
    void testStaffCreateBookingSkipsApprovalAndCalculates5PercentDeposit() {
        BookingDto dto = new BookingDto();
        dto.setCustomerFullName("Trần Hotline");
        dto.setCustomerPhone("0909111222");
        dto.setCustomerEmail("hotline@example.com");
        dto.setRoomId(10L);
        dto.setCheckIn(LocalDate.now().plusDays(1));
        dto.setCheckOut(LocalDate.now().plusDays(3)); // 2 đêm x 500,000 = 1,000,000 -> cọc 5% = 50,000
        dto.setCreatedByStaff(true);
        dto.setBookingSource("HOTLINE");
        dto.setDepositPaid(true);

        when(customerRepository.findFirstByEmailIgnoreCase("hotline@example.com")).thenReturn(Optional.empty());
        when(customerRepository.findFirstByPhone("0909111222")).thenReturn(Optional.empty());
        when(customerRepository.save(any(Customer.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(roomRepository.findById(10L)).thenReturn(Optional.of(room));
        when(bookingRepository.findConflictingBookings(eq(10L), eq(dto.getCheckIn()), eq(dto.getCheckOut()), isNull()))
                .thenReturn(Collections.emptyList());
        when(bookingRepository.save(any(Booking.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Booking created = bookingService.create(dto);

        assertEquals("BOOKED", created.getStatus());
        assertNotNull(created.getApprovedAt());
        assertEquals("HOTLINE", created.getBookingSource());
        assertEquals(new BigDecimal("50000"), created.getDepositAmount());
        assertTrue(Boolean.TRUE.equals(created.getDepositPaid()));
        assertNotNull(created.getDepositPaidAt());
    }

    @Test
    @DisplayName("Hủy đơn đã đóng cọc 5% -> đánh dấu mất 5% tiền cọc (depositForfeited = true)")
    void testCancelBookingAfterDepositForfeits5Percent() {
        Booking booking = new Booking();
        booking.setId(52L);
        booking.setStatus("BOOKED");
        booking.setCustomer(customer);
        booking.setRoom(room);
        booking.setDepositAmount(new BigDecimal("50000"));
        booking.setDepositPaid(true);

        when(bookingRepository.findById(52L)).thenReturn(Optional.of(booking));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Booking cancelled = bookingService.cancel(52L);

        assertEquals("CANCELLED", cancelled.getStatus());
        assertTrue(Boolean.TRUE.equals(cancelled.getDepositForfeited()));
    }

    @Test
    @DisplayName("Xác nhận thu cọc 5% thủ công (confirmDeposit) cho đơn đặt hộ Hotline/OTA thành công; đơn Website bị chặn xác nhận tay")
    void testConfirmDeposit() {
        Booking booking = new Booking();
        booking.setId(53L);
        booking.setStatus("BOOKED");
        booking.setBookingSource("HOTLINE");
        booking.setCustomer(customer);
        booking.setRoom(room);
        booking.setCheckIn(LocalDate.now().plusDays(1));
        booking.setCheckOut(LocalDate.now().plusDays(3));
        booking.setDepositAmount(new BigDecimal("50000"));
        booking.setDepositPaid(false);

        when(bookingRepository.findById(53L)).thenReturn(Optional.of(booking));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Booking confirmed = bookingService.confirmDeposit(53L);

        assertTrue(Boolean.TRUE.equals(confirmed.getDepositPaid()));
        assertNotNull(confirmed.getDepositPaidAt());
        assertFalse(Boolean.TRUE.equals(confirmed.getDepositForfeited()));

        // Đơn đặt qua Website phải tự động qua SePay -> không cho Admin/Staff confirm tay
        Booking webBooking = new Booking();
        webBooking.setId(54L);
        webBooking.setStatus("BOOKED");
        webBooking.setBookingSource("WEBSITE");
        webBooking.setDepositPaid(false);
        when(bookingRepository.findById(54L)).thenReturn(Optional.of(webBooking));

        assertThrows(BusinessException.class, () -> bookingService.confirmDeposit(54L));
    }
}
