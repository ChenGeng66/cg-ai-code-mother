package com.cg.cgaicodemother.enums;

import lombok.Getter;

/**
 * 对话消息状态（chat_message.status）
 *
 * <p>user 消息固定 SUCCESS；assistant 消息初始 GENERATING，结束时更新为 SUCCESS / FAILED。
 * 状态更新一律条件更新（WHERE status = 'GENERATING'），保证先到先得。
 */
@Getter
public enum ChatMessageStatusEnum {

    /** 成功（user 固定；assistant 生成成功） */
    SUCCESS("SUCCESS", "成功"),
    /** 生成中（assistant 占位） */
    GENERATING("GENERATING", "生成中"),
    /** 失败（assistant 生成失败 / 超时 / 进程中断懒收口） */
    FAILED("FAILED", "失败");

    /** 僵尸 GENERATING 懒收口后的失败文案 */
    public static final String INTERRUPTED_TEXT = "生成已中断，请重试";

    /** 状态编码 */
    private final String code;

    /** 状态说明 */
    private final String desc;

    ChatMessageStatusEnum(String code, String desc) {
        this.code = code;
        this.desc = desc;
    }
}
