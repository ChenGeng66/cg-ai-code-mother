package com.cg.cgaicodemother.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * 工具调用轨迹条目（方案 18 2.2 / 3.4）：随 chat_message.toolCalls 持久化，也用于 SSE tool(end) 事件。
 */
@Data
public class ToolCallVO implements Serializable {

    /** 工具名：list_files / read_file / write_file / delete_file */
    private String tool;

    /** 操作的文件相对路径（list_files 等无路径工具为 null） */
    private String path;

    /** 执行状态：success / failed */
    private String status;

    /** 结果摘要（≤120 字符，面向用户与排障） */
    private String summary;

    /** 文件改动类型：create 新增 / modify 修改 / delete 删除；只读类工具为 null（历史数据也可能为 null） */
    private String action;

    public ToolCallVO() {
    }

    public ToolCallVO(String tool, String path, String status, String summary) {
        this(tool, path, status, summary, null);
    }

    public ToolCallVO(String tool, String path, String status, String summary, String action) {
        this.tool = tool;
        this.path = path;
        this.status = status;
        this.summary = summary;
        this.action = action;
    }

    public static ToolCallVO success(String tool, String path, String summary) {
        return new ToolCallVO(tool, path, "success", summary, null);
    }

    public static ToolCallVO success(String tool, String path, String summary, String action) {
        return new ToolCallVO(tool, path, "success", summary, action);
    }

    public static ToolCallVO failed(String tool, String path, String summary) {
        return new ToolCallVO(tool, path, "failed", summary, null);
    }

    /** 深拷贝（用于 SSE / 持久化快照，避免共享对象被后续修改） */
    public ToolCallVO copy() {
        return new ToolCallVO(tool, path, status, summary, action);
    }
}
