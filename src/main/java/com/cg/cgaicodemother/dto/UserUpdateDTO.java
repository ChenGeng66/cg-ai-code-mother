package com.cg.cgaicodemother.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 个人资料更新请求
 *
 * <p>只允许修改昵称、简介、头像 URL；字段为 null 表示不修改。
 * 不接收账号、密码、角色等字段（未知字段忽略），防止越权修改。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class UserUpdateDTO {

    @Size(max = 256, message = "昵称长度不能超过 256")
    private String userName;

    @Size(max = 512, message = "简介长度不能超过 512")
    private String userProfile;

    @Size(max = 1024, message = "头像地址长度不能超过 1024")
    private String userAvatar;
}
