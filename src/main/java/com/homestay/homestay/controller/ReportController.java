package com.homestay.homestay.controller;

import com.homestay.homestay.dto.report.*;
import com.homestay.homestay.entity.*;
import com.homestay.homestay.repository.*;
import com.homestay.homestay.service.AnalyticsReportService;
import com.homestay.homestay.service.InvoiceService;
import com.homestay.homestay.service.ReportService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/reports")
public class ReportController {

    private final ReportService reportService;
    private final RoomTypeRepository roomTypeRepo;
    private final RoomRepository roomRepo;
    private final BookingRepository bookingRepo;
    private final InvoiceRepository invoiceRepo;
    private final ServiceItemRepository serviceRepo;
    private final InvoiceService invoiceService;
    private final AnalyticsReportService analyticsReportService;

    public ReportController(ReportService reportService,
                            RoomTypeRepository roomTypeRepo,
                            RoomRepository roomRepo,
                            BookingRepository bookingRepo,
                            InvoiceRepository invoiceRepo,
                            ServiceItemRepository serviceRepo,
                            InvoiceService invoiceService,
                            AnalyticsReportService analyticsReportService) {
        this.reportService = reportService;
        this.roomTypeRepo = roomTypeRepo;
        this.roomRepo = roomRepo;
        this.bookingRepo = bookingRepo;
        this.invoiceRepo = invoiceRepo;
        this.serviceRepo = serviceRepo;
        this.invoiceService = invoiceService;
        this.analyticsReportService = analyticsReportService;
    }

    @GetMapping
    public String index(Model model) {
        model.addAttribute("title", "Trung tâm báo cáo Jasper");
        return "reports/index";
    }

    @GetMapping("/analytics")
    public String analytics(
            @RequestParam(value = "year", required = false) Integer year,
            @RequestParam(value = "month", required = false) Integer month,
            @RequestParam(value = "roomTypeId", required = false) Long roomTypeId,
            @RequestParam(value = "paymentMethod", required = false) String paymentMethod,
            @RequestParam(value = "bookingStatus", required = false) String bookingStatus,
            @RequestParam(value = "minTotal", required = false) BigDecimal minTotal,
            @RequestParam(value = "maxTotal", required = false) BigDecimal maxTotal,
            @RequestParam(value = "minNights", required = false) Integer minNights,
            @RequestParam(value = "sortBy", required = false) String sortBy,
            Model model) {
        Map<String, Object> data = analyticsReportService.buildMonthlyAnalytics(
                year, month, roomTypeId, paymentMethod, bookingStatus, minTotal, maxTotal, minNights, sortBy);
        model.addAttribute("title", "Thống kê & Báo cáo số liệu thực tế");
        model.addAllAttributes(data);
        return "reports/analytics";
    }

    @GetMapping("/room-types.pdf")
    public ResponseEntity<byte[]> roomTypes() {
        Map<String, Object> params = new HashMap<>();
        params.put("title", "DANH SÁCH HẠNG PHÒNG & BẢNG GIÁ");
        params.put("generatedDate", LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
        byte[] pdf = reportService.exportPdf(
                "room_types.jrxml",
                params,
                roomTypeRepo.findAll());

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=room-types.pdf")
                .body(pdf);
    }

    @GetMapping("/rooms.pdf")
    public ResponseEntity<byte[]> roomsReport() {
        List<Room> rooms = roomRepo.findAll();
        List<RoomReportItem> data = rooms.stream()
                .map(r -> new RoomReportItem(
                        r.getRoomNumber(),
                        r.getRoomType().getName(),
                        r.getRoomType().getPricePerNight(),
                        r.getStatus()
                ))
                .collect(Collectors.toList());

        Map<String, Object> params = new HashMap<>();
        params.put("title", "BÁO CÁO DANH SÁCH PHÒNG");
        params.put("generatedDate", LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));

        byte[] pdf = reportService.exportPdf("rooms.jrxml", params, data);

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=rooms-report.pdf")
                .body(pdf);
    }

    @GetMapping("/occupancy.pdf")
    public ResponseEntity<byte[]> occupancyReport() {
        List<RoomType> types = roomTypeRepo.findAll();
        List<Room> allRooms = roomRepo.findAll();

        List<OccupancyReportItem> data = new ArrayList<>();
        for (RoomType rt : types) {
            long total = allRooms.stream().filter(r -> r.getRoomType().getId().equals(rt.getId())).count();
            long occupied = allRooms.stream().filter(r -> r.getRoomType().getId().equals(rt.getId()) && "OCCUPIED".equals(r.getStatus())).count();
            double rate = (total > 0) ? ((double) occupied / total * 100) : 0.0;
            String rateStr = String.format("%.1f%%", rate);

            data.add(new OccupancyReportItem(rt.getName(), total, occupied, rateStr));
        }

        Map<String, Object> params = new HashMap<>();
        params.put("title", "BÁO CÁO CÔNG SUẤT PHÒNG");
        params.put("generatedDate", java.time.LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")));

        byte[] pdf = reportService.exportPdf("room_occupancy.jrxml", params, data);

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=occupancy-report.pdf")
                .body(pdf);
    }

    @GetMapping("/bookings.pdf")
    @SuppressWarnings("unchecked")
    public ResponseEntity<byte[]> bookingsReport(
            @RequestParam(value = "year", required = false) Integer year,
            @RequestParam(value = "month", required = false) Integer month,
            @RequestParam(value = "roomTypeId", required = false) Long roomTypeId,
            @RequestParam(value = "bookingStatus", required = false) String bookingStatus,
            @RequestParam(value = "minNights", required = false) Integer minNights) {
        DateTimeFormatter df = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        boolean hasFilter = year != null || month != null || roomTypeId != null
                || (bookingStatus != null && !bookingStatus.isBlank()) || minNights != null;

        List<BookingReportItem> data;
        String reportTitle = "BÁO CÁO DANH SÁCH ĐẶT PHÒNG";

        if (hasFilter) {
            Map<String, Object> analytics = analyticsReportService.buildMonthlyAnalytics(
                    year, month, roomTypeId, null, bookingStatus, null, null, minNights, null);
            List<Map<String, Object>> filtered = (List<Map<String, Object>>) analytics.get("filteredBookings");
            String periodLabel = String.valueOf(analytics.get("periodLabel"));
            reportTitle = "BÁO CÁO ĐẶT PHÒNG - " + periodLabel.toUpperCase();
            if (bookingStatus != null && !bookingStatus.isBlank()) {
                reportTitle += " (" + bookingStatus.trim().toUpperCase() + ")";
            }

            data = filtered.stream()
                    .map(b -> new BookingReportItem(
                            (Long) b.get("id"),
                            String.valueOf(b.get("customerName")),
                            String.valueOf(b.get("customerPhone")),
                            String.valueOf(b.get("roomNumber")),
                            b.get("checkIn") != null ? ((LocalDate) b.get("checkIn")).format(df) : "-",
                            b.get("checkOut") != null ? ((LocalDate) b.get("checkOut")).format(df) : "-",
                            String.valueOf(b.get("status"))
                    ))
                    .collect(Collectors.toList());

            if (data.isEmpty()) {
                data.add(new BookingReportItem(0L, "Không có dữ liệu khớp bộ lọc", "-", "-", "-", "-", "-"));
            }
        } else {
            List<Booking> bookings = bookingRepo.findAll();
            data = bookings.stream()
                    .map(b -> new BookingReportItem(
                            b.getId(),
                            b.getCustomer().getFullName(),
                            b.getCustomer().getPhone(),
                            b.getRoom().getRoomNumber(),
                            b.getCheckIn().format(df),
                            b.getCheckOut().format(df),
                            b.getStatus()
                    ))
                    .collect(Collectors.toList());
        }

        Map<String, Object> params = new HashMap<>();
        params.put("title", reportTitle);
        params.put("generatedDate", LocalDate.now().format(df));

        byte[] pdf = reportService.exportPdf("bookings.jrxml", params, data);

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=bookings-report.pdf")
                .body(pdf);
    }

    @GetMapping("/invoices/{id}.pdf")
    public ResponseEntity<byte[]> invoiceReport(@PathVariable("id") Long id) {
        Invoice invoice = invoiceService.findById(id);
        Booking booking = invoice.getBooking();
        List<BookingServiceItem> bookingServices = invoiceService.getBookingServices(booking.getId());

        DateTimeFormatter df = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
        DecimalFormat currencyFormat = new DecimalFormat("#,##0 VNĐ");

        List<InvoiceReportItem> data = new ArrayList<>();
        // Dòng tiền phòng
        data.add(new InvoiceReportItem(
                "Tiền thuê phòng " + booking.getRoom().getRoomNumber() + " (" + booking.getRoom().getRoomType().getName() + ")",
                1,
                invoice.getRoomTotal(),
                invoice.getRoomTotal()
        ));

        // Các dịch vụ phát sinh
        for (BookingServiceItem bs : bookingServices) {
            BigDecimal total = bs.getUnitPrice().multiply(BigDecimal.valueOf(bs.getQuantity()));
            data.add(new InvoiceReportItem(
                    bs.getService().getName(),
                    bs.getQuantity(),
                    bs.getUnitPrice(),
                    total
            ));
        }

        // Dòng giảm giá mã đền bù (nếu có)
        if (invoice.getDiscountAmount() != null && invoice.getDiscountAmount().compareTo(BigDecimal.ZERO) > 0) {
            String voucherLabel = booking.getAppliedVoucherCode() != null
                    ? "Giảm giá Voucher đền bù (" + booking.getAppliedVoucherCode() + " - " + booking.getDiscountPercent() + "%)"
                    : "Giảm giá khuyến mãi / đền bù";
            data.add(new InvoiceReportItem(
                    voucherLabel,
                    1,
                    invoice.getDiscountAmount().negate(),
                    invoice.getDiscountAmount().negate()
            ));
        }

        Map<String, Object> params = new HashMap<>();
        params.put("title", "HÓA ĐƠN THANH TOÁN DỊCH VỤ");
        params.put("invoiceId", String.valueOf(invoice.getId()));
        params.put("customerName", booking.getCustomer().getFullName());
        params.put("phone", booking.getCustomer().getPhone() != null ? booking.getCustomer().getPhone() : "-");
        params.put("roomNumber", booking.getRoom().getRoomNumber());
        params.put("dates", booking.getCheckIn().format(df) + " - " + booking.getCheckOut().format(df));
        params.put("roomTotal", currencyFormat.format(invoice.getRoomTotal()));
        params.put("serviceTotal", currencyFormat.format(invoice.getServiceTotal()));
        BigDecimal depDeducted = invoice.getDepositDeducted() != null ? invoice.getDepositDeducted() : BigDecimal.ZERO;
        BigDecimal remPaid = (invoice.getRemainingAmount() != null && invoice.getRemainingAmount().compareTo(BigDecimal.ZERO) > 0)
                ? invoice.getRemainingAmount()
                : invoice.getTotal().subtract(depDeducted).max(BigDecimal.ZERO);

        params.put("discountAmount", invoice.getDiscountAmount() != null && invoice.getDiscountAmount().compareTo(BigDecimal.ZERO) > 0
                ? "- " + currencyFormat.format(invoice.getDiscountAmount()) : "0 VNĐ");
        params.put("depositDeducted", depDeducted.compareTo(BigDecimal.ZERO) > 0
                ? "- " + currencyFormat.format(depDeducted) : "0 VNĐ");
        params.put("remainingAmount", currencyFormat.format(remPaid));
        params.put("grandTotal", currencyFormat.format(invoice.getTotal()));
        params.put("paymentMethod", invoice.getPaymentMethod() != null ? invoice.getPaymentMethod() : "Tiền mặt");
        params.put("paidAt", invoice.getPaidAt() != null ? invoice.getPaidAt().format(dtf) : "-");
        params.put("isPaid", invoice.getPaidAt() != null);

        byte[] pdf = reportService.exportPdf("invoice_detail.jrxml", params, data);

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=invoice-" + id + ".pdf")
                .body(pdf);
    }

    @GetMapping("/revenue.pdf")
    @SuppressWarnings("unchecked")
    public ResponseEntity<byte[]> monthlyRevenueReport(
            @RequestParam(value = "year", required = false) Integer year,
            @RequestParam(value = "month", required = false) Integer month,
            @RequestParam(value = "roomTypeId", required = false) Long roomTypeId,
            @RequestParam(value = "paymentMethod", required = false) String paymentMethod,
            @RequestParam(value = "bookingStatus", required = false) String bookingStatus,
            @RequestParam(value = "minTotal", required = false) BigDecimal minTotal,
            @RequestParam(value = "maxTotal", required = false) BigDecimal maxTotal,
            @RequestParam(value = "minNights", required = false) Integer minNights,
            @RequestParam(value = "sortBy", required = false) String sortBy) {
        DecimalFormat currencyFormat = new DecimalFormat("#,##0 VNĐ");
        boolean hasFilter = year != null || month != null || roomTypeId != null
                || (paymentMethod != null && !paymentMethod.isBlank())
                || (bookingStatus != null && !bookingStatus.isBlank())
                || minTotal != null || maxTotal != null || minNights != null;

        List<RevenueReportItem> data = new ArrayList<>();
        BigDecimal grandTotal = BigDecimal.ZERO;
        String reportTitle = "BÁO CÁO DOANH THU THEO THÁNG";

        if (hasFilter) {
            Map<String, Object> analytics = analyticsReportService.buildMonthlyAnalytics(
                    year, month, roomTypeId, paymentMethod, bookingStatus, minTotal, maxTotal, minNights, sortBy);
            List<Map<String, Object>> filtered = (List<Map<String, Object>>) analytics.get("filteredInvoices");
            int selectedMonth = (Integer) analytics.get("selectedMonth");
            String periodLabel = String.valueOf(analytics.get("periodLabel"));
            reportTitle = "BÁO CÁO DOANH THU - " + periodLabel.toUpperCase();

            DateTimeFormatter groupFmt = (selectedMonth > 0)
                    ? DateTimeFormatter.ofPattern("dd/MM/yyyy")
                    : DateTimeFormatter.ofPattern("MM/yyyy");

            Map<String, List<Map<String, Object>>> grouped = new TreeMap<>();
            for (Map<String, Object> row : filtered) {
                java.time.LocalDateTime paidAt = (java.time.LocalDateTime) row.get("paidAt");
                String key = paidAt.format(groupFmt);
                grouped.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
            }

            for (Map.Entry<String, List<Map<String, Object>>> entry : grouped.entrySet()) {
                long count = entry.getValue().size();
                BigDecimal roomRev = entry.getValue().stream()
                        .map(r -> (BigDecimal) r.get("roomTotal")).reduce(BigDecimal.ZERO, BigDecimal::add);
                BigDecimal serviceRev = entry.getValue().stream()
                        .map(r -> (BigDecimal) r.get("serviceTotal")).reduce(BigDecimal.ZERO, BigDecimal::add);
                BigDecimal totalRev = entry.getValue().stream()
                        .map(r -> (BigDecimal) r.get("total")).reduce(BigDecimal.ZERO, BigDecimal::add);
                grandTotal = grandTotal.add(totalRev);
                data.add(new RevenueReportItem(entry.getKey(), count, roomRev, serviceRev, totalRev));
            }

            if (data.isEmpty()) {
                data.add(new RevenueReportItem(periodLabel, 0L, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
            }
        } else {
            List<Invoice> invoices = invoiceRepo.findAll();

            // Nhóm doanh thu theo Tháng/Năm
            Map<String, List<Invoice>> byMonth = invoices.stream()
                    .filter(i -> i.getPaidAt() != null)
                    .collect(Collectors.groupingBy(
                            i -> i.getPaidAt().format(DateTimeFormatter.ofPattern("MM/yyyy")),
                            TreeMap::new,
                            Collectors.toList()));

            for (Map.Entry<String, List<Invoice>> entry : byMonth.entrySet()) {
                String mKey = entry.getKey();
                long count = entry.getValue().size();
                BigDecimal roomRev = entry.getValue().stream().map(Invoice::getRoomTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
                BigDecimal serviceRev = entry.getValue().stream().map(Invoice::getServiceTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
                BigDecimal totalRev = entry.getValue().stream().map(Invoice::getTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
                grandTotal = grandTotal.add(totalRev);

                data.add(new RevenueReportItem(mKey, count, roomRev, serviceRev, totalRev));
            }

            if (data.isEmpty()) {
                data.add(new RevenueReportItem(LocalDate.now().format(DateTimeFormatter.ofPattern("MM/yyyy")), 0L, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
            }
        }

        Map<String, Object> params = new HashMap<>();
        params.put("title", reportTitle);
        params.put("generatedDate", LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
        params.put("totalRevenueAll", currencyFormat.format(grandTotal));

        byte[] pdf = reportService.exportPdf("monthly_revenue.jrxml", params, data);

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=monthly-revenue.pdf")
                .body(pdf);
    }

    @GetMapping("/services.pdf")
    public ResponseEntity<byte[]> servicesReport() {
        List<ServiceItem> services = serviceRepo.findAll();
        List<ServiceReportItem> data = services.stream()
                .map(s -> new ServiceReportItem(
                        s.getId(),
                        s.getName(),
                        s.getUnitPrice(),
                        s.getUnit()
                ))
                .collect(Collectors.toList());

        Map<String, Object> params = new HashMap<>();
        params.put("title", "BÁO CÁO DANH SÁCH DỊCH VỤ");
        params.put("generatedDate", LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));

        byte[] pdf = reportService.exportPdf("services.jrxml", params, data);

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=services-report.pdf")
                .body(pdf);
    }
}