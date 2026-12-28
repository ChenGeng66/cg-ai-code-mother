package com.cg.cgaicodemother.ai.dto;

import java.nio.file.Path;

/**
 * 工程项目生成结果（方案 18 3.6）：校验通过后由 AppChatFacade 落盘并触发构建。
 *
 * @param summary   assistant 消息摘要（模型结尾文本截取 ≤100 字，或按文件数生成的兜底文案）
 * @param fileCount 最终工作目录源码文件数
 * @param workDir   临时工作目录（成功时仍存在，由 Facade 原子移动到正式目录 app-code/vue_{appId}）
 */
public record ProjectGenResult(String summary, int fileCount, Path workDir) {
}
