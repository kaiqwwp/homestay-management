package com.homestay.homestay.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class CustomerDto {
        private Long id;

        @NotBlank(message = "Họ và tên không được để trống")
        private String fullName;

        @NotBlank(message = "Số điện thoại không được để trống")
        @Pattern(regexp = "^(\\+84|0)[0-9]{9}$", message = "Số điện thoại phải gồm 10 chữ số bắt đầu bằng 0 hoặc +84 (VD: 0901234567)")
        private String phone;

        @Email(message = "Email không đúng định dạng")
        private String email;

        @Pattern(regexp = "^$|^([0-9]{9}|[0-9]{12}|[A-Za-z][0-9]{7,8})$", message = "Số CCCD phải gồm 9 hoặc 12 chữ số, hoặc số Passport hợp lệ (VD: C1234567)")
        private String idNumber;
}
