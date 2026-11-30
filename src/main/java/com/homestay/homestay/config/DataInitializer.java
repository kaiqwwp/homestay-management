package com.homestay.homestay.config;

import com.homestay.homestay.entity.*;
import com.homestay.homestay.repository.*;
import com.homestay.homestay.service.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Configuration
public class DataInitializer {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    @Bean
    public CommandLineRunner initDefaultData(UserRepository userRepository,
                                             UserService userService,
                                             PasswordEncoder passwordEncoder,
                                             RoomTypeRepository roomTypeRepository,
                                             RoomRepository roomRepository,
                                             ServiceItemRepository serviceItemRepository,
                                             BookingRepository bookingRepository,
                                             BookingServiceRepository bookingServiceRepository,
                                             InvoiceRepository invoiceRepository) {
        return args -> {
            // 1. Khởi tạo tài khoản mặc định
            if (!userRepository.existsByUsername("admin")) {
                User admin = new User();
                admin.setUsername("admin");
                admin.setPassword(passwordEncoder.encode("admin123"));
                admin.setFullName("Quản trị viên Hệ thống");
                admin.setEmail("admin@homestay.com");
                admin.setRole("ADMIN");
                admin.setAuthProvider("LOCAL");
                userRepository.save(admin);
            }

            if (!userRepository.existsByUsername("staff")) {
                User staff = new User();
                staff.setUsername("staff");
                staff.setPassword(passwordEncoder.encode("staff123"));
                staff.setFullName("Nhân viên Lễ tân");
                staff.setEmail("staff@homestay.com");
                staff.setRole("STAFF");
                staff.setAuthProvider("LOCAL");
                userRepository.save(staff);
            }

            if (!userRepository.existsByUsername("customer")) {
                User customer = new User();
                customer.setUsername("customer");
                customer.setPassword(passwordEncoder.encode("admin123"));
                customer.setFullName("Khách hàng Thân thiết");
                customer.setEmail("customer@example.com");
                customer.setRole("CUSTOMER");
                customer.setAuthProvider("LOCAL");
                userRepository.save(customer);
            }

            // 2. Khởi tạo các hạng phòng nếu chưa có
            List<RoomType> roomTypes = roomTypeRepository.findAll();
            if (roomTypes.isEmpty()) {
                RoomType singleType = new RoomType();
                singleType.setName("Phòng đơn Standard");
                singleType.setPricePerNight(new BigDecimal("350000"));
                singleType.setCapacity(1);
                singleType.setDescription("Giường đơn êm ái, bàn làm việc, điều hòa, Wi-Fi tốc độ cao");

                RoomType doubleType = new RoomType();
                doubleType.setName("Phòng đôi Deluxe");
                doubleType.setPricePerNight(new BigDecimal("550000"));
                doubleType.setCapacity(2);
                doubleType.setDescription("Giường đôi King-size, ban công view vườn thoáng mát, minibar");

                RoomType familyType = new RoomType();
                familyType.setName("Phòng Gia đình Suite");
                familyType.setPricePerNight(new BigDecimal("900000"));
                familyType.setCapacity(4);
                familyType.setDescription("Hai giường đôi lớn, phòng khách sofa, bếp nhỏ và ban công rộng");

                roomTypes = roomTypeRepository.saveAll(List.of(singleType, doubleType, familyType));
            }

            RoomType rtSingle = roomTypes.get(0);
            RoomType rtDouble = roomTypes.size() > 1 ? roomTypes.get(1) : rtSingle;
            RoomType rtFamily = roomTypes.size() > 2 ? roomTypes.get(2) : rtDouble;

            // 3. Thêm 10 phòng ở trạng thái Có sẵn (AVAILABLE) và 1 phòng ở trạng thái Bảo trì (MAINTENANCE)
            String[][] seedRooms = {
                    {"103", "AVAILABLE", "0", "https://images.unsplash.com/photo-1631049307264-da0ec9d70304?auto=format&fit=crop&w=900&q=80"},
                    {"104", "AVAILABLE", "0", "https://images.unsplash.com/photo-1618773928121-c32242e63f39?auto=format&fit=crop&w=900&q=80"},
                    {"203", "AVAILABLE", "1", "https://images.unsplash.com/photo-1590490360182-c33d57733427?auto=format&fit=crop&w=900&q=80"},
                    {"204", "AVAILABLE", "1", "https://images.unsplash.com/photo-1595576508898-0ad5c879a061?auto=format&fit=crop&w=900&q=80"},
                    {"303", "AVAILABLE", "2", "https://images.unsplash.com/photo-1582719478250-c89cae4dc85b?auto=format&fit=crop&w=900&q=80"},
                    {"304", "AVAILABLE", "2", "https://images.unsplash.com/photo-1566665797739-1674de7a421a?auto=format&fit=crop&w=900&q=80"},
                    {"401", "AVAILABLE", "0", "https://images.unsplash.com/photo-1505693416388-ac5ce068fe85?auto=format&fit=crop&w=900&q=80"},
                    {"402", "AVAILABLE", "1", "https://images.unsplash.com/photo-1578683010236-d716f9a3f461?auto=format&fit=crop&w=900&q=80"},
                    {"403", "AVAILABLE", "1", "https://images.unsplash.com/photo-1611892440504-42a792e24d32?auto=format&fit=crop&w=900&q=80"},
                    {"404", "AVAILABLE", "2", "https://images.unsplash.com/photo-1591088398332-8a7791972843?auto=format&fit=crop&w=900&q=80"},
                    {"405", "MAINTENANCE", "1", "https://images.unsplash.com/photo-1540518614846-7eded433c457?auto=format&fit=crop&w=900&q=80"}
            };

            for (String[] item : seedRooms) {
                String roomNumber = item[0];
                if (!roomRepository.existsByRoomNumber(roomNumber)) {
                    Room room = new Room();
                    room.setRoomNumber(roomNumber);
                    room.setStatus(item[1]);
                    int typeIdx = Integer.parseInt(item[2]);
                    room.setRoomType(typeIdx == 0 ? rtSingle : (typeIdx == 1 ? rtDouble : rtFamily));
                    room.setImageUrl(item[3]);
                    roomRepository.save(room);
                }
            }

            // 4. Khởi tạo dịch vụ mặc định nếu chưa có
            List<ServiceItem> allServices = serviceItemRepository.findAll();
            if (allServices.isEmpty()) {
                ServiceItem s1 = new ServiceItem();
                s1.setName("Buffet sáng kiểu Á - Âu");
                s1.setUnitPrice(new BigDecimal("80000"));
                s1.setUnit("Suất");

                ServiceItem s2 = new ServiceItem();
                s2.setName("Thuê xe máy tay ga");
                s2.setUnitPrice(new BigDecimal("150000"));
                s2.setUnit("Ngày");

                ServiceItem s3 = new ServiceItem();
                s3.setName("Giặt ủi nhanh trong ngày");
                s3.setUnitPrice(new BigDecimal("40000"));
                s3.setUnit("Kg");

                ServiceItem s4 = new ServiceItem();
                s4.setName("Set tiệc nướng BBQ sân vườn");
                s4.setUnitPrice(new BigDecimal("350000"));
                s4.setUnit("Set");

                allServices = serviceItemRepository.saveAll(List.of(s1, s2, s3, s4));
            }

            // 5. Khởi tạo 10 tài khoản khách hàng mẫu (test1 - test10, mật khẩu: Vothanh1*) kèm lịch đặt phòng, dịch vụ và hóa đơn đa dạng
            String[][] demoUsers = {
                    // {username, fullName, phone, idNumber, email, roomNumber, status, checkInOffsetDays, nights, paymentMethod, note}
                    {"test1",  "Nguyễn Minh Anh",  "0912345601", "079201001234", "test1@homestay.vn",  "103", "CHECKED_OUT", "-25", "2", "QR SePay (MB Bank)",  "Nhận phòng sớm, cần thêm gối"},
                    {"test2",  "Trần Quốc Bảo",    "0987654302", "079098002345", "test2@homestay.vn",  "104", "CHECKED_OUT", "-18", "3", "Tiền mặt",            "Đi công tác 3 ngày"},
                    {"test3",  "Lê Thị Cẩm Vân",   "0909112203", "079300003456", "test3@homestay.vn",  "203", "CHECKED_OUT", "-12", "2", "QR SePay (MB Bank)",  "Kỷ niệm ngày cưới, phòng tầng cao"},
                    {"test4",  "Phạm Hoàng Dũng",  "0933445504", "079095004567", "test4@homestay.vn",  "204", "CHECKED_OUT", "-7",  "2", "Thẻ tín dụng / Ghi nợ", "Đi du lịch cuối tuần"},
                    {"test5",  "Võ Ngọc Hân",      "0977889905", "079302005678", "test5@homestay.vn",  "303", "CHECKED_OUT", "-4",  "2", "QR SePay (MB Bank)",  "Gia đình có 1 trẻ nhỏ"},
                    {"test6",  "Đặng Gia Huy",     "0918223306", "079099006789", "test6@homestay.vn",  "304", "PAID",        "-1",  "3", "QR SePay (MB Bank)",  "Đã thanh toán trước khi nhận phòng"},
                    {"test7",  "Bùi Thanh Trúc",   "0903667707", "079301007890", "test7@homestay.vn",  "401", "CHECKED_IN",  "0",   "2", "",                    "Đang lưu trú, đặt thêm dịch vụ"},
                    {"test8",  "Hoàng Đức Khải",   "0944556608", "079097008901", "test8@homestay.vn",  "402", "BOOKED",      "3",   "2", "",                    "Nhận phòng lúc 14h00"},
                    {"test9",  "Đỗ Mỹ Linh",       "0966778809", "079303009012", "test9@homestay.vn",  "403", "PENDING",     "5",   "3", "",                    "Yêu cầu phòng có ban công yên tĩnh"},
                    {"test10", "Ngô Tấn Phát",     "0922334410", "079096010123", "test10@homestay.vn", "404", "REJECTED",    "2",   "2", "",                    "Đặt phòng cuối tuần cho nhóm bạn"}
            };

            ServiceItem svBreakfast = allServices.get(0);
            ServiceItem svMotorbike = allServices.size() > 1 ? allServices.get(1) : svBreakfast;
            ServiceItem svLaundry   = allServices.size() > 2 ? allServices.get(2) : svBreakfast;
            ServiceItem svBbq       = allServices.size() > 3 ? allServices.get(3) : svBreakfast;

            int seededAccounts = 0;
            LocalDate today = LocalDate.now();
            String encodedDemoPassword = passwordEncoder.encode("Vothanh1*");

            for (int idx = 0; idx < demoUsers.length; idx++) {
                String[] row = demoUsers[idx];
                String username = row[0];
                if (userRepository.existsByUsername(username)) {
                    continue;
                }

                User u = new User();
                u.setUsername(username);
                u.setPassword(encodedDemoPassword);
                u.setFullName(row[1]);
                u.setPhone(row[2]);
                u.setIdNumber(row[3]);
                u.setEmail(row[4]);
                u.setRole("CUSTOMER");
                u.setAuthProvider("LOCAL");
                u = userRepository.save(u);
                seededAccounts++;

                Customer cust = userService.syncOrCreateCustomerForUser(u, u.getEmail(), u.getPhone());
                Room targetRoom = roomRepository.findByRoomNumber(row[5]).orElse(null);
                if (cust == null || targetRoom == null) {
                    continue;
                }

                String status = row[6];
                int offsetDays = Integer.parseInt(row[7]);
                int nights = Integer.parseInt(row[8]);
                String paymentMethod = row[9];
                String note = row[10];

                LocalDate checkIn = today.plusDays(offsetDays);
                LocalDate checkOut = checkIn.plusDays(nights);

                Booking booking = new Booking();
                booking.setCustomer(cust);
                booking.setRoom(targetRoom);
                booking.setCheckIn(checkIn);
                booking.setCheckOut(checkOut);
                booking.setStatus(status);
                booking.setNote(note);

                LocalDateTime createdTime = checkIn.minusDays(2).atTime(10, 15);
                booking.setCreatedAt(createdTime);

                if ("BOOKED".equals(status)) {
                    booking.setApprovedAt(createdTime.plusHours(1));
                } else if ("CHECKED_IN".equals(status)) {
                    booking.setApprovedAt(createdTime.plusHours(1));
                    booking.setCheckedInAt(checkIn.atTime(14, 0));
                    targetRoom.setStatus("OCCUPIED");
                    roomRepository.save(targetRoom);
                } else if ("PAID".equals(status)) {
                    booking.setApprovedAt(createdTime.plusHours(1));
                    booking.setCheckedInAt(checkIn.atTime(14, 0));
                    booking.setPaidAt(checkIn.atTime(18, 30));
                    targetRoom.setStatus("OCCUPIED");
                    roomRepository.save(targetRoom);
                } else if ("CHECKED_OUT".equals(status)) {
                    booking.setApprovedAt(createdTime.plusHours(1));
                    booking.setCheckedInAt(checkIn.atTime(14, 0));
                    booking.setPaidAt(checkOut.atTime(11, 15));
                    booking.setCheckedOutAt(checkOut.atTime(11, 30));
                } else if ("REJECTED".equals(status)) {
                    booking.setRejectedAt(createdTime.plusHours(2));
                    booking.setRejectReason("Phòng đang bảo trì điều hòa đột xuất");
                    booking.setCompensationDiscount(10);
                    booking.setCompensationCode("DENBU10-T10A");
                    booking.setCompensationUsed(false);
                }

                booking = bookingRepository.save(booking);

                // Gắn dịch vụ phát sinh đa dạng cho các đơn đã nhận phòng / đã thanh toán / đã trả phòng
                BigDecimal serviceTotal = BigDecimal.ZERO;
                if ("CHECKED_OUT".equals(status) || "PAID".equals(status) || "CHECKED_IN".equals(status)) {
                    serviceTotal = serviceTotal.add(addDemoService(bookingServiceRepository, booking, svBreakfast, (idx % 3) + 1, checkIn.atTime(7, 30)));
                    if (idx % 2 == 0) {
                        serviceTotal = serviceTotal.add(addDemoService(bookingServiceRepository, booking, svMotorbike, (idx % 2) + 1, checkIn.atTime(9, 0)));
                    }
                    if (idx == 1 || idx == 3 || idx == 5) {
                        serviceTotal = serviceTotal.add(addDemoService(bookingServiceRepository, booking, svBbq, 1, checkIn.atTime(19, 0)));
                    }
                    if (idx == 1 || idx == 4) {
                        serviceTotal = serviceTotal.add(addDemoService(bookingServiceRepository, booking, svLaundry, 2, checkIn.atTime(16, 0)));
                    }
                }

                // Tạo hóa đơn thật cho các đơn PAID và CHECKED_OUT để đầy đủ dữ liệu Báo cáo Doanh thu
                if ("CHECKED_OUT".equals(status) || "PAID".equals(status)) {
                    long actualNights = Math.max(1, ChronoUnit.DAYS.between(checkIn, checkOut));
                    BigDecimal roomTotal = targetRoom.getRoomType().getPricePerNight().multiply(BigDecimal.valueOf(actualNights));
                    Invoice invoice = new Invoice();
                    invoice.setBooking(booking);
                    invoice.setRoomTotal(roomTotal);
                    invoice.setServiceTotal(serviceTotal);
                    invoice.setDiscountAmount(BigDecimal.ZERO);
                    invoice.setTotal(roomTotal.add(serviceTotal));
                    invoice.setPaidAt(booking.getPaidAt() != null ? booking.getPaidAt() : LocalDateTime.now());
                    invoice.setPaymentMethod(paymentMethod.isEmpty() ? "Tiền mặt" : paymentMethod);
                    invoiceRepository.save(invoice);
                }
            }

            // Đồng bộ tất cả các tài khoản CUSTOMER đã đăng ký thật vào bảng customers
            for (User u : userRepository.findAll()) {
                if ("CUSTOMER".equalsIgnoreCase(u.getRole()) && !"customer".equalsIgnoreCase(u.getUsername())) {
                    userService.syncOrCreateCustomerForUser(u, u.getEmail(), u.getPhone());
                }
            }

            log.info("[DataInitializer] Đã khởi tạo thêm {} tài khoản test1-test10. Tổng hiện có: {} Users, {} Bookings, {} Invoices | Phòng: {} AVAILABLE, {} OCCUPIED, {} MAINTENANCE.",
                    seededAccounts,
                    userRepository.count(),
                    bookingRepository.count(),
                    invoiceRepository.count(),
                    roomRepository.countByStatus("AVAILABLE"),
                    roomRepository.countByStatus("OCCUPIED"),
                    roomRepository.countByStatus("MAINTENANCE"));
        };
    }

    private BigDecimal addDemoService(BookingServiceRepository repo,
                                      Booking booking,
                                      ServiceItem service,
                                      int qty,
                                      LocalDateTime usedAt) {
        BookingServiceItem item = new BookingServiceItem();
        item.setBooking(booking);
        item.setService(service);
        item.setQuantity(qty);
        item.setUnitPrice(service.getUnitPrice());
        item.setUsedAt(usedAt);
        repo.save(item);
        return service.getUnitPrice().multiply(BigDecimal.valueOf(qty));
    }
}
