package com.cg.cgaicodemother.enums;

import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * AI 应用生成类型枚举。
 *
 * <p>统一承载模式的编码、提示词资源、允许生成的文件清单与数量约束，
 * 避免 single / multi 字符串在多处硬编码。数据库与接口仍以 {@link #getCode()} 存储/传输。
 */
public enum AppGenerationTypeEnum {

    /** 单文件：只生成内联 CSS/JS 的 index.html */
    SINGLE(
            "single",
            "prompts/app-generator-single-system.txt",
            List.of("index.html")
    ),

    /** 多文件：index.html + style.css + script.js */
    MULTI(
            "multi",
            "prompts/app-generator-multi-system.txt",
            List.of("index.html", "style.css", "script.js")
    ),

    /**
     * 工程项目：Vue 3 + Vite 工程（方案 18）。
     * 不走旧的固定文件名白名单（filePaths 为空），源码目录、校验、构建与部署均由工程项目专用链路负责。
     */
    VUE(
            "vue",
            "prompts/app-generator-vue-system.txt",
            List.of()
    );

    /** 模式编码（落库、接口传输用） */
    private final String code;

    /** 对应系统提示词资源路径（classpath 下） */
    private final String promptResource;

    /** 允许生成的文件相对路径（有序） */
    private final List<String> filePaths;

    /** 允许生成的文件相对路径集合（快速校验用） */
    private final Set<String> filePathSet;

    AppGenerationTypeEnum(String code, String promptResource, List<String> filePaths) {
        this.code = code;
        this.promptResource = promptResource;
        this.filePaths = List.copyOf(filePaths);
        this.filePathSet = Set.copyOf(new LinkedHashSet<>(filePaths));
    }

    public String getCode() {
        return code;
    }

    public String getPromptResource() {
        return promptResource;
    }

    public List<String> getFilePaths() {
        return filePaths;
    }

    public Set<String> getFilePathSet() {
        return filePathSet;
    }

    public boolean isMulti() {
        return this == MULTI;
    }

    /** 是否工程项目（工具调用生成 + 服务端构建 + 构建产物预览/部署） */
    public boolean isProject() {
        return this == VUE;
    }

    /** 按编码查找，找不到返回 null */
    public static AppGenerationTypeEnum of(String code) {
        if (code == null) {
            return null;
        }
        return Arrays.stream(values())
                .filter(type -> type.code.equals(code))
                .findFirst()
                .orElse(null);
    }

    /** 按编码查找，找不到抛参数错误（40000） */
    public static AppGenerationTypeEnum fromCode(String code) {
        AppGenerationTypeEnum type = of(code);
        if (type == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "非法生成模式: " + code);
        }
        return type;
    }
}
