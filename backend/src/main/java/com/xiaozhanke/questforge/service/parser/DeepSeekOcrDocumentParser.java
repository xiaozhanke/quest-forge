package com.xiaozhanke.questforge.service.parser;

import com.xiaozhanke.questforge.config.properties.DeepSeekProperties;
import com.xiaozhanke.questforge.enums.FileBizType;
import com.xiaozhanke.questforge.enums.ImportFileType;
import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.service.parser.DeepSeekOcrMarkupProcessor.OcrPage;
import com.xiaozhanke.questforge.service.parser.DeepSeekOcrMarkupProcessor.ProcessedOcrResult;
import com.xiaozhanke.questforge.service.parser.PdfRegionCropper.PdfPageSession;
import com.xiaozhanke.questforge.service.FileStorageService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BiConsumer;
import com.xiaozhanke.questforge.config.properties.DocWorkerProperties;

/**
 * 基于 DeepSeek 独立 OCR API + ai-service LibreOffice DOCX 转 PDF + Java PDFBox 坐标裁图的文档解析实现。
 *
 * <p>严格无状态、零凭证实体依赖（仅通过方法参数接收已解密的个人级 {@code apiKey}），
 * 解决本地 Python/Pandoc 方案在复杂版面与浮动图片上的错位和格式失真问题。</p>
 *
 * @author xiaozhanke
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "app.parser", name = "provider", havingValue = "deepseek-ocr", matchIfMissing = true)
public class DeepSeekOcrDocumentParser implements DocumentParser {

    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Token";
    private static final int MAX_RETRIES = 2;
    private static final long INITIAL_BACKOFF_MILLIS = 500L;

    private final RestClient restClient;
    private final FileStorageService fileStorageService;
    private final DocWorkerProperties docWorkerProperties;
    private final DeepSeekProperties deepSeekProperties;
    private final PdfRegionCropper pdfRegionCropper;
    private final DeepSeekOcrMarkupProcessor markupProcessor;
    private final ObjectMapper objectMapper;

    @Autowired
    public DeepSeekOcrDocumentParser(RestClient.Builder restClientBuilder,
                                     FileStorageService fileStorageService,
                                     DocWorkerProperties docWorkerProperties,
                                     DeepSeekProperties deepSeekProperties,
                                     PdfRegionCropper pdfRegionCropper,
                                     DeepSeekOcrMarkupProcessor markupProcessor,
                                     ObjectMapper objectMapper) {
        this(buildDefaultRestClient(restClientBuilder, deepSeekProperties),
                fileStorageService, docWorkerProperties, deepSeekProperties,
                pdfRegionCropper, markupProcessor, objectMapper);
    }

    /**
     * 供单元测试注入定制 RestClient（绑定 MockRestServiceServer）的包级构造器
     */
    DeepSeekOcrDocumentParser(RestClient restClient,
                              FileStorageService fileStorageService,
                              DocWorkerProperties docWorkerProperties,
                              DeepSeekProperties deepSeekProperties,
                              PdfRegionCropper pdfRegionCropper,
                              DeepSeekOcrMarkupProcessor markupProcessor,
                              ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.fileStorageService = fileStorageService;
        this.docWorkerProperties = docWorkerProperties;
        this.deepSeekProperties = deepSeekProperties;
        this.pdfRegionCropper = pdfRegionCropper;
        this.markupProcessor = markupProcessor;
        this.objectMapper = objectMapper;
    }

    private static RestClient buildDefaultRestClient(RestClient.Builder builder, DeepSeekProperties props) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) Duration.ofSeconds(15).toMillis());
        int readTimeoutSec = props != null ? Math.max(30, props.getOcrTimeoutSeconds()) : 210;
        factory.setReadTimeout((int) Duration.ofSeconds(readTimeoutSec).toMillis());
        return builder.requestFactory(factory).build();
    }

    @Override
    public boolean requiresApiKey() {
        return true;
    }

    @Override
    public ParsedDocument parse(Resource fileResource,
                                String originalFilename,
                                ImportFileType fileType,
                                BiConsumer<String, Integer> progressCallback) {
        throw new BusinessException("使用 DeepSeek OCR 解析试卷时必须先配置个人 DeepSeek API Key");
    }

    @Override
    public ParsedDocument parse(Resource fileResource,
                                String originalFilename,
                                ImportFileType fileType,
                                String apiKey,
                                BiConsumer<String, Integer> progressCallback) {
        if (!StringUtils.hasText(apiKey)) {
            throw new BusinessException("未配置 DeepSeek API Key，请前往个人中心设置后再上传解析");
        }
        String normalizedKey = apiKey.trim();
        String taskTraceId = "ds-ocr-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        notifyProgress(progressCallback, taskTraceId, 5);

        byte[] sourceBytes = readResourceBytes(fileResource);
        byte[] pdfBytes;
        String ocrPdfFilename;

        if (fileType == ImportFileType.DOCX) {
            pdfBytes = convertDocxToPdfViaWorker(sourceBytes, originalFilename);
            ocrPdfFilename = replaceExtensionWithPdf(originalFilename);
            notifyProgress(progressCallback, taskTraceId, 20);
        } else {
            pdfBytes = sourceBytes;
            ocrPdfFilename = StringUtils.hasText(originalFilename) ? originalFilename : "paper.pdf";
            notifyProgress(progressCallback, taskTraceId, 15);
        }

        OcrApiResult ocrResult = invokeDeepSeekOcrWithRetry(pdfBytes, ocrPdfFilename, normalizedKey);
        String resolvedTaskId = StringUtils.hasText(ocrResult.ocrId()) ? ocrResult.ocrId() : taskTraceId;
        notifyProgress(progressCallback, resolvedTaskId, 70);

        ProcessedOcrResult processed;
        try (PdfPageSession pageSession = pdfRegionCropper.openSession(pdfBytes, deepSeekProperties.getRenderDpi())) {
            processed = markupProcessor.processPages(
                    ocrResult.pages(),
                    deepSeekProperties.getOcrImageRefTypes(),
                    (pageIndex, box, imageName) -> {
                        byte[] croppedPng = pageSession.cropRegion(pageIndex, box);
                        if (croppedPng == null || croppedPng.length == 0) {
                            return null;
                        }
                        return fileStorageService.storeBytes(
                                croppedPng,
                                imageName,
                                MediaType.IMAGE_PNG_VALUE,
                                FileBizType.QUESTION_IMAGE
                        );
                    }
            );
        }

        notifyProgress(progressCallback, resolvedTaskId, 95);
        log.info("DeepSeek OCR 解析与裁图完成: [ocrId={}, pages={}, croppedImages={}, mdChars={}]",
                resolvedTaskId, ocrResult.pages().size(),
                processed.imageFileIds().size(), processed.markdown().length());
        return new ParsedDocument(resolvedTaskId, processed.markdown(), processed.imageFileIds());
    }

    /**
     * 调用 Doc Worker 无头 LibreOffice 接口将 DOCX 转为固定分页 PDF 字节流
     */
    private byte[] convertDocxToPdfViaWorker(byte[] docxBytes, String originalFilename) {
        String filename = StringUtils.hasText(originalFilename) ? originalFilename : "paper.docx";
        String targetUrl = buildWorkerUrl("/api/v1/convert/docx-to-pdf");

        Resource namedResource = new ByteArrayResource(docxBytes) {
            @Override
            public String getFilename() {
                return filename;
            }
        };

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", namedResource);

        try {
            byte[] pdfBytes = restClient.post()
                    .uri(targetUrl)
                    .header(INTERNAL_TOKEN_HEADER, docWorkerProperties.getInternalToken())
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body)
                    .retrieve()
                    .body(byte[].class);

            if (pdfBytes == null || pdfBytes.length == 0) {
                throw new BusinessException("Doc Worker 转换 DOCX 为 PDF 返回空文件");
            }
            return pdfBytes;
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            if (status == 503) {
                throw new BusinessException("DOCX 排版服务不可用：ai-service 未检测到 LibreOffice，请先安装或直接上传 PDF 试卷");
            }
            if (status == 504) {
                throw new BusinessException("DOCX 转 PDF 处理超时，请检查文件是否过大或稍后重试");
            }
            throw new BusinessException("DOCX 转 PDF 失败（状态码 " + status + "）：" + ex.getResponseBodyAsString(), ex);
        } catch (ResourceAccessException ex) {
            throw new BusinessException("无法连接 Doc Worker 服务执行 DOCX 转 PDF，请确认 ai-service 已启动", ex);
        }
    }

    /**
     * 调用 DeepSeek OCR 接口执行版面识别，并对 429/5xx 及网络超时异常进行退避重试
     */
    private OcrApiResult invokeDeepSeekOcrWithRetry(byte[] pdfBytes, String pdfFilename, String apiKey) {
        String ocrEndpoint = resolveOcrEndpoint(deepSeekProperties.getBaseUrl());
        String purpose = StringUtils.hasText(deepSeekProperties.getOcrPurpose())
                ? deepSeekProperties.getOcrPurpose().trim()
                : "rich_layout_recognition";

        Resource namedPdf = new ByteArrayResource(pdfBytes) {
            @Override
            public String getFilename() {
                return pdfFilename;
            }
        };

        // 严格遵守 DeepSeek OCR API 规范：仅传递 purpose 和 file 两个字段，多传字段会返回 400
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("purpose", purpose);
        body.add("file", namedPdf);

        int attempt = 0;
        while (true) {
            try {
                String rawJson = restClient.post()
                        .uri(ocrEndpoint)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                        .contentType(MediaType.MULTIPART_FORM_DATA)
                        .accept(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(String.class);
                return parseOcrResponse(rawJson);
            } catch (RestClientResponseException ex) {
                int status = ex.getStatusCode().value();
                if ((status == 429 || status >= 500) && attempt < MAX_RETRIES) {
                    attempt++;
                    log.warn("DeepSeek OCR 请求返回可重试状态码 [status={}, attempt={}/{}]", status, attempt, MAX_RETRIES);
                    sleepBeforeRetry(attempt);
                    continue;
                }
                throw new BusinessException(mapOcrHttpError(status, ex.getResponseBodyAsString()), ex);
            } catch (ResourceAccessException ex) {
                if (attempt < MAX_RETRIES) {
                    attempt++;
                    log.warn("DeepSeek OCR 网络或超时异常 [attempt={}/{}]: {}", attempt, MAX_RETRIES, ex.getMessage());
                    sleepBeforeRetry(attempt);
                    continue;
                }
                throw new BusinessException("调用 DeepSeek OCR 接口超时或网络不可达，请稍后重试", ex);
            }
        }
    }

    /**
     * 解析 DeepSeek OCR 响应体中的分页识别文本并检查内嵌错误对象
     */
    private OcrApiResult parseOcrResponse(String rawJson) {
        if (!StringUtils.hasText(rawJson)) {
            throw new BusinessException("DeepSeek OCR 接口返回空响应");
        }
        try {
            JsonNode root = objectMapper.readTree(rawJson.trim());
            // DeepSeek OCR 在识别启动后若超时或内部异常，会在 HTTP 200 下返回顶层 error 对象
            JsonNode errorNode = root.get("error");
            if (errorNode != null && !errorNode.isNull()) {
                String msg = errorNode.path("message").asText("未知识别错误");
                throw new BusinessException(mapOcrEmbeddedError(msg));
            }

            String ocrId = root.path("id").asText(null);
            JsonNode pagesNode = root.path("pages");
            if (!pagesNode.isArray() || pagesNode.isEmpty()) {
                throw new BusinessException("DeepSeek OCR 未返回有效页面识别结果");
            }

            List<OcrPage> pages = new ArrayList<>(pagesNode.size());
            for (JsonNode pageNode : pagesNode) {
                int idx = pageNode.path("index").asInt(pages.size());
                String text = pageNode.path("text").asText("");
                String finishReason = pageNode.path("finish_reason").asText("stop");
                pages.add(new OcrPage(idx, text, finishReason));
            }
            return new OcrApiResult(ocrId, pages);
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException("解析 DeepSeek OCR 响应结构失败：" + ex.getMessage(), ex);
        }
    }

    /**
     * 规范化拼接 DeepSeek OCR 端点 {@code /v1/tools/ocr}
     */
    String resolveOcrEndpoint(String baseUrl) {
        String normalized = StringUtils.hasText(baseUrl) ? baseUrl.trim() : "https://api.deepseek.com";
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        if (normalized.endsWith("/v1/tools/ocr")) {
            return normalized;
        }
        if (normalized.endsWith("/v1")) {
            normalized = normalized.substring(0, normalized.length() - 3);
        }
        return normalized + "/v1/tools/ocr";
    }

    private String mapOcrHttpError(int status, String body) {
        return switch (status) {
            case 401 -> "DeepSeek API Key 无效或认证失败（401），请前往个人中心核对";
            case 402 -> "DeepSeek 账户余额不足（402），请充值后再试";
            case 413 -> "待识别文档超过 DeepSeek OCR 100 MiB 大小限制";
            case 429 -> "DeepSeek OCR 并发或请求频率超限（429），请稍后重试";
            default -> "DeepSeek OCR 调用失败（状态码 " + status + "）：" + (StringUtils.hasText(body) ? body : "未知错误");
        };
    }

    private String mapOcrEmbeddedError(String rawMessage) {
        String lower = rawMessage.toLowerCase(Locale.ROOT);
        if (lower.contains("password-protected")) {
            return "该 PDF 文件受密码保护，请移除打开密码后重新上传";
        }
        if (lower.contains("more than 1000 pages")) {
            return "文档超过 DeepSeek OCR 1000 页上限，请拆分后上传";
        }
        if (lower.contains("did not finish")) {
            return "DeepSeek OCR 识别超时（超过 180 秒），请尝试拆分大文档后重试";
        }
        if (lower.contains("could not be parsed") || lower.contains("format is not supported")) {
            return "DeepSeek OCR 无法解析该文件格式或文件已损坏：" + rawMessage;
        }
        return "DeepSeek OCR 识别失败：" + rawMessage;
    }

    private String buildWorkerUrl(String path) {
        String baseUrl = docWorkerProperties.getUrl();
        while (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        return baseUrl + path;
    }

    private String replaceExtensionWithPdf(String originalFilename) {
        if (!StringUtils.hasText(originalFilename)) {
            return "paper.pdf";
        }
        int dot = originalFilename.lastIndexOf('.');
        String stem = dot > 0 ? originalFilename.substring(0, dot) : originalFilename;
        return stem + ".pdf";
    }

    private byte[] readResourceBytes(Resource resource) {
        try (InputStream is = resource.getInputStream()) {
            return is.readAllBytes();
        } catch (IOException ex) {
            throw new BusinessException("读取待解析原文件失败", ex);
        }
    }

    private void notifyProgress(BiConsumer<String, Integer> callback, String taskId, int progress) {
        if (callback != null) {
            callback.accept(taskId, progress);
        }
    }

    private void sleepBeforeRetry(int attempt) {
        try {
            Thread.sleep(INITIAL_BACKOFF_MILLIS * attempt);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BusinessException("等待 DeepSeek OCR 重试被中断", ex);
        }
    }

    private record OcrApiResult(String ocrId, List<OcrPage> pages) {
    }
}
