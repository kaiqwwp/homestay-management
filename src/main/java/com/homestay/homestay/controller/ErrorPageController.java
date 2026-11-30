package com.homestay.homestay.controller;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
public class ErrorPageController {

    @RequestMapping({"/error/403", "/403"})
    public String accessDenied(HttpServletResponse response, Model model) {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        model.addAttribute("title", "403 - Không có quyền truy cập");
        if (!model.containsAttribute("errorMessage")) {
            model.addAttribute("errorMessage", "Tài khoản của bạn không có quyền truy cập vào chức năng hoặc dữ liệu này.");
        }
        return "error/403";
    }

    @RequestMapping({"/error/400", "/400"})
    public String badRequest(HttpServletResponse response, Model model) {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        model.addAttribute("title", "400 - Yêu cầu không hợp lệ");
        return "error/400";
    }

    @RequestMapping({"/error/404", "/404"})
    public String notFound(HttpServletResponse response, Model model) {
        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
        model.addAttribute("title", "404 - Không tìm thấy");
        return "error/404";
    }

    @RequestMapping({"/error/500", "/500"})
    public String serverError(HttpServletResponse response, Model model) {
        response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        model.addAttribute("title", "500 - Lỗi hệ thống");
        return "error/500";
    }
}
