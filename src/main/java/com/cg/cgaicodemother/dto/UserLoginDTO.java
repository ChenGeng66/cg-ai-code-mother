package com.cg.cgaicodemother.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 用户登录请求
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class UserLoginDTO {

    @NotBlank(message = "账号不能为空")
    @Size(max = 256, message = "账号长度不能超过 256")
    private String userAccount;

    @NotBlank(message = "密码不能为空")
    @Size(max = 128, message = "密码长度非法")
    private String userPassword;
}
