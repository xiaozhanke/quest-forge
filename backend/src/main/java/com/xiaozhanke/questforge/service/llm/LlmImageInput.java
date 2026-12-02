package com.xiaozhanke.questforge.service.llm;

/**
 * 传给多模态大语言模型的卷面图片输入描述。
 *
 * @param fileId     平台文件记录 ID
 * @param fileUrl    Markdown 中引用的平台相对路径（如 {@code /api/files/1001}）
 * @param mimeType   图片 MIME 类型（如 {@code image/png}、{@code image/jpeg}）
 * @param base64Data 原始图片字节的 Base64 编码字符串
 * @param detail     视觉细节级别（low / high / original / auto，默认 high）
 * @author xiaozhanke
 */
public record LlmImageInput(
        Long fileId,
        String fileUrl,
        String mimeType,
        String base64Data,
        String detail
) {
}
