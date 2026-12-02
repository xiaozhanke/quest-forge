package com.xiaozhanke.questforge.service.parser;

import com.xiaozhanke.questforge.enums.FileBizType;
import com.xiaozhanke.questforge.enums.ImportFileType;
import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.service.FileStorageService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import com.xiaozhanke.questforge.config.properties.DocWorkerProperties;

/**
 * 基于无状态 Python Doc Worker 的文档解析实现
 * <p>通过 HTTP 文件流上传、轮询状态、拉取 ZIP 结果包、图片落盘重写 URL 及清理临时目录完成转换。</p>
 *
 * @author xiaozhanke
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "app.parser", name = "provider", havingValue = "doc-worker")
public class RemoteDocWorkerParser implements DocumentParser {

    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Token";
    private static final String IMAGES_PREFIX = "images/";
    private static final String CONTENT_MD_NAME = "content.md";

    private final RestClient restClient;
    private final FileStorageService fileStorageService;
    private final DocWorkerProperties properties;

    @Autowired
    public RemoteDocWorkerParser(RestClient.Builder builder,
                                 FileStorageService fileStorageService,
                                 DocWorkerProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) Duration.ofSeconds(10).toMillis());
        factory.setReadTimeout((int) Duration.ofSeconds(60).toMillis());
        this.restClient = builder.requestFactory(factory).build();
        this.fileStorageService = fileStorageService;
        this.properties = properties;
    }

    /**
     * 供单元测试注入定制化 RestClient（如绑定 MockRestServiceServer）的构造器
     */
    RemoteDocWorkerParser(RestClient restClient,
                          FileStorageService fileStorageService,
                          DocWorkerProperties properties) {
        this.restClient = restClient;
        this.fileStorageService = fileStorageService;
        this.properties = properties;
    }

    @Override
    public ParsedDocument parse(Resource fileResource,
                                String originalFilename,
                                ImportFileType fileType,
                                BiConsumer<String, Integer> progressCallback) {
        String taskId = submitParseTask(fileResource, originalFilename, fileType);
        notifyProgress(progressCallback, taskId, 5);

        try {
            pollUntilCompleted(taskId, progressCallback);
            byte[] zipBytes = downloadResultZip(taskId);
            return extractZipAndRewriteMarkdown(taskId, zipBytes);
        } finally {
            cleanupWorkerTaskQuietly(taskId);
        }
    }

    /**
     * 向离线回退 Doc Worker 提交文档解析任务并返回其任务 ID
     */
    private String submitParseTask(Resource fileResource, String originalFilename, ImportFileType fileType) {
        String targetUrl = buildUrl("/api/v1/tasks/parse");
        byte[] fileBytes = readResourceBytes(fileResource);
        String filename = StringUtils.hasText(originalFilename)
                ? originalFilename
                : "document." + fileType.getExtension();

        Resource namedResource = new ByteArrayResource(fileBytes) {
            @Override
            public String getFilename() {
                return filename;
            }
        };

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", namedResource);
        body.add("file_type", fileType.getExtension());

        TaskSubmitResponse response = restClient.post()
                .uri(targetUrl)
                .header(INTERNAL_TOKEN_HEADER, properties.getInternalToken())
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(body)
                .retrieve()
                .body(TaskSubmitResponse.class);

        if (response == null || !StringUtils.hasText(response.taskId())) {
            throw new BusinessException("Doc Worker 未返回有效 taskId");
        }
        log.info("已向 Doc Worker 提交解析任务: [taskId={}, filename={}, fileType={}]",
                response.taskId(), filename, fileType);
        return response.taskId();
    }

    /**
     * 按固定间隔轮询 Doc Worker 任务状态直至完成、失败或达到超时上限
     */
    private void pollUntilCompleted(String taskId, BiConsumer<String, Integer> progressCallback) {
        String statusUrl = buildUrl("/api/v1/tasks/" + taskId);
        long deadline = System.currentTimeMillis() + Math.max(1000L, properties.getTimeoutMs());

        while (true) {
            TaskStatusResponse statusResponse = restClient.get()
                    .uri(statusUrl)
                    .header(INTERNAL_TOKEN_HEADER, properties.getInternalToken())
                    .retrieve()
                    .body(TaskStatusResponse.class);

            if (statusResponse == null || !StringUtils.hasText(statusResponse.status())) {
                throw new BusinessException("Doc Worker 返回无效的任务状态响应");
            }

            String workerStatus = statusResponse.status().toUpperCase(Locale.ROOT);
            int progress = statusResponse.progress() != null ? statusResponse.progress() : 0;
            notifyProgress(progressCallback, taskId, Math.min(progress, 95));

            if ("COMPLETED".equals(workerStatus)) {
                return;
            }
            if ("FAILED".equals(workerStatus)) {
                String error = StringUtils.hasText(statusResponse.error())
                        ? statusResponse.error()
                        : "未知转换异常";
                throw new BusinessException("文档转换失败：" + error);
            }

            if (System.currentTimeMillis() >= deadline) {
                throw new BusinessException("Doc Worker 文档转换超时");
            }

            sleepPollInterval();
        }
    }

    private byte[] downloadResultZip(String taskId) {
        String resultUrl = buildUrl("/api/v1/tasks/" + taskId + "/result");
        byte[] zipBytes = restClient.get()
                .uri(resultUrl)
                .header(INTERNAL_TOKEN_HEADER, properties.getInternalToken())
                .retrieve()
                .body(byte[].class);

        if (zipBytes == null || zipBytes.length == 0) {
            throw new BusinessException("Doc Worker 返回的 ZIP 结果包为空");
        }
        return zipBytes;
    }

    /**
     * 解压 Doc Worker 返回的 result.zip，保存 images/* 到本地存储并重写 Markdown 图片引用
     *
     * @param taskId   Doc Worker 任务 ID
     * @param zipBytes ZIP 二进制内容
     * @return 解析后的文档记录
     */
    ParsedDocument extractZipAndRewriteMarkdown(String taskId, byte[] zipBytes) {
        String rawMarkdown = null;
        Map<String, byte[]> extractedImages = new LinkedHashMap<>();

        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                String entryName = sanitizeZipEntryName(entry.getName());
                if (entryName == null) {
                    continue;
                }

                byte[] entryBytes = readZipEntryBytes(zis);
                if (CONTENT_MD_NAME.equalsIgnoreCase(entryName)) {
                    rawMarkdown = new String(entryBytes, StandardCharsets.UTF_8);
                } else if (entryName.startsWith(IMAGES_PREFIX)) {
                    String imageName = entryName.substring(IMAGES_PREFIX.length());
                    if (StringUtils.hasText(imageName) && !imageName.contains("/")) {
                        extractedImages.put(imageName, entryBytes);
                    }
                }
            }
        } catch (IOException e) {
            log.error("解压 Doc Worker ZIP 结果包失败: [taskId={}]", taskId, e);
            throw new BusinessException("解压文档解析结果包失败", e);
        }

        if (rawMarkdown == null) {
            throw new BusinessException("文档解析结果包中缺少 content.md");
        }

        Map<String, Long> imageFileIds = new LinkedHashMap<>();
        for (Map.Entry<String, byte[]> imageEntry : extractedImages.entrySet()) {
            String imageName = imageEntry.getKey();
            Long fileId = fileStorageService.storeBytes(
                    imageEntry.getValue(),
                    imageName,
                    detectImageContentType(imageName),
                    FileBizType.QUESTION_IMAGE
            );
            imageFileIds.put(imageName, fileId);
        }

        String rewrittenMarkdown = rewriteImageReferences(rawMarkdown, imageFileIds);
        return new ParsedDocument(taskId, rewrittenMarkdown, imageFileIds);
    }

    String rewriteImageReferences(String markdown, Map<String, Long> imageFileIds) {
        if (!StringUtils.hasText(markdown) || imageFileIds.isEmpty()) {
            return markdown;
        }
        String result = markdown;
        // 按文件名长度倒序替换，避免前缀相同的图片名互相误替换
        List<Map.Entry<String, Long>> sortedEntries = imageFileIds.entrySet().stream()
                .sorted(Comparator.comparingInt((Map.Entry<String, Long> e) -> e.getKey().length()).reversed())
                .toList();

        for (Map.Entry<String, Long> entry : sortedEntries) {
            String imageName = entry.getKey();
            String fileUrl = "/api/files/" + entry.getValue();
            Pattern pattern = Pattern.compile("(?:\\./)?images/" + Pattern.quote(imageName));
            result = pattern.matcher(result).replaceAll(Matcher.quoteReplacement(fileUrl));
        }
        return result;
    }

    private String sanitizeZipEntryName(String rawName) {
        if (!StringUtils.hasText(rawName)) {
            return null;
        }
        String normalized = rawName.replace('\\', '/').trim();
        while (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        if (normalized.startsWith("/") || normalized.contains("..")) {
            log.warn("检测到非法 ZIP 路径条目，已跳过: [entryName={}]", rawName);
            return null;
        }
        return normalized;
    }

    private byte[] readZipEntryBytes(ZipInputStream zis) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int len;
        while ((len = zis.read(buffer)) != -1) {
            baos.write(buffer, 0, len);
        }
        return baos.toByteArray();
    }

    private byte[] readResourceBytes(Resource resource) {
        try (InputStream inputStream = resource.getInputStream()) {
            return inputStream.readAllBytes();
        } catch (IOException e) {
            throw new BusinessException("读取待解析原文件失败", e);
        }
    }

    private void cleanupWorkerTaskQuietly(String taskId) {
        try {
            restClient.delete()
                    .uri(buildUrl("/api/v1/tasks/" + taskId))
                    .header(INTERNAL_TOKEN_HEADER, properties.getInternalToken())
                    .retrieve()
                    .toBodilessEntity();
            log.debug("已通知 Doc Worker 清理临时任务目录: [taskId={}]", taskId);
        } catch (Exception e) {
            log.warn("清理 Doc Worker 临时任务目录失败（忽略不影响主流程）: [taskId={}, error={}]",
                    taskId, e.getMessage());
        }
    }

    private void notifyProgress(BiConsumer<String, Integer> callback, String taskId, int progress) {
        if (callback != null) {
            callback.accept(taskId, progress);
        }
    }

    private void sleepPollInterval() {
        long interval = properties.getPollIntervalMs();
        if (interval <= 0) {
            return;
        }
        try {
            Thread.sleep(interval);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException("等待文档转换结果被中断", e);
        }
    }

    private String buildUrl(String path) {
        String baseUrl = properties.getUrl();
        if (baseUrl.endsWith("/")) {
            return baseUrl.substring(0, baseUrl.length() - 1) + path;
        }
        return baseUrl + path;
    }

    private String detectImageContentType(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return MediaType.IMAGE_JPEG_VALUE;
        }
        if (lower.endsWith(".gif")) {
            return MediaType.IMAGE_GIF_VALUE;
        }
        if (lower.endsWith(".webp")) {
            return "image/webp";
        }
        if (lower.endsWith(".svg")) {
            return "image/svg+xml";
        }
        return MediaType.IMAGE_PNG_VALUE;
    }

    record TaskSubmitResponse(String taskId) {
    }

    record TaskStatusResponse(String taskId, String status, Integer progress, String error) {
    }

}
