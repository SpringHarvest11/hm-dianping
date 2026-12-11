package com.hmdp.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class LoginFormDTO {

    @NotBlank(message = "手机号不能为空")
    private String phone;

    @Pattern(regexp = "^\\d{6}$", message = "验证码格式不正确")
    private String code;

    @Size(min = 4, max = 32, message = "密码长度需为4~32位")
    private String password;
}
