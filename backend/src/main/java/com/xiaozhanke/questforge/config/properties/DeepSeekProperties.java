package com.xiaozhanke.questforge.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * DeepSeek API 统一配置属性（涵盖 OCR 识别与 Responses API 多模态结构化拆题）。
 *
 * @author xiaozhanke
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.deepseek")
public class DeepSeekProperties {

    /**
     * DeepSeek API 基础地址
     */
    private String baseUrl = "https://api.deepseek.com";

    /**
     * 结构化拆题与多模态理解默认模型
     */
    private String model = "deepseek-flash";

    /**
     * 思考模式推理强度（none / low / high / max）
     */
    private String reasoningEffort = "low";

    /**
     * 单次 Responses API 最大输出 Token 上限（含思维链与可见 JSON 输出）
     */
    private Integer maxOutputTokens = 65536;

    /**
     * OCR 接口识别模式（rich_layout_recognition / text_recognition）
     */
    private String ocrPurpose = "rich_layout_recognition";

    /**
     * OCR 接口单次调用超时秒数
     */
    private int ocrTimeoutSeconds = 210;

    /**
     * PDFBox 页面渲染 DPI（用于按 OCR 坐标裁切清晰试题插图）
     */
    private int renderDpi = 200;

    /**
     * OCR 输出中被判定为插图区域的 ref 标签名称集合（不区分大小写）
     */
    private List<String> ocrImageRefTypes = List.of(
            "image", "figure", "img", "picture", "photo", "diagram", "chart", "图", "图片", "插图"
    );

    /**
     * 是否在 AI 结构化拆题阶段附带卷面插图执行多模态理解
     */
    private boolean visionEnabled = true;

    /**
     * 单次拆题请求允许附带的最大图片数量
     */
    private int maxVisionImages = 40;

    /**
     * 单次拆题请求附带图片原始字节总大小上限（默认 20 MiB）
     */
    private long maxVisionTotalBytes = 20 * 1024 * 1024L;

    /**
     * 不切块直接整卷结构化的 Markdown 最大字符阈值（超出后才退回分块并发）
     */
    private int wholePaperMaxChars = 40000;
}
