package com.xiaozhanke.questforge.service.parser;

import java.util.Map;

/**
 * 文档转换解析结果
 *
 * @param workerTaskId   Doc Worker 任务 ID
 * @param markdown       已将相对图片路径重写为平台文件 URL 的 Markdown 内容
 * @param imageFileIds   原始图片名与已落盘 FileRecord ID 的映射
 * @author xiaozhanke
 */
public record ParsedDocument(
        String workerTaskId,
        String markdown,
        Map<String, Long> imageFileIds
) {
}
