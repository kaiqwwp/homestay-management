package com.homestay.homestay.controller;

import com.homestay.homestay.config.SecurityConfig;
import com.homestay.homestay.dto.UserDto;
import com.homestay.homestay.entity.User;
import com.homestay.homestay.exception.BusinessException;
import com.homestay.homestay.security.SecurityUserAdvice;
import com.homestay.homestay.service.UserService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.regex.Pattern;

@Controller
public class AuthController {

    public static final Pattern PHONE_PATTERN = Pattern.compile("^(0|\\+84)[0-9]{9}$");
    public static final Pattern ID_NUMBER_PATTERN = Pattern.compile("^([0-9]{9}|[0-9]{12}|[A-Z][0-9]{7,8})$");
    public static final Pattern STRONG_PASSWORD_PATTERN = Pattern.compile("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[@$!%*?&#^()_+=\\-]).{8,}$");

    private final UserService userService;
    private final SecurityUserAdvice securityUserAdvice;
    private final SecurityConfig securityConfig;

    public AuthController(UserService userService,
                          SecurityUserAdvice securityUserAdvice,
                          SecurityConfig securityConfig) {
        this.userService = userService;
        this.securityUserAdvice = securityUserAdvice;
        this.securityConfig = securityConfig;
    }

    @GetMapping("/login")
    public String loginPage(Model model) {
        model.addAttribute("googleOAuthEnabled", securityConfig.isGoogleOAuthConfigured());
        return "login";
    }

    @GetMapping("/register")
    public String registerPage(Model model) {
        model.addAttribute("title", "Đăng ký tài khoản thành viên");
        model.addAttribute("userDto", new UserDto());
        return "register";
    }

    @PostMapping("/register")
    public String register(@Valid @ModelAttribute("userDto") UserDto dto,
                           BindingResult result,
                           RedirectAttributes redirectAttributes,
                           Model model) {
        String phone = dto.getPhone() != null ? dto.getPhone().trim() : "";
        String idNumber = dto.getIdNumber() != null ? dto.getIdNumber().trim().toUpperCase() : "";
        String email = dto.getEmail() != null ? dto.getEmail().trim() : "";
        String password = dto.getPassword() != null ? dto.getPassword() : "";

        if (phone.isEmpty()) {
            result.rejectValue("phone", "NotBlank", "Số điện thoại không được để trống");
        } else if (!PHONE_PATTERN.matcher(phone).matches()) {
            result.rejectValue("phone", "Pattern", "Số điện thoại không hợp lệ (chỉ gồm 10 chữ số bắt đầu bằng 0 hoặc +84)");
        }

        if (idNumber.isEmpty()) {
            result.rejectValue("idNumber", "NotBlank", "Số CCCD / Passport không được để trống");
        } else if (!ID_NUMBER_PATTERN.matcher(idNumber).matches()) {
            result.rejectValue("idNumber", "Pattern", "CCCD phải gồm 9 hoặc 12 chữ số (hoặc hộ chiếu hợp lệ)");
        }

        if (email.isEmpty() || !email.contains("@")) {
            result.rejectValue("email", "Email", "Email không hợp lệ");
        }

        if (!STRONG_PASSWORD_PATTERN.matcher(password).matches()) {
            result.rejectValue("password", "Pattern", "Mật khẩu phải tối thiểu 8 ký tự, gồm chữ hoa, chữ thường, số và ký tự đặc biệt");
        }

        if (result.hasErrors()) {
            model.addAttribute("title", "Đăng ký tài khoản thành viên");
            return "register";
        }

        try {
            dto.setPhone(phone);
            dto.setIdNumber(idNumber);
            dto.setEmail(email);
            dto.setRole("CUSTOMER");
            userService.create(dto);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Đăng ký thành viên thành công! Thông tin cá nhân (Họ tên, SĐT, CCCD, Email) đã được lưu để sử dụng khi đặt phòng.");
            return "redirect:/login";
        } catch (BusinessException ex) {
            model.addAttribute("title", "Đăng ký tài khoản thành viên");
            model.addAttribute("errorMessage", ex.getMessage());
            return "register";
        }
    }

    @GetMapping("/profile")
    public String profilePage(@RequestParam(value = "requireUpdate", required = false) Boolean requireUpdate,
                              Model model) {
        User currentUser = securityUserAdvice.getCurrentUser();
        if (currentUser == null) {
            return "redirect:/login";
        }
        model.addAttribute("title", "Thông tin cá nhân");
        model.addAttribute("user", currentUser);
        model.addAttribute("requireUpdate", Boolean.TRUE.equals(requireUpdate) || !currentUser.hasCompleteProfile());
        return "profile/index";
    }

    @PostMapping("/profile")
    public String updateProfile(@RequestParam("fullName") String fullName,
                                @RequestParam("phone") String phone,
                                @RequestParam("idNumber") String idNumber,
                                @RequestParam("email") String email,
                                @RequestParam(value = "newPassword", required = false) String newPassword,
                                RedirectAttributes redirectAttributes) {
        User currentUser = securityUserAdvice.getCurrentUser();
        if (currentUser == null) {
            return "redirect:/login";
        }

        try {
            userService.updateOwnProfile(currentUser.getId(), fullName, phone, idNumber, email, newPassword);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Cập nhật thông tin cá nhân thành công! Bạn có thể sử dụng thông tin này để đặt phòng ngay.");
            return "redirect:/profile";
        } catch (BusinessException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/profile?requireUpdate=true";
        }
    }

    @GetMapping("/")
    public String rootRedirect() {
        return "redirect:/dashboard";
    }
}
