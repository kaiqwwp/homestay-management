package com.homestay.homestay.config;

import com.homestay.homestay.entity.Room;
import com.homestay.homestay.entity.RoomType;
import com.homestay.homestay.entity.ServiceItem;
import com.homestay.homestay.entity.User;
import com.homestay.homestay.repository.RoomRepository;
import com.homestay.homestay.repository.RoomTypeRepository;
import com.homestay.homestay.repository.ServiceItemRepository;
import com.homestay.homestay.repository.UserRepository;
import com.homestay.homestay.service.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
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
                                             ServiceItemRepository serviceItemRepository) {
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

            // Đồng bộ tất cả các tài khoản CUSTOMER đã đăng ký thật vào bảng customers
            for (User u : userRepository.findAll()) {
                if ("CUSTOMER".equalsIgnoreCase(u.getRole()) && !"customer".equalsIgnoreCase(u.getUsername())) {
                    userService.syncOrCreateCustomerForUser(u, u.getEmail(), u.getPhone());
                }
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
                    // 10 phòng AVAILABLE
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
                    // 1 phòng MAINTENANCE
                    {"405", "MAINTENANCE", "1", "https://images.unsplash.com/photo-1540518614846-7eded433c457?auto=format&fit=crop&w=900&q=80"}
            };

            int addedAvailable = 0;
            int addedMaintenance = 0;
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
                    if ("AVAILABLE".equals(item[1])) addedAvailable++;
                    if ("MAINTENANCE".equals(item[1])) addedMaintenance++;
                }
            }

            // 4. Khởi tạo dịch vụ mặc định nếu chưa có
            if (serviceItemRepository.count() == 0) {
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

                serviceItemRepository.saveAll(List.of(s1, s2, s3, s4));
            }

            log.info("[DataInitializer] Đã thêm mới {} phòng AVAILABLE và {} phòng MAINTENANCE. Tổng hiện có: {} AVAILABLE, {} OCCUPIED, {} MAINTENANCE.",
                    addedAvailable, addedMaintenance,
                    roomRepository.countByStatus("AVAILABLE"),
                    roomRepository.countByStatus("OCCUPIED"),
                    roomRepository.countByStatus("MAINTENANCE"));
        };
    }
}
