package com.homestay.homestay.security;

import com.homestay.homestay.entity.Booking;
import com.homestay.homestay.entity.User;
import com.homestay.homestay.repository.BookingRepository;
import com.homestay.homestay.repository.UserRepository;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
public class SecurityRbacAndFixesTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private Filter springSecurityFilterChain;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private UserRepository userRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setup() {
        mockMvc = MockMvcBuilders
                .webAppContextSetup(context)
                .addFilters(springSecurityFilterChain)
                .build();
    }

    private MockHttpSession loginAs(String username, String password) throws Exception {
        MvcResult loginPage = mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andReturn();

        MockHttpSession session = (MockHttpSession) loginPage.getRequest().getSession(false);
        assertNotNull(session, "Session should be created on /login");
        CsrfToken csrf = (CsrfToken) loginPage.getRequest().getAttribute("_csrf");
        assertNotNull(csrf, "CSRF token should be present on /login");

        MvcResult loginResult = mockMvc.perform(post("/login")
                        .session(session)
                        .param("username", username)
                        .param("password", password)
                        .param(csrf.getParameterName(), csrf.getToken()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard"))
                .andReturn();

        return (MockHttpSession) loginResult.getRequest().getSession(false);
    }

    private CsrfToken fetchCsrfToken(MockHttpSession session, String url) throws Exception {
        MvcResult res = mockMvc.perform(get(url).session(session))
                .andReturn();
        CsrfToken token = (CsrfToken) res.getRequest().getAttribute("_csrf");
        assertNotNull(token, "CSRF token must be available");
        return token;
    }

    @Test
    @DisplayName("BUG-01: Không còn luồng đăng nhập Google giả /oauth2/google-callback")
    void bug01_fakeGoogleCallbackIsRemoved() throws Exception {
        MvcResult res = mockMvc.perform(post("/oauth2/google-callback")
                        .param("email", "admin@homestay.com"))
                .andReturn();
        int status = res.getResponse().getStatus();
        assertTrue(status == 403 || status == 404 || status == 302,
                "Fake google callback must not succeed");
        if (status == 302) {
            assertFalse("/dashboard".equals(res.getResponse().getRedirectedUrl()),
                    "Must never redirect directly to /dashboard");
        }
    }

    @Test
    @DisplayName("BUG-02 & BUG-06: CUSTOMER bị chặn 403 JSON trên toàn bộ /api/bookings/**, /api/invoices/** và /api/payment/vietqr/**")
    void bug02AndBug06_customerBlockedOnRestrictedApis() throws Exception {
        MockHttpSession customerSession = loginAs("test1", "Vothanh1*");
        CsrfToken csrf = fetchCsrfToken(customerSession, "/dashboard");

        mockMvc.perform(get("/api/payment/vietqr/1").session(customerSession))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));

        mockMvc.perform(get("/api/bookings").session(customerSession))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));

        mockMvc.perform(get("/api/invoices").session(customerSession))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));

        mockMvc.perform(post("/api/bookings/1/check-in")
                        .session(customerSession)
                        .header(csrf.getHeaderName(), csrf.getToken()))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));

        mockMvc.perform(post("/api/bookings/1/cancel")
                        .session(customerSession)
                        .header(csrf.getHeaderName(), csrf.getToken()))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));

        mockMvc.perform(post("/api/invoices/checkout")
                        .param("bookingId", "1")
                        .session(customerSession)
                        .header(csrf.getHeaderName(), csrf.getToken()))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    @Test
    @DisplayName("BUG-03: SePay Webhook trả 401 khi thiếu hoặc sai Authorization header")
    void bug03_sepayWebhookRequiresValidApiKey() throws Exception {
        String body = """
                {
                  "id": 99999,
                  "gateway": "MBBank",
                  "transferType": "in",
                  "transferAmount": 500000,
                  "content": "HOMESTAY1"
                }
                """;

        mockMvc.perform(post("/api/payment/sepay-webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(post("/api/payment/sepay-webhook")
                        .header("Authorization", "Apikey WRONG_API_KEY")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("BUG-04: CUSTOMER bị chặn 403 khi mở /bookings/{id} hoặc API trạng thái của khách hàng khác (chống IDOR)")
    void bug04_customerCannotAccessOtherUsersBooking() throws Exception {
        User test1 = userRepository.findByUsername("test1").orElseThrow();
        Optional<Booking> otherBooking = bookingRepository.findAll().stream()
                .filter(b -> b.getCustomer() != null
                        && b.getCustomer().getEmail() != null
                        && !b.getCustomer().getEmail().equalsIgnoreCase(test1.getEmail()))
                .findFirst();

        if (otherBooking.isPresent()) {
            Long otherId = otherBooking.get().getId();
            MockHttpSession customerSession = loginAs("test1", "Vothanh1*");

            mockMvc.perform(get("/bookings/" + otherId).session(customerSession))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get("/api/payment/status/" + otherId).session(customerSession))
                    .andExpect(status().isForbidden())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
        }
    }

    @Test
    @DisplayName("BUG-05 & Ma trận RBAC: Trang cấm quyền trả đúng HTTP 403 (không 500) cho CUSTOMER, STAFF, ADMIN")
    void bug05_rbacMatrixPagesAndProper403() throws Exception {
        // CUSTOMER
        MockHttpSession customerSession = loginAs("test1", "Vothanh1*");
        mockMvc.perform(get("/dashboard").session(customerSession)).andExpect(status().isOk());
        mockMvc.perform(get("/rooms").session(customerSession)).andExpect(status().isOk());
        mockMvc.perform(get("/bookings").session(customerSession)).andExpect(status().isOk());
        mockMvc.perform(get("/bookings/new").session(customerSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("formDepositQrBox")));
        mockMvc.perform(get("/users").session(customerSession)).andExpect(status().isForbidden());
        mockMvc.perform(get("/reports").session(customerSession)).andExpect(status().isForbidden());
        mockMvc.perform(get("/reports/analytics").session(customerSession)).andExpect(status().isForbidden());
        mockMvc.perform(get("/customers").session(customerSession)).andExpect(status().isForbidden());
        mockMvc.perform(get("/bookings/calendar").session(customerSession)).andExpect(status().isForbidden());
        mockMvc.perform(get("/rooms/new").session(customerSession)).andExpect(status().isForbidden());

        // STAFF
        MockHttpSession staffSession = loginAs("staff", "staff123");
        mockMvc.perform(get("/dashboard").session(staffSession)).andExpect(status().isOk());
        mockMvc.perform(get("/customers").session(staffSession)).andExpect(status().isOk());
        mockMvc.perform(get("/bookings/calendar").session(staffSession)).andExpect(status().isOk());
        mockMvc.perform(get("/rooms/new").session(staffSession)).andExpect(status().isOk());
        mockMvc.perform(get("/users").session(staffSession)).andExpect(status().isForbidden());
        mockMvc.perform(get("/reports").session(staffSession)).andExpect(status().isForbidden());
        mockMvc.perform(get("/reports/analytics").session(staffSession)).andExpect(status().isForbidden());

        // ADMIN
        MockHttpSession adminSession = loginAs("admin", "admin123");
        mockMvc.perform(get("/users").session(adminSession)).andExpect(status().isOk());
        mockMvc.perform(get("/reports").session(adminSession)).andExpect(status().isOk());
        mockMvc.perform(get("/reports/analytics").session(adminSession)).andExpect(status().isOk());
        mockMvc.perform(get("/reports/analytics")
                        .param("month", "0")
                        .param("minTotal", "100000")
                        .param("minNights", "1")
                        .param("sortBy", "totalDesc")
                        .session(adminSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Tổng doanh thu thực thu")));
        mockMvc.perform(get("/reports/revenue.pdf")
                        .param("month", "0")
                        .param("minTotal", "100000")
                        .session(adminSession))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PDF));
        mockMvc.perform(get("/reports/bookings.pdf")
                        .param("month", "0")
                        .param("bookingStatus", "PAID")
                        .session(adminSession))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PDF));
        mockMvc.perform(get("/customers").session(adminSession)).andExpect(status().isOk());
        mockMvc.perform(get("/bookings").session(adminSession)).andExpect(status().isOk());
        mockMvc.perform(get("/bookings/calendar").session(adminSession)).andExpect(status().isOk());
        Optional<Booking> anyBooking = bookingRepository.findAll().stream().findFirst();
        if (anyBooking.isPresent()) {
            mockMvc.perform(get("/bookings/" + anyBooking.get().getId()).session(adminSession))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("depositQrSection")));
        }
    }

    @Test
    @DisplayName("BUG-07: CSRF được bật lại - POST form thiếu CSRF token bị từ chối 403")
    void bug07_csrfRejectsFormPostWithoutToken() throws Exception {
        MockHttpSession customerSession = loginAs("test1", "Vothanh1*");

        mockMvc.perform(post("/bookings")
                        .session(customerSession)
                        .param("roomId", "1"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("BUG-09: GET /api/bookings và /api/invoices trả về HTTP 200 JSON hợp lệ cho STAFF/ADMIN (không 500)")
    void bug09_apiBookingsAndInvoicesReturnCleanJson() throws Exception {
        MockHttpSession staffSession = loginAs("staff", "staff123");

        mockMvc.perform(get("/api/bookings").session(staffSession))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.content").isArray());

        mockMvc.perform(get("/api/invoices").session(staffSession))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    @DisplayName("BUG-10: Form đăng ký từ chối SĐT/CCCD chứa chữ và mật khẩu yếu dưới 8 ký tự")
    void bug10_registerRejectsInvalidPhoneCccdAndWeakPassword() throws Exception {
        MvcResult getPage = mockMvc.perform(get("/register"))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) getPage.getRequest().getSession(false);
        CsrfToken csrf = (CsrfToken) getPage.getRequest().getAttribute("_csrf");

        mockMvc.perform(post("/register")
                        .session(session)
                        .param(csrf.getParameterName(), csrf.getToken())
                        .param("username", "invalid_qa_user_999")
                        .param("fullName", "Test Invalid")
                        .param("phone", "abc123xyz")
                        .param("idNumber", "not-a-cccd")
                        .param("email", "invalid@example.com")
                        .param("password", "123456"))
                .andExpect(status().isOk())
                .andExpect(view().name("register"))
                .andExpect(content().string(containsString("Số điện thoại")));
    }
}
