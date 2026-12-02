package com.homestay.homestay.service;

import com.homestay.homestay.dto.BookingDto;
import com.homestay.homestay.dto.BookingSearchDto;
import com.homestay.homestay.entity.Booking;
import com.homestay.homestay.entity.Customer;
import com.homestay.homestay.entity.Room;
import com.homestay.homestay.exception.BusinessException;
import com.homestay.homestay.exception.ResourceNotFoundException;
import com.homestay.homestay.repository.BookingRepository;
import com.homestay.homestay.repository.CustomerRepository;
import com.homestay.homestay.repository.RoomRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class BookingService {

    public static final BigDecimal DEPOSIT_RATE_PERCENT = new BigDecimal("5");

    private final BookingRepository bookingRepository;
    private final CustomerRepository customerRepository;
    private final RoomRepository roomRepository;
    private final EmailService emailService;

    @Autowired(required = false)
    private RealtimeEventService realtimeEventService;

    public BookingService(BookingRepository bookingRepository,
                          CustomerRepository customerRepository,
                          RoomRepository roomRepository,
                          EmailService emailService) {
        this.bookingRepository = bookingRepository;
        this.customerRepository = customerRepository;
        this.roomRepository = roomRepository;
        this.emailService = emailService;
    }

    public Page<Booking> filterBookings(BookingSearchDto searchDto, Pageable pageable) {
        String status = (searchDto != null && searchDto.getStatus() != null && !searchDto.getStatus().isBlank()) ? searchDto.getStatus() : null;
        LocalDate fromDate = (searchDto != null) ? searchDto.getFromDate() : null;
        LocalDate toDate = (searchDto != null) ? searchDto.getToDate() : null;
        String keyword = (searchDto != null && searchDto.getKeyword() != null && !searchDto.getKeyword().isBlank()) ? searchDto.getKeyword().trim() : null;

        return bookingRepository.filterBookings(status, fromDate, toDate, keyword, pageable);
    }

    public Page<Booking> filterBookingsByCustomerEmail(String email, BookingSearchDto searchDto, Pageable pageable) {
        if (email == null || email.isBlank()) {
            return Page.empty(pageable);
        }
        String status = (searchDto != null && searchDto.getStatus() != null && !searchDto.getStatus().isBlank()) ? searchDto.getStatus() : null;
        LocalDate fromDate = (searchDto != null) ? searchDto.getFromDate() : null;
        LocalDate toDate = (searchDto != null) ? searchDto.getToDate() : null;
        String keyword = (searchDto != null && searchDto.getKeyword() != null && !searchDto.getKeyword().isBlank()) ? searchDto.getKeyword().trim() : null;

        return bookingRepository.filterBookingsByCustomerEmail(email.trim(), status, fromDate, toDate, keyword, pageable);
    }

    public List<Booking> findAvailableVouchersByEmail(String email) {
        if (email == null || email.isBlank()) {
            return Collections.emptyList();
        }
        return bookingRepository.findAvailableVouchersByEmail(email.trim());
    }

    public List<Booking> findAll() {
        return bookingRepository.findAll();
    }

    public BigDecimal calculateInitialRoomTotal(Room room, LocalDate checkIn, LocalDate checkOut) {
        if (room == null || room.getRoomType() == null || room.getRoomType().getPricePerNight() == null) {
            return BigDecimal.ZERO;
        }
        long nights = (checkIn != null && checkOut != null) ? ChronoUnit.DAYS.between(checkIn, checkOut) : 1L;
        if (nights <= 0) {
            nights = 1L;
        }
        return room.getRoomType().getPricePerNight().multiply(BigDecimal.valueOf(nights));
    }

    /**
     * Tính tiền đặt cọc bắt buộc = 5% giá trị tiền phòng ban đầu (chưa gồm dịch vụ phát sinh).
     * Áp dụng cho toàn bộ phương thức đặt phòng (Website, Hotline, OTA, Mạng xã hội, Tại quầy).
     */
    public BigDecimal calculateRequiredDeposit(Room room, LocalDate checkIn, LocalDate checkOut) {
        BigDecimal roomTotal = calculateInitialRoomTotal(room, checkIn, checkOut);
        if (roomTotal.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        return roomTotal.multiply(DEPOSIT_RATE_PERCENT)
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
    }

    public Booking findById(Long id) {
        return bookingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn đặt phòng với mã: " + id));
    }

    @Transactional
    public Booking create(BookingDto dto) {
        validateBookingDates(dto.getCheckIn(), dto.getCheckOut());

        Customer customer;
        boolean isInternalOrTestCall = (dto.getCustomerId() != null);
        if (isInternalOrTestCall) {
            customer = customerRepository.findById(dto.getCustomerId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy khách hàng với mã: " + dto.getCustomerId()));
        } else {
            String fullName = dto.getCustomerFullName() != null ? dto.getCustomerFullName().trim() : "";
            String phone = dto.getCustomerPhone() != null ? dto.getCustomerPhone().trim() : "";
            String email = dto.getCustomerEmail() != null ? dto.getCustomerEmail().trim() : "";
            String idNumber = dto.getCustomerIdNumber() != null ? dto.getCustomerIdNumber().trim() : "";

            if (fullName.isEmpty()) {
                throw new BusinessException("Vui lòng nhập họ và tên người đặt phòng.");
            }
            if (phone.isEmpty()) {
                throw new BusinessException("Vui lòng nhập số điện thoại liên hệ.");
            }

            Optional<Customer> existing = Optional.empty();
            if (!email.isEmpty()) {
                existing = customerRepository.findFirstByEmailIgnoreCase(email);
            }
            if (existing.isEmpty() && !phone.isEmpty()) {
                existing = customerRepository.findFirstByPhone(phone);
            }

            customer = existing.orElseGet(Customer::new);
            customer.setFullName(fullName);
            customer.setPhone(phone);
            if (!email.isEmpty()) {
                customer.setEmail(email);
            }
            if (!idNumber.isEmpty()) {
                customer.setIdNumber(idNumber);
            }
            customer = customerRepository.save(customer);
        }

        Room room = roomRepository.findById(dto.getRoomId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phòng với mã: " + dto.getRoomId()));

        if ("MAINTENANCE".equalsIgnoreCase(room.getStatus())) {
            throw new BusinessException("Phòng " + room.getRoomNumber() + " đang bảo trì, không thể đặt.");
        }

        // Kiểm tra trùng lịch
        List<Booking> conflicts = bookingRepository.findConflictingBookings(
                room.getId(), dto.getCheckIn(), dto.getCheckOut(), null
        );
        if (!conflicts.isEmpty()) {
            throw new BusinessException("Phòng " + room.getRoomNumber() + " đã có người đặt trong khoảng thời gian này.");
        }

        Booking booking = new Booking();
        booking.setCustomer(customer);
        booking.setRoom(room);
        booking.setCheckIn(dto.getCheckIn());
        booking.setCheckOut(dto.getCheckOut());

        LocalDateTime now = LocalDateTime.now();
        boolean directBookWithoutConfirm = isInternalOrTestCall || dto.isCreatedByStaff();
        BigDecimal requiredDeposit = calculateRequiredDeposit(room, dto.getCheckIn(), dto.getCheckOut());
        booking.setDepositAmount(requiredDeposit);
        booking.setDepositForfeited(false);

        if (directBookWithoutConfirm) {
            // Admin / Staff đặt hộ khách (Hotline, OTA, Mạng xã hội, Tại quầy): không cần bước duyệt -> chuyển thẳng BOOKED chờ Check-in
            booking.setStatus("BOOKED");
            booking.setApprovedAt(now);
            String src = (dto.getBookingSource() != null && !dto.getBookingSource().isBlank())
                    ? dto.getBookingSource().trim().toUpperCase()
                    : "HOTLINE";
            booking.setBookingSource(src);
            if (Boolean.TRUE.equals(dto.getDepositPaid())) {
                booking.setDepositPaid(true);
                booking.setDepositPaidAt(now);
            } else {
                booking.setDepositPaid(false);
            }
        } else {
            // Khách hàng tự đặt trên Website: bắt đầu ở PENDING (chờ khách sạn duyệt)
            booking.setStatus("PENDING");
            booking.setBookingSource("WEBSITE");
            booking.setDepositPaid(false);
        }

        booking.setNote(dto.getNote());
        booking.setCreatedAt(now);

        // Áp dụng mã giảm giá đền bù (nếu khách nhập)
        if (dto.getVoucherCode() != null && !dto.getVoucherCode().trim().isEmpty()) {
            String code = dto.getVoucherCode().trim().toUpperCase();
            Booking voucherSource = bookingRepository.findUnusedCompensationVoucher(code)
                    .orElseThrow(() -> new BusinessException("Mã giảm giá '" + code + "' không tồn tại hoặc đã được sử dụng."));
            voucherSource.setCompensationUsed(true);
            bookingRepository.save(voucherSource);

            booking.setAppliedVoucherCode(code);
            booking.setDiscountPercent(voucherSource.getCompensationDiscount() != null ? voucherSource.getCompensationDiscount() : 5);
        }

        Booking saved = bookingRepository.save(booking);
        if (emailService != null) {
            if ("BOOKED".equalsIgnoreCase(saved.getStatus())) {
                emailService.sendBookingConfirmation(saved);
            } else {
                emailService.sendBookingReceived(saved);
            }
        }
        if (realtimeEventService != null) {
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy");
            String msg;
            if ("BOOKED".equalsIgnoreCase(saved.getStatus())) {
                msg = String.format("Đơn đặt hộ mới #%d (%s - Chờ Check-in): Khách %s đặt Phòng %s (%s - %s)%s",
                        saved.getId(),
                        saved.getBookingSourceLabel(),
                        customer.getFullName(),
                        room.getRoomNumber(),
                        saved.getCheckIn().format(fmt),
                        saved.getCheckOut().format(fmt),
                        Boolean.TRUE.equals(saved.getDepositPaid()) ? " [Đã cọc 5%]" : " [Chưa cọc 5%]");
            } else {
                msg = String.format("Yêu cầu đặt phòng mới #%d (Chờ duyệt): Khách %s đặt Phòng %s (%s - %s)",
                        saved.getId(),
                        customer.getFullName(),
                        room.getRoomNumber(),
                        saved.getCheckIn().format(fmt),
                        saved.getCheckOut().format(fmt));
            }
            realtimeEventService.publishBookingEvent("BOOKING_CREATED", saved, msg);
        }
        return saved;
    }

    /**
     * Xác nhận khách hàng đã đóng tiền đặt cọc 5% giá trị tiền phòng ban đầu.
     */
    @Transactional
    public Booking confirmDeposit(Long id) {
        Booking booking = findById(id);
        if ("CANCELLED".equalsIgnoreCase(booking.getStatus())
                || "REJECTED".equalsIgnoreCase(booking.getStatus())
                || "PAID".equalsIgnoreCase(booking.getStatus())
                || "CHECKED_OUT".equalsIgnoreCase(booking.getStatus())) {
            throw new BusinessException("Không thể xác nhận tiền cọc cho đơn đã thanh toán, hoàn tất hoặc đã hủy.");
        }
        if (Boolean.TRUE.equals(booking.getDepositPaid())) {
            throw new BusinessException("Đơn đặt phòng #" + id + " đã được xác nhận đặt cọc 5% trước đó.");
        }
        if (booking.getBookingSource() == null || booking.getBookingSource().isBlank()
                || "WEBSITE".equalsIgnoreCase(booking.getBookingSource())) {
            throw new BusinessException("Đơn đặt qua Website sử dụng đặt cọc 5% tự động qua SePay, Admin/Lễ tân không cần xác nhận thủ công.");
        }

        BigDecimal depositAmt = booking.getDepositAmount();
        if (depositAmt == null || depositAmt.compareTo(BigDecimal.ZERO) <= 0) {
            depositAmt = calculateRequiredDeposit(booking.getRoom(), booking.getCheckIn(), booking.getCheckOut());
            booking.setDepositAmount(depositAmt);
        }

        booking.setDepositPaid(true);
        booking.setDepositPaidAt(LocalDateTime.now());
        booking.setDepositForfeited(false);
        Booking saved = bookingRepository.save(booking);

        if (realtimeEventService != null) {
            String amtStr = new DecimalFormat("#,##0").format(depositAmt) + " đ";
            String msg = String.format("Đã xác nhận nhận cọc 5%% (%s) cho Đơn #%d (Phòng %s - Khách %s). Khi hoàn tất lưu trú chỉ cần thanh toán phần còn lại!",
                    amtStr,
                    saved.getId(),
                    saved.getRoom().getRoomNumber(),
                    saved.getCustomer().getFullName());
            realtimeEventService.publishBookingEvent("BOOKING_DEPOSIT_PAID", saved, msg);
        }
        return saved;
    }

    /**
     * Khách sạn (Admin / Staff) CHẤP NHẬN yêu cầu đặt phòng
     */
    @Transactional
    public Booking approve(Long id) {
        Booking booking = findById(id);
        if (!"PENDING".equalsIgnoreCase(booking.getStatus())) {
            throw new BusinessException("Chỉ có thể chấp nhận các đơn đang ở trạng thái 'Chờ duyệt' (PENDING).");
        }

        booking.setStatus("BOOKED");
        booking.setApprovedAt(LocalDateTime.now());
        Booking saved = bookingRepository.save(booking);
        emailService.sendBookingConfirmation(saved);

        if (realtimeEventService != null) {
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy");
            String msg = String.format("Đặt phòng thành công! Đơn #%d (Phòng %s, %s - %s) của khách %s đã được khách sạn CHẤP NHẬN.",
                    saved.getId(),
                    saved.getRoom().getRoomNumber(),
                    saved.getCheckIn().format(fmt),
                    saved.getCheckOut().format(fmt),
                    saved.getCustomer().getFullName());
            realtimeEventService.publishBookingEvent("BOOKING_APPROVED", saved, msg);
        }
        return saved;
    }

    /**
     * Khách sạn (Admin / Staff) TỪ CHỐI yêu cầu đặt phòng và đền bù mã giảm giá 5-10%
     */
    @Transactional
    public Booking reject(Long id, String reason, Integer discountPercent) {
        Booking booking = findById(id);
        if (!"PENDING".equalsIgnoreCase(booking.getStatus()) && !"BOOKED".equalsIgnoreCase(booking.getStatus())) {
            throw new BusinessException("Chỉ có thể từ chối đơn khi khách chưa nhận phòng.");
        }

        int discount = (discountPercent != null) ? discountPercent : 5;
        if (discount < 5) discount = 5;
        if (discount > 10) discount = 10;

        String cleanReason = (reason != null && !reason.trim().isEmpty())
                ? reason.trim()
                : "Phòng đang có sự cố kỹ thuật đột xuất / trễ lịch bảo trì";

        String voucherCode = "DENBU" + discount + "-" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();

        booking.setStatus("REJECTED");
        booking.setRejectReason(cleanReason);
        booking.setCompensationDiscount(discount);
        booking.setCompensationCode(voucherCode);
        booking.setCompensationUsed(false);
        booking.setRejectedAt(LocalDateTime.now());

        Booking saved = bookingRepository.save(booking);

        if (emailService != null) {
            emailService.sendBookingRejectionWithVoucher(saved);
        }

        if (realtimeEventService != null) {
            String msg = String.format("Đơn đặt Phòng %s (#%d) bị từ chối do: %s. Tặng mã giảm giá đền bù %s (-%d%%) cho lần đặt tiếp theo!",
                    saved.getRoom().getRoomNumber(),
                    saved.getId(),
                    cleanReason,
                    voucherCode,
                    discount);
            realtimeEventService.publishBookingEvent("BOOKING_REJECTED", saved, msg);
        }
        return saved;
    }

    /**
     * Đến ngày check-in: Quản lý / Admin bấm confirm Checked-in để xác nhận khách đã nhận phòng (sau đó mới mở khóa nút Thanh toán)
     */
    @Transactional
    public Booking checkIn(Long id) {
        Booking booking = findById(id);
        if (!"BOOKED".equalsIgnoreCase(booking.getStatus())) {
            throw new BusinessException("Chỉ có thể xác nhận nhận phòng (Check-in) khi đơn đã được chấp nhận (BOOKED).");
        }

        booking.setStatus("CHECKED_IN");
        booking.setCheckedInAt(LocalDateTime.now());
        Room room = booking.getRoom();
        room.setStatus("OCCUPIED");
        roomRepository.save(room);

        Booking saved = bookingRepository.save(booking);
        if (realtimeEventService != null) {
            String msg = String.format("Khách %s đã nhận Phòng %s (Đơn #%d).",
                    saved.getCustomer().getFullName(),
                    room.getRoomNumber(),
                    saved.getId());
            realtimeEventService.publishBookingEvent("BOOKING_CHECKED_IN", saved, msg);
        }
        return saved;
    }

    /**
     * Giải phóng phòng về trống (AVAILABLE) và chuyển đơn từ PAID sang CHECKED_OUT (lưu lịch sử chi tiết)
     */
    @Transactional
    public Booking completeCheckoutAndReleaseRoom(Long id) {
        Booking booking = findById(id);
        if (!"PAID".equalsIgnoreCase(booking.getStatus()) && !"CHECKED_IN".equalsIgnoreCase(booking.getStatus())) {
            throw new BusinessException("Chỉ có thể giải phóng phòng khi đơn đã thanh toán (PAID).");
        }

        booking.setStatus("CHECKED_OUT");
        booking.setCheckedOutAt(LocalDateTime.now());
        Room room = booking.getRoom();
        room.setStatus("AVAILABLE");
        roomRepository.save(room);

        Booking saved = bookingRepository.save(booking);
        if (realtimeEventService != null) {
            String msg = String.format("Hoàn tất trả phòng đơn #%d: Phòng %s đã sẵn sàng đón khách mới.",
                    saved.getId(),
                    room.getRoomNumber());
            realtimeEventService.publishBookingEvent("BOOKING_CHECKED_OUT", saved, msg);
        }
        return saved;
    }

    @Transactional
    public Booking cancel(Long id) {
        Booking booking = findById(id);
        if (!"BOOKED".equalsIgnoreCase(booking.getStatus()) && !"PENDING".equalsIgnoreCase(booking.getStatus())) {
            throw new BusinessException("Chỉ có thể hủy đơn đặt phòng khi khách chưa nhận phòng.");
        }

        booking.setStatus("CANCELLED");
        boolean forfeited = false;
        if (Boolean.TRUE.equals(booking.getDepositPaid())
                && booking.getDepositAmount() != null
                && booking.getDepositAmount().compareTo(BigDecimal.ZERO) > 0) {
            // Chính sách: Hủy đơn sau khi đã đặt cọc -> mất 5% tiền cọc
            booking.setDepositForfeited(true);
            forfeited = true;
        }
        Booking saved = bookingRepository.save(booking);
        if (realtimeEventService != null) {
            String forfeitNote = forfeited
                    ? " — MẤT CỌC 5% (" + new DecimalFormat("#,##0").format(saved.getDepositAmount()) + " đ) theo chính sách hủy phòng!"
                    : "";
            String msg = String.format("Hủy đơn #%d: Đơn đặt Phòng %s của khách %s đã bị hủy%s",
                    saved.getId(),
                    saved.getRoom() != null ? saved.getRoom().getRoomNumber() : "",
                    saved.getCustomer() != null ? saved.getCustomer().getFullName() : "",
                    forfeitNote);
            realtimeEventService.publishBookingEvent("BOOKING_CANCELLED", saved, msg);
        }
        return saved;
    }

    public void validateBookingDates(LocalDate checkIn, LocalDate checkOut) {
        if (checkIn == null || checkOut == null) {
            throw new BusinessException("Ngày nhận phòng và ngày trả phòng không được để trống.");
        }
        LocalDate today = LocalDate.now();
        if (checkIn.isBefore(today)) {
            throw new BusinessException("Không được phép chọn ngày nhận phòng là ngày trong quá khứ.");
        }
        if (checkOut.isBefore(today.plusDays(1))) {
            throw new BusinessException("Không được phép chọn ngày trả phòng là ngày trong quá khứ.");
        }
        if (!checkOut.isAfter(checkIn)) {
            throw new BusinessException("Ngày trả phòng phải lớn hơn ngày nhận phòng ít nhất 1 ngày.");
        }
    }

    public Map<String, Object> getCalendarData(LocalDate startDate, int days) {
        if (startDate == null) {
            startDate = LocalDate.now();
        }
        if (days <= 0) {
            days = 14;
        }

        LocalDate endDate = startDate.plusDays(days);
        List<LocalDate> dates = new ArrayList<>();
        for (int i = 0; i < days; i++) {
            dates.add(startDate.plusDays(i));
        }

        List<Room> rooms = roomRepository.findAll();
        List<Booking> bookings = bookingRepository.findBookingsForSchedule(startDate, endDate);

        Map<Long, Map<LocalDate, String>> scheduleMatrix = new HashMap<>();
        Map<Long, Map<LocalDate, Long>> bookingIdMatrix = new HashMap<>();

        for (Room room : rooms) {
            Map<LocalDate, String> row = new HashMap<>();
            Map<LocalDate, Long> idRow = new HashMap<>();

            for (LocalDate date : dates) {
                row.put(date, "FREE");
                idRow.put(date, null);
            }

            for (Booking b : bookings) {
                if (b.getRoom().getId().equals(room.getId())) {
                    LocalDate cur = b.getCheckIn();
                    while (cur.isBefore(b.getCheckOut())) {
                        if (row.containsKey(cur)) {
                            row.put(cur, b.getStatus());
                            idRow.put(cur, b.getId());
                        }
                        cur = cur.plusDays(1);
                    }
                }
            }

            scheduleMatrix.put(room.getId(), row);
            bookingIdMatrix.put(room.getId(), idRow);
        }

        Map<String, Object> result = new HashMap<>();
        result.put("startDate", startDate);
        result.put("days", days);
        result.put("dates", dates);
        result.put("rooms", rooms);
        result.put("scheduleMatrix", scheduleMatrix);
        result.put("bookingIdMatrix", bookingIdMatrix);
        return result;
    }
}
