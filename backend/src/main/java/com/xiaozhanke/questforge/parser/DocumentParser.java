package com.xiaozhanke.questforge.parser;

import com.xiaozhanke.questforge.constant.enums.ImportFileType;
import org.springframework.core.io.Resource;

import java.util.function.BiConsumer;

/**
 * 文档转 Markdown 解析适配层接口
 * <p>默认由 {@link RemoteDocWorkerParser} 对接无状态 Python Doc Worker；
 * 后续可扩展云端 OCR / 视觉模型实现而无需改动业务流水线。</p>
 *
 * @author xiaozhanke
 */
public interface DocumentParser {

    /**
     * 当前解析器实现是否要求提供用户级 DeepSeek API Key
     *
     * @return true 表示需要透传 apiKey
     */
    default boolean requiresApiKey() {
        return false;
    }

    /**
     * 解析原始试卷文件为标准化 Markdown（含图片落盘与 URL 重写）
     *
     * @param fileResource     原文件流资源
     * @param originalFilename 原始文件名
     * @param fileType         文件类型（PDF / DOCX）
     * @param progressCallback 进度回调，参数为 (workerTaskId, progress 0~100)
     * @return 解析结果（包含重写后的 Markdown 与图片文件映射）
     */
    ParsedDocument parse(Resource fileResource,
                         String originalFilename,
                         ImportFileType fileType,
                         BiConsumer<String, Integer> progressCallback);

    /**
     * 携带用户级 API Key 解析原始试卷文件为标准化 Markdown
     *
     * @param fileResource     原文件流资源
     * @param originalFilename 原始文件名
     * @param fileType         文件类型（PDF / DOCX）
     * @param apiKey           用户个人级 API Key（纯字符串，避免解析层耦合凭证实体）
     * @param progressCallback 进度回调，参数为 (workerTaskId, progress 0~100)
     * @return 解析结果（包含重写后的 Markdown 与图片文件映射）
     */
    default ParsedDocument parse(Resource fileResource,
                                 String originalFilename,
                                 ImportFileType fileType,
                                 String apiKey,
                                 BiConsumer<String, Integer> progressCallback) {
        return parse(fileResource, originalFilename, fileType, progressCallback);
    }

}
