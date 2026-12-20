package com.cg.cgaicodemother.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 用户注册请求
 *
 * <p>不接受角色等额外字段（未知字段忽略），角色由服务端强制为 user。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class UserRegisterDTO {

    @NotBlank(message = "账号不能为空")
    @Pattern(regexp = "^[A-Za-z0-9_]{4,32}$", message = "账号须为 4~32 位字母、数字或下划线")
    private String userAccount;

    @NotBlank(message = "密码不能为空")
    @Size(min = 8, max = 32, message = "密码须为 8~32 位")
    private String userPassword;

    @NotBlank(message = "确认密码不能为空")
    private String checkPassword;
}
