package com.xiaozhanke.questforge.service.llm;

import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.exception.LlmClientException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpEntity;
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

import java.time.Duration;
import java.util.Locale;
import java.util.Set;

/**
 * DeepSeek Files API 客户端（{@code POST /files}）。
 *
 * <p>负责将教师上传的参考文件（PDF / Word / PPT / Excel / TXT / Markdown / 图片）
 * 经格式与大小校验后以 multipart 方式转发至 DeepSeek 服务端同步解析，并返回可供
 * {@code /chat/completions} 引用的 {@code file_id}。独立配置 150 秒读取超时以覆盖官方最长约 120 秒的同步解析耗时。</p>
 *
 * @author xiaozhanke
 */
@Slf4j
@Component
public class DeepSeekFileClient {

    /**
     * 默认 DeepSeek API 基础地址
     */
    public static final String DEFAULT_BASE_URL = "https://api.deepseek.com";

    /**
     * 富版面图文识别用途（适用于图片及图文教辅、真题 PDF/DOCX/PPTX）
     */
    public static final String PURPOSE_RICH_LAYOUT = "rich_layout_recognition";

    /**
     * 纯文本识别用途（适用于以文字为主的 PDF / DOCX / PPTX 文档）
     */
    public static final String PURPOSE_TEXT = "text_recognition";

    /**
     * 原始用户数据用途（DeepSeek 官方规定 TXT / Markdown / Excel 与免 OCR 图片必须使用 user_data，且不计解析费）
     */
    public static final String PURPOSE_USER_DATA = "user_data";

    /**
     * 图片最大允许体积：20 MiB
     */
    public static final long MAX_IMAGE_BYTES = 20L * 1024 * 1024;

    /**
     * 文档最大允许体积：50 MiB
     */
    public static final long MAX_DOCUMENT_BYTES = 50L * 1024 * 1024;

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(150);

    private static final Set<String> IMAGE_EXTENSIONS = Set.of(
            ".png", ".jpg", ".jpeg", ".webp"
    );

    private static final Set<String> DOCUMENT_EXTENSIONS = Set.of(
            ".pdf", ".docx", ".doc", ".pptx", ".xlsx", ".txt", ".md"
    );

    private static final Set<String> USER_DATA_ONLY_EXTENSIONS = Set.of(
            ".txt", ".md", ".xlsx"
    );

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    @Autowired
    public DeepSeekFileClient(RestClient.Builder restClientBuilder, ObjectMapper objectMapper) {
        this(buildDefaultRestClient(restClientBuilder), objectMapper);
    }

    /**
     * 可定制 {@link RestClient} 的构造器（便于单元测试注入 MockRestServiceServer）
     *
     * @param restClient   已配置的 RestClient 实例
     * @param objectMapper JSON 序列化工具
     */
    public DeepSeekFileClient(RestClient restClient, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
    }

    private static RestClient buildDefaultRestClient(RestClient.Builder builder) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) CONNECT_TIMEOUT.toMillis());
        factory.setReadTimeout((int) READ_TIMEOUT.toMillis());
        return builder.requestFactory(factory).build();
    }

    /**
     * 校验待上传参考文件的扩展名白名单与大小上限
     *
     * @param originalFilename 原始文件名
     * @param fileSize         文件字节数
     */
    public void validateFile(String originalFilename, long fileSize) {
        if (fileSize <= 0) {
            throw new BusinessException("上传文件内容不能为空");
        }
        String ext = extractExtension(originalFilename);
        if (IMAGE_EXTENSIONS.contains(ext)) {
            if (fileSize > MAX_IMAGE_BYTES) {
                throw new BusinessException("参考图片大小不能超过 20 MiB");
            }
            return;
        }
        if (DOCUMENT_EXTENSIONS.contains(ext)) {
            if (fileSize > MAX_DOCUMENT_BYTES) {
                throw new BusinessException("参考文档大小不能超过 50 MiB");
            }
            return;
        }
        throw new BusinessException(
                "不支持的参考文件格式，仅支持 .pdf/.docx/.doc/.pptx/.xlsx/.txt/.md/.png/.jpg/.jpeg/.webp"
        );
    }

    /**
     * 规范化或按文件扩展名自动推导 DeepSeek Files API 的 {@code purpose} 参数
     *
     * <p>按照 DeepSeek 官方文件解析规范：TXT / Markdown / Excel 表格属于免 OCR 文件，必须使用
     * {@code user_data}；图片默认使用 {@code user_data}（支持显式指定图文识别）；PDF / Word / PPT
     * 默认使用 {@code rich_layout_recognition}，亦支持显式切换 {@code text_recognition}。</p>
     *
     * @param originalFilename 原始文件名
     * @param requestedPurpose 调用方显式指定的用途（可为空）
     * @return 合法的 purpose 值（{@code user_data} / {@code rich_layout_recognition} / {@code text_recognition}）
     */
    public String resolvePurpose(String originalFilename, String requestedPurpose) {
        String ext = extractExtension(originalFilename);
        if (StringUtils.hasText(requestedPurpose)) {
            String normalized = requestedPurpose.trim().toLowerCase(Locale.ROOT);
            if (!PURPOSE_USER_DATA.equals(normalized)
                    && !PURPOSE_RICH_LAYOUT.equals(normalized)
                    && !PURPOSE_TEXT.equals(normalized)) {
                throw new BusinessException("不支持的文件解析用途：" + requestedPurpose);
            }
            if (USER_DATA_ONLY_EXTENSIONS.contains(ext)) {
                return PURPOSE_USER_DATA;
            }
            return normalized;
        }
        if (USER_DATA_ONLY_EXTENSIONS.contains(ext) || IMAGE_EXTENSIONS.contains(ext)) {
            return PURPOSE_USER_DATA;
        }
        return PURPOSE_RICH_LAYOUT;
    }

    /**
     * 上传参考文件至 DeepSeek Files API 并同步等待解析完成，返回 {@code file_id} 及元数据
     *
     * @param fileBytes        文件字节内容
     * @param originalFilename 原始文件名
     * @param contentType      文件 MIME 类型（可为空）
     * @param requestedPurpose 指定解析用途（可为空，将自动推导）
     * @param apiKey           用户个人 DeepSeek API Key
     * @param baseUrl          DeepSeek API 基础地址（可为空，默认官方地址）
     * @return 上传并解析完成的文件结果
     */
    public UploadedFileResult uploadAndParse(
            byte[] fileBytes,
            String originalFilename,
            String contentType,
            String requestedPurpose,
            String apiKey,
            String baseUrl) {
        if (!StringUtils.hasText(apiKey)) {
            throw new LlmClientException(401, "未提供有效的模型 API Key，请先配置凭证。");
        }
        if (fileBytes == null || fileBytes.length == 0) {
            throw new BusinessException("上传文件内容不能为空");
        }
        String safeFilename = StringUtils.hasText(originalFilename) ? originalFilename.trim() : "reference";
        validateFile(safeFilename, fileBytes.length);
        String purpose = resolvePurpose(safeFilename, requestedPurpose);
        String endpoint = resolveFilesEndpoint(baseUrl);

        MultiValueMap<String, Object> multipartBody = buildMultipartBody(fileBytes, safeFilename, contentType, purpose);

        try {
            String rawJson = restClient.post()
                    .uri(endpoint)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey.trim())
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(multipartBody)
                    .retrieve()
                    .body(String.class);

            UploadedFileResult result = parseUploadResponse(rawJson, safeFilename, fileBytes.length, purpose);
            log.info("DeepSeek 文件同步解析完成: [fileId={}, filename={}, bytes={}, purpose={}]",
                    result.fileId(), result.filename(), result.bytes(), result.purpose());
            return result;
        } catch (RestClientResponseException ex) {
            int statusCode = ex.getStatusCode().value();
            log.warn("DeepSeek Files API 调用失败: [status={}, endpoint={}, filename={}]",
                    statusCode, endpoint, safeFilename);
            throw mapHttpError(statusCode, ex.getResponseBodyAsString(), ex);
        } catch (ResourceAccessException ex) {
            log.error("DeepSeek Files API 连接或读取超时: [endpoint={}, filename={}]: {}",
                    endpoint, safeFilename, ex.getMessage());
            throw new LlmClientException(504, "参考文件上传解析超时或网络不可达，请稍后重试。", ex);
        }
    }

    /**
     * 规范化拼接 DeepSeek Files API 端点 {@code /files}（自动剥离尾部误配的 {@code /v1}）
     *
     * @param baseUrl 基础地址
     * @return 完整端点 URL
     */
    String resolveFilesEndpoint(String baseUrl) {
        String normalized = StringUtils.hasText(baseUrl) ? baseUrl.trim() : DEFAULT_BASE_URL;
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        if (normalized.endsWith("/files")) {
            return normalized;
        }
        if (normalized.endsWith("/v1")) {
            normalized = normalized.substring(0, normalized.length() - 3);
        }
        return normalized + "/files";
    }

    private MultiValueMap<String, Object> buildMultipartBody(
            byte[] fileBytes,
            String filename,
            String contentType,
            String purpose) {
        Resource namedResource = new ByteArrayResource(fileBytes) {
            @Override
            public String getFilename() {
                return filename;
            }
        };

        HttpHeaders filePartHeaders = new HttpHeaders();
        MediaType resolvedMediaType = resolveMediaType(contentType);
        filePartHeaders.setContentType(resolvedMediaType);
        HttpEntity<Resource> filePart = new HttpEntity<>(namedResource, filePartHeaders);

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("purpose", purpose);
        body.add("file", filePart);
        return body;
    }

    private MediaType resolveMediaType(String contentType) {
        if (!StringUtils.hasText(contentType)) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
        try {
            return MediaType.parseMediaType(contentType.trim());
        } catch (IllegalArgumentException ex) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
    }

    private UploadedFileResult parseUploadResponse(
            String rawJson,
            String fallbackFilename,
            long fallbackBytes,
            String fallbackPurpose) {
        if (!StringUtils.hasText(rawJson)) {
            throw new LlmClientException(502, "DeepSeek 文件解析接口返回空响应，请稍后重试。");
        }
        try {
            JsonNode root = objectMapper.readTree(rawJson.trim());
            JsonNode errorNode = root.get("error");
            if (errorNode != null && !errorNode.isNull()) {
                String message = errorNode.path("message").asText("文件解析失败");
                throw new LlmClientException(502, "DeepSeek 文件解析失败：" + message);
            }

            String fileId = root.path("id").asText("");
            if (!StringUtils.hasText(fileId)) {
                fileId = root.path("file_id").asText("");
            }
            if (!StringUtils.hasText(fileId)) {
                throw new LlmClientException(502, "DeepSeek 文件解析响应缺少有效的 file_id。");
            }

            String status = root.path("status").asText("processed");
            if ("error".equalsIgnoreCase(status) || "failed".equalsIgnoreCase(status)) {
                String details = root.path("status_details").asText("文件解析失败");
                throw new LlmClientException(502, "DeepSeek 文件解析失败：" + details);
            }

            String filename = root.path("filename").asText("");
            String resolvedFilename = StringUtils.hasText(filename) ? filename : fallbackFilename;
            long bytes = root.path("bytes").asLong(fallbackBytes);
            String purpose = root.path("purpose").asText("");
            String resolvedPurpose = StringUtils.hasText(purpose) ? purpose : fallbackPurpose;

            return new UploadedFileResult(fileId.trim(), resolvedFilename, bytes, resolvedPurpose, status);
        } catch (LlmClientException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new LlmClientException(502, "解析 DeepSeek 文件上传响应失败：" + ex.getMessage(), ex);
        }
    }

    private LlmClientException mapHttpError(int statusCode, String responseBody, Throwable cause) {
        if (statusCode == 401 || statusCode == 402 || statusCode == 429 || statusCode >= 500) {
            return LlmClientException.fromHttpStatus(statusCode, cause);
        }
        if (statusCode == 413) {
            return new LlmClientException(413, "上传文件超过 DeepSeek 服务端大小限制。", cause);
        }
        String upstreamMsg = extractUpstreamErrorMessage(responseBody);
        if (StringUtils.hasText(upstreamMsg)) {
            return new LlmClientException(statusCode, "参考文件上传解析失败（" + statusCode + "）：" + upstreamMsg, cause);
        }
        return LlmClientException.fromHttpStatus(statusCode, cause);
    }

    private String extractUpstreamErrorMessage(String responseBody) {
        if (!StringUtils.hasText(responseBody)) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode errorNode = root.get("error");
            if (errorNode != null && !errorNode.isNull()) {
                return errorNode.path("message").asText(null);
            }
            return root.path("message").asText(null);
        } catch (Exception ex) {
            return null;
        }
    }

    private String extractExtension(String filename) {
        if (!StringUtils.hasText(filename)) {
            return "";
        }
        String trimmed = filename.trim();
        int dotIndex = trimmed.lastIndexOf('.');
        if (dotIndex < 0 || dotIndex == trimmed.length() - 1) {
            return "";
        }
        return trimmed.substring(dotIndex).toLowerCase(Locale.ROOT);
    }

    /**
     * DeepSeek Files API 上传解析结果
     *
     * @param fileId   DeepSeek 返回的 file_id
     * @param filename 文件名
     * @param bytes    文件字节数
     * @param purpose  解析用途
     * @param status   解析状态
     */
    public record UploadedFileResult(
            String fileId,
            String filename,
            long bytes,
            String purpose,
            String status
    ) {
    }

}
