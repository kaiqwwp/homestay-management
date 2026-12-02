package com.homestay.homestay.service;

import com.homestay.homestay.entity.*;
import com.homestay.homestay.repository.*;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class AnalyticsReportService {

    private final InvoiceRepository invoiceRepository;
    private final BookingRepository bookingRepository;
    private final BookingServiceRepository bookingServiceRepository;
    private final RoomTypeRepository roomTypeRepository;
    private final RoomRepository roomRepository;

    public AnalyticsReportService(InvoiceRepository invoiceRepository,
                                  BookingRepository bookingRepository,
                                  BookingServiceRepository bookingServiceRepository,
                                  RoomTypeRepository roomTypeRepository,
                                  RoomRepository roomRepository) {
        this.invoiceRepository = invoiceRepository;
        this.bookingRepository = bookingRepository;
        this.bookingServiceRepository = bookingServiceRepository;
        this.roomTypeRepository = roomTypeRepository;
        this.roomRepository = roomRepository;
    }

    public Map<String, Object> buildMonthlyAnalytics(Integer year,
                                                     Integer month,
                                                     Long roomTypeId,
                                                     String paymentMethod,
                                                     String bookingStatus,
                                                     BigDecimal minTotal,
                                                     BigDecimal maxTotal,
                                                     Integer minNights,
                                                     String sortBy) {
        LocalDate now = LocalDate.now();
        int selectedYear = (year != null && year >= 2020 && year <= 2100) ? year : now.getYear();
        int selectedMonth = (month != null && month >= 0 && month <= 12) ? month : now.getMonthValue();
        String selectedPayment = (paymentMethod != null) ? paymentMethod.trim() : "";
        String selectedStatus = (bookingStatus != null) ? bookingStatus.trim() : "";
        String selectedSort = (sortBy != null && !sortBy.isBlank()) ? sortBy.trim() : "paidAtDesc";

        List<Invoice> allInvoices = invoiceRepository.findAll();
        List<Booking> allBookings = bookingRepository.findAll();
        List<BookingServiceItem> allBookingServices = bookingServiceRepository.findAll();
        List<RoomType> allRoomTypes = roomTypeRepository.findAll();
        List<Room> allRooms = roomRepository.findAll();

        // Tập hợp các năm có dữ liệu + năm hiện tại
        Set<Integer> availableYears = new TreeSet<>(Comparator.reverseOrder());
        availableYears.add(now.getYear());
        for (Invoice inv : allInvoices) {
            if (inv.getPaidAt() != null) availableYears.add(inv.getPaidAt().getYear());
        }
        for (Booking b : allBookings) {
            if (b.getCheckIn() != null) availableYears.add(b.getCheckIn().getYear());
            if (b.getCreatedAt() != null) availableYears.add(b.getCreatedAt().getYear());
        }

        // Tập hợp các phương thức thanh toán thực tế trong DB
        Set<String> availablePaymentMethods = new TreeSet<>();
        for (Invoice inv : allInvoices) {
            if (inv.getPaymentMethod() != null && !inv.getPaymentMethod().isBlank()) {
                availablePaymentMethods.add(inv.getPaymentMethod().trim());
            }
        }

        // 1. Lọc danh sách hóa đơn theo kỳ (năm/tháng) + hạng phòng + phương thức + số liệu (minTotal, maxTotal, minNights)
        List<Map<String, Object>> filteredInvoices = new ArrayList<>();
        Set<Long> filteredInvoiceBookingIds = new HashSet<>();

        for (Invoice inv : allInvoices) {
            if (inv.getPaidAt() == null || inv.getBooking() == null) continue;
            if (inv.getPaidAt().getYear() != selectedYear) continue;
            if (selectedMonth > 0 && inv.getPaidAt().getMonthValue() != selectedMonth) continue;

            Booking b = inv.getBooking();
            if (roomTypeId != null && (b.getRoom() == null || b.getRoom().getRoomType() == null
                    || !roomTypeId.equals(b.getRoom().getRoomType().getId()))) {
                continue;
            }
            if (!selectedPayment.isEmpty()
                    && (inv.getPaymentMethod() == null || !inv.getPaymentMethod().trim().equalsIgnoreCase(selectedPayment))) {
                continue;
            }
            if (!selectedStatus.isEmpty() && !selectedStatus.equalsIgnoreCase(b.getStatus())) {
                continue;
            }

            BigDecimal total = safeAmount(inv.getTotal());
            if (minTotal != null && total.compareTo(minTotal) < 0) continue;
            if (maxTotal != null && total.compareTo(maxTotal) > 0) continue;

            long nights = calculateNights(b);
            if (minNights != null && nights < minNights) continue;

            filteredInvoiceBookingIds.add(b.getId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("invoiceId", inv.getId());
            row.put("bookingId", b.getId());
            row.put("paidAt", inv.getPaidAt());
            row.put("customerName", b.getCustomer() != null ? b.getCustomer().getFullName() : "-");
            row.put("customerPhone", b.getCustomer() != null ? b.getCustomer().getPhone() : "");
            row.put("roomNumber", b.getRoom() != null ? b.getRoom().getRoomNumber() : "-");
            row.put("roomTypeName", (b.getRoom() != null && b.getRoom().getRoomType() != null)
                    ? b.getRoom().getRoomType().getName() : "-");
            row.put("checkIn", b.getCheckIn());
            row.put("checkOut", b.getCheckOut());
            row.put("nights", nights);
            row.put("roomTotal", safeAmount(inv.getRoomTotal()));
            row.put("serviceTotal", safeAmount(inv.getServiceTotal()));
            row.put("discountAmount", safeAmount(inv.getDiscountAmount()));
            row.put("depositDeducted", safeAmount(inv.getDepositDeducted()));
            BigDecimal rem = inv.getRemainingAmount() != null && inv.getRemainingAmount().compareTo(BigDecimal.ZERO) > 0
                    ? inv.getRemainingAmount()
                    : total.subtract(safeAmount(inv.getDepositDeducted())).max(BigDecimal.ZERO);
            row.put("remainingAmount", rem);
            row.put("total", total);
            row.put("paymentMethod", inv.getPaymentMethod() != null ? inv.getPaymentMethod() : "Khác");
            row.put("status", b.getStatus());
            filteredInvoices.add(row);
        }

        // Sắp xếp hóa đơn theo tiêu chí số liệu
        Comparator<Map<String, Object>> invoiceComparator;
        switch (selectedSort) {
            case "totalDesc" -> invoiceComparator = Comparator.comparing((Map<String, Object> m) -> (BigDecimal) m.get("total")).reversed();
            case "totalAsc" -> invoiceComparator = Comparator.comparing((Map<String, Object> m) -> (BigDecimal) m.get("total"));
            case "serviceDesc" -> invoiceComparator = Comparator.comparing((Map<String, Object> m) -> (BigDecimal) m.get("serviceTotal")).reversed();
            case "nightsDesc" -> invoiceComparator = Comparator.comparing((Map<String, Object> m) -> (Long) m.get("nights")).reversed();
            default -> invoiceComparator = Comparator.comparing((Map<String, Object> m) -> (java.time.LocalDateTime) m.get("paidAt")).reversed();
        }
        filteredInvoices.sort(invoiceComparator);

        // 2. Lọc lượt đặt phòng trong kỳ (theo ngày tạo hoặc check-in trong kỳ)
        List<Map<String, Object>> filteredBookings = new ArrayList<>();
        Map<String, Long> statusCounts = new LinkedHashMap<>();
        for (String st : List.of("PENDING", "BOOKED", "CHECKED_IN", "PAID", "CHECKED_OUT", "REJECTED", "CANCELLED")) {
            statusCounts.put(st, 0L);
        }

        long totalNightsBooked = 0;
        BigDecimal forfeitedDepositTotal = BigDecimal.ZERO;
        for (Booking b : allBookings) {
            LocalDate refDate = b.getCheckIn() != null ? b.getCheckIn()
                    : (b.getCreatedAt() != null ? b.getCreatedAt().toLocalDate() : null);
            if (refDate == null) continue;
            if (refDate.getYear() != selectedYear) continue;
            if (selectedMonth > 0 && refDate.getMonthValue() != selectedMonth) continue;

            if (roomTypeId != null && (b.getRoom() == null || b.getRoom().getRoomType() == null
                    || !roomTypeId.equals(b.getRoom().getRoomType().getId()))) {
                continue;
            }
            long nights = calculateNights(b);
            if (minNights != null && nights < minNights) continue;

            // Đếm phân bố trạng thái trên toàn bộ đơn thuộc kỳ & hạng phòng
            statusCounts.merge(b.getStatus(), 1L, Long::sum);
            if (Boolean.TRUE.equals(b.getDepositForfeited()) && b.getDepositAmount() != null) {
                forfeitedDepositTotal = forfeitedDepositTotal.add(b.getDepositAmount());
            }

            if (!selectedStatus.isEmpty() && !selectedStatus.equalsIgnoreCase(b.getStatus())) {
                continue;
            }

            totalNightsBooked += nights;
            Map<String, Object> bRow = new LinkedHashMap<>();
            bRow.put("id", b.getId());
            bRow.put("customerName", b.getCustomer() != null ? b.getCustomer().getFullName() : "-");
            bRow.put("customerPhone", b.getCustomer() != null ? b.getCustomer().getPhone() : "");
            bRow.put("roomNumber", b.getRoom() != null ? b.getRoom().getRoomNumber() : "-");
            bRow.put("roomTypeName", (b.getRoom() != null && b.getRoom().getRoomType() != null)
                    ? b.getRoom().getRoomType().getName() : "-");
            bRow.put("checkIn", b.getCheckIn());
            bRow.put("checkOut", b.getCheckOut());
            bRow.put("nights", nights);
            bRow.put("status", b.getStatus());
            bRow.put("bookingSource", b.getBookingSourceLabel());
            bRow.put("depositAmount", safeAmount(b.getDepositAmount()));
            bRow.put("depositPaid", Boolean.TRUE.equals(b.getDepositPaid()));
            bRow.put("depositForfeited", Boolean.TRUE.equals(b.getDepositForfeited()));
            bRow.put("createdAt", b.getCreatedAt());
            filteredBookings.add(bRow);
        }
        filteredBookings.sort(Comparator.comparing((Map<String, Object> m) -> (Long) m.get("id")).reversed());

        // 3. Tính các chỉ số KPI tổng hợp từ hóa đơn thực thu đã lọc
        BigDecimal grandRevenue = BigDecimal.ZERO;
        BigDecimal roomRevenue = BigDecimal.ZERO;
        BigDecimal serviceRevenue = BigDecimal.ZERO;
        BigDecimal discountTotal = BigDecimal.ZERO;
        long paidNights = 0;

        for (Map<String, Object> row : filteredInvoices) {
            grandRevenue = grandRevenue.add((BigDecimal) row.get("total"));
            roomRevenue = roomRevenue.add((BigDecimal) row.get("roomTotal"));
            serviceRevenue = serviceRevenue.add((BigDecimal) row.get("serviceTotal"));
            discountTotal = discountTotal.add((BigDecimal) row.get("discountAmount"));
            paidNights += (Long) row.get("nights");
        }

        long invoiceCount = filteredInvoices.size();
        BigDecimal avgInvoice = invoiceCount > 0
                ? grandRevenue.divide(BigDecimal.valueOf(invoiceCount), 0, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        BigDecimal grossRevenue = roomRevenue.add(serviceRevenue);
        double roomSharePct = grossRevenue.compareTo(BigDecimal.ZERO) > 0
                ? roomRevenue.multiply(BigDecimal.valueOf(100)).divide(grossRevenue, 1, RoundingMode.HALF_UP).doubleValue()
                : 0.0;
        double serviceSharePct = grossRevenue.compareTo(BigDecimal.ZERO) > 0
                ? serviceRevenue.multiply(BigDecimal.valueOf(100)).divide(grossRevenue, 1, RoundingMode.HALF_UP).doubleValue()
                : 0.0;

        // So sánh với tháng trước (chỉ tính khi xem 1 tháng cụ thể)
        BigDecimal prevMonthRevenue = null;
        Double growthPercent = null;
        if (selectedMonth > 0) {
            YearMonth prevYm = YearMonth.of(selectedYear, selectedMonth).minusMonths(1);
            BigDecimal prevSum = BigDecimal.ZERO;
            for (Invoice inv : allInvoices) {
                if (inv.getPaidAt() == null || inv.getBooking() == null) continue;
                if (inv.getPaidAt().getYear() == prevYm.getYear()
                        && inv.getPaidAt().getMonthValue() == prevYm.getMonthValue()) {
                    if (roomTypeId != null && (inv.getBooking().getRoom() == null
                            || inv.getBooking().getRoom().getRoomType() == null
                            || !roomTypeId.equals(inv.getBooking().getRoom().getRoomType().getId()))) {
                        continue;
                    }
                    prevSum = prevSum.add(safeAmount(inv.getTotal()));
                }
            }
            prevMonthRevenue = prevSum;
            if (prevSum.compareTo(BigDecimal.ZERO) > 0) {
                growthPercent = grandRevenue.subtract(prevSum)
                        .multiply(BigDecimal.valueOf(100))
                        .divide(prevSum, 1, RoundingMode.HALF_UP)
                        .doubleValue();
            }
        }

        // 4. Dữ liệu biểu đồ doanh thu theo thời gian (Theo 12 tháng nếu month==0, hoặc theo từng ngày trong tháng nếu month>0)
        List<String> chartLabels = new ArrayList<>();
        List<BigDecimal> chartRoomData = new ArrayList<>();
        List<BigDecimal> chartServiceData = new ArrayList<>();
        List<Long> chartInvoiceCountData = new ArrayList<>();

        if (selectedMonth == 0) {
            for (int m = 1; m <= 12; m++) {
                final int targetM = m;
                chartLabels.add("Tháng " + m);
                BigDecimal rSum = BigDecimal.ZERO;
                BigDecimal sSum = BigDecimal.ZERO;
                long cSum = 0;
                for (Map<String, Object> row : filteredInvoices) {
                    java.time.LocalDateTime dt = (java.time.LocalDateTime) row.get("paidAt");
                    if (dt.getMonthValue() == targetM) {
                        rSum = rSum.add((BigDecimal) row.get("roomTotal"));
                        sSum = sSum.add((BigDecimal) row.get("serviceTotal"));
                        cSum++;
                    }
                }
                chartRoomData.add(rSum);
                chartServiceData.add(sSum);
                chartInvoiceCountData.add(cSum);
            }
        } else {
            int daysInMonth = YearMonth.of(selectedYear, selectedMonth).lengthOfMonth();
            for (int d = 1; d <= daysInMonth; d++) {
                final int targetD = d;
                chartLabels.add(String.format("%02d/%02d", d, selectedMonth));
                BigDecimal rSum = BigDecimal.ZERO;
                BigDecimal sSum = BigDecimal.ZERO;
                long cSum = 0;
                for (Map<String, Object> row : filteredInvoices) {
                    java.time.LocalDateTime dt = (java.time.LocalDateTime) row.get("paidAt");
                    if (dt.getDayOfMonth() == targetD) {
                        rSum = rSum.add((BigDecimal) row.get("roomTotal"));
                        sSum = sSum.add((BigDecimal) row.get("serviceTotal"));
                        cSum++;
                    }
                }
                chartRoomData.add(rSum);
                chartServiceData.add(sSum);
                chartInvoiceCountData.add(cSum);
            }
        }

        // 5. Tổng hợp doanh thu theo Hạng phòng
        Map<String, Map<String, Object>> byRoomTypeMap = new LinkedHashMap<>();
        for (RoomType rt : allRoomTypes) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("roomTypeName", rt.getName());
            entry.put("invoiceCount", 0L);
            entry.put("nights", 0L);
            entry.put("roomRevenue", BigDecimal.ZERO);
            entry.put("serviceRevenue", BigDecimal.ZERO);
            entry.put("totalRevenue", BigDecimal.ZERO);
            byRoomTypeMap.put(rt.getName(), entry);
        }
        for (Map<String, Object> row : filteredInvoices) {
            String rtName = (String) row.get("roomTypeName");
            Map<String, Object> entry = byRoomTypeMap.computeIfAbsent(rtName, k -> {
                Map<String, Object> e = new LinkedHashMap<>();
                e.put("roomTypeName", k);
                e.put("invoiceCount", 0L);
                e.put("nights", 0L);
                e.put("roomRevenue", BigDecimal.ZERO);
                e.put("serviceRevenue", BigDecimal.ZERO);
                e.put("totalRevenue", BigDecimal.ZERO);
                return e;
            });
            entry.put("invoiceCount", (Long) entry.get("invoiceCount") + 1);
            entry.put("nights", (Long) entry.get("nights") + (Long) row.get("nights"));
            entry.put("roomRevenue", ((BigDecimal) entry.get("roomRevenue")).add((BigDecimal) row.get("roomTotal")));
            entry.put("serviceRevenue", ((BigDecimal) entry.get("serviceRevenue")).add((BigDecimal) row.get("serviceTotal")));
            entry.put("totalRevenue", ((BigDecimal) entry.get("totalRevenue")).add((BigDecimal) row.get("total")));
        }

        List<Map<String, Object>> roomTypeBreakdown = new ArrayList<>(byRoomTypeMap.values());
        for (Map<String, Object> entry : roomTypeBreakdown) {
            BigDecimal tr = (BigDecimal) entry.get("totalRevenue");
            double pct = grandRevenue.compareTo(BigDecimal.ZERO) > 0
                    ? tr.multiply(BigDecimal.valueOf(100)).divide(grandRevenue, 1, RoundingMode.HALF_UP).doubleValue()
                    : 0.0;
            entry.put("sharePct", pct);
        }
        roomTypeBreakdown.sort(Comparator.comparing((Map<String, Object> m) -> (BigDecimal) m.get("totalRevenue")).reversed());

        // 6. Cơ cấu theo phương thức thanh toán
        Map<String, BigDecimal> paymentMethodTotals = new LinkedHashMap<>();
        Map<String, Long> paymentMethodCounts = new LinkedHashMap<>();
        for (Map<String, Object> row : filteredInvoices) {
            String pm = (String) row.get("paymentMethod");
            paymentMethodTotals.merge(pm, (BigDecimal) row.get("total"), BigDecimal::add);
            paymentMethodCounts.merge(pm, 1L, Long::sum);
        }

        // 7. Thống kê dịch vụ phát sinh tiêu thụ trên các hóa đơn đã lọc
        Map<String, Map<String, Object>> serviceUsageMap = new LinkedHashMap<>();
        for (BookingServiceItem bsi : allBookingServices) {
            if (bsi.getBooking() == null || !filteredInvoiceBookingIds.contains(bsi.getBooking().getId())) continue;
            if (bsi.getService() == null) continue;
            String sName = bsi.getService().getName();
            String unit = bsi.getService().getUnit() != null ? bsi.getService().getUnit() : "";
            int qty = bsi.getQuantity() != null ? bsi.getQuantity() : 0;
            BigDecimal lineTotal = safeAmount(bsi.getUnitPrice()).multiply(BigDecimal.valueOf(qty));

            Map<String, Object> entry = serviceUsageMap.computeIfAbsent(sName, k -> {
                Map<String, Object> e = new LinkedHashMap<>();
                e.put("serviceName", k);
                e.put("unit", unit);
                e.put("totalQty", 0L);
                e.put("totalRevenue", BigDecimal.ZERO);
                return e;
            });
            entry.put("totalQty", (Long) entry.get("totalQty") + qty);
            entry.put("totalRevenue", ((BigDecimal) entry.get("totalRevenue")).add(lineTotal));
        }
        List<Map<String, Object>> topServices = new ArrayList<>(serviceUsageMap.values());
        topServices.sort(Comparator.comparing((Map<String, Object> m) -> (BigDecimal) m.get("totalRevenue")).reversed());

        // 8. Công suất phòng hiện tại của khách sạn
        long totalRooms = allRooms.size();
        long occupiedRooms = allRooms.stream().filter(r -> "OCCUPIED".equalsIgnoreCase(r.getStatus())).count();
        long availableRooms = allRooms.stream().filter(r -> "AVAILABLE".equalsIgnoreCase(r.getStatus())).count();
        long maintenanceRooms = allRooms.stream().filter(r -> "MAINTENANCE".equalsIgnoreCase(r.getStatus())).count();
        double occupancyRate = totalRooms > 0 ? Math.round(((double) occupiedRooms / totalRooms) * 1000.0) / 10.0 : 0.0;

        long totalBookingsCount = filteredBookings.size();
        long paidOrCompletedCount = statusCounts.getOrDefault("PAID", 0L) + statusCounts.getOrDefault("CHECKED_OUT", 0L);
        long cancelledOrRejectedCount = statusCounts.getOrDefault("CANCELLED", 0L) + statusCounts.getOrDefault("REJECTED", 0L);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("selectedYear", selectedYear);
        result.put("selectedMonth", selectedMonth);
        result.put("selectedRoomTypeId", roomTypeId);
        result.put("selectedPaymentMethod", selectedPayment);
        result.put("selectedBookingStatus", selectedStatus);
        result.put("minTotal", minTotal);
        result.put("maxTotal", maxTotal);
        result.put("minNights", minNights);
        result.put("selectedSort", selectedSort);
        result.put("periodLabel", selectedMonth == 0
                ? ("Cả năm " + selectedYear)
                : ("Tháng " + String.format("%02d/%d", selectedMonth, selectedYear)));

        result.put("availableYears", availableYears);
        result.put("availableRoomTypes", allRoomTypes);
        result.put("availablePaymentMethods", availablePaymentMethods);

        // KPIs
        result.put("grandRevenue", grandRevenue);
        result.put("roomRevenue", roomRevenue);
        result.put("serviceRevenue", serviceRevenue);
        result.put("discountTotal", discountTotal);
        result.put("forfeitedDepositTotal", forfeitedDepositTotal);
        result.put("invoiceCount", invoiceCount);
        result.put("avgInvoice", avgInvoice);
        result.put("paidNights", paidNights);
        result.put("roomSharePct", roomSharePct);
        result.put("serviceSharePct", serviceSharePct);
        result.put("prevMonthRevenue", prevMonthRevenue);
        result.put("growthPercent", growthPercent);

        result.put("totalBookingsCount", totalBookingsCount);
        result.put("totalNightsBooked", totalNightsBooked);
        result.put("paidOrCompletedCount", paidOrCompletedCount);
        result.put("cancelledOrRejectedCount", cancelledOrRejectedCount);
        result.put("statusCounts", statusCounts);

        result.put("totalRooms", totalRooms);
        result.put("occupiedRooms", occupiedRooms);
        result.put("availableRooms", availableRooms);
        result.put("maintenanceRooms", maintenanceRooms);
        result.put("occupancyRate", occupancyRate);

        // Charts
        result.put("chartLabels", chartLabels);
        result.put("chartRoomData", chartRoomData);
        result.put("chartServiceData", chartServiceData);
        result.put("chartInvoiceCountData", chartInvoiceCountData);
        result.put("paymentMethodLabels", new ArrayList<>(paymentMethodTotals.keySet()));
        result.put("paymentMethodValues", new ArrayList<>(paymentMethodTotals.values()));
        result.put("paymentMethodCounts", paymentMethodCounts);

        // Detailed tables
        result.put("roomTypeBreakdown", roomTypeBreakdown);
        result.put("topServices", topServices);
        result.put("filteredInvoices", filteredInvoices);
        result.put("filteredBookings", filteredBookings);

        return result;
    }

    private BigDecimal safeAmount(BigDecimal val) {
        return val != null ? val : BigDecimal.ZERO;
    }

    private long calculateNights(Booking b) {
        if (b == null || b.getCheckIn() == null || b.getCheckOut() == null) return 1L;
        long days = ChronoUnit.DAYS.between(b.getCheckIn(), b.getCheckOut());
        return Math.max(1L, days);
    }
}
