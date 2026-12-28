package com.cg.cgaicodemother.ai.dto;

import java.nio.file.Path;

/**
 * 工程项目生成结果（方案 18 3.6）：校验通过后由 AppChatFacade 落盘并触发构建。
 *
 * @param summary   assistant 消息摘要（收尾总结截取 ≤100 字；收尾为空时按文件数生成兜底文案）
 * @param content   assistant 消息正文（只保留最后一次工具调用后的收尾总结，不保留中间过程；落库与前端展示用）
 * @param fileCount 最终工作目录源码文件数
 * @param workDir   临时工作目录（成功时仍存在，由 Facade 原子移动到正式目录 app-code/vue_{appId}）
 */
public record ProjectGenResult(String summary, String content, int fileCount, Path workDir) {
}
