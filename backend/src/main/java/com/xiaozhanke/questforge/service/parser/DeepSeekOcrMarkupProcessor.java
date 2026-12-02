package com.xiaozhanke.questforge.service.parser;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * DeepSeek OCR 原始文本标记解析与 Markdown 还原处理器。
 *
 * <p>识别并处理 DeepSeek OCR 返回的 {@code <｜ref｜>...<｜/ref｜><｜box｜>[[x1,y1,x2,y2]]<｜/box｜>}
 * （同时兼容全角竖线 {@code ｜} U+FF5C 与半角竖线 {@code |} U+007C，以及同标签多框坐标）：
 * <ul>
 *     <li>图片类标签（如 image/figure/图/插图）：触发区域裁图回调，原地替换为 {@code ![](/api/files/{fileId})}；</li>
 *     <li>非图片类标签（如 title/text/table/equation/image_caption 等）：仅剥离坐标标记，保留后续干净 Markdown 与图注文字；</li>
 *     <li>单页 {@code finish_reason} 为 {@code length} 时：在页尾补充人工核对提醒注释。</li>
 * </ul>
 * </p>
 *
 * @author xiaozhanke
 */
@Slf4j
@Component
public class DeepSeekOcrMarkupProcessor {

    /**
     * 匹配 DeepSeek OCR 的 ref + box 标记块（兼容全角竖线 U+FF5C 与半角竖线 U+007C）
     */
    private static final Pattern REF_BOX_PATTERN = Pattern.compile(
            "<[|｜]ref[|｜]>(.*?)<[|｜]/ref[|｜]>\\s*<[|｜]box[|｜]>\\s*(\\[\\s*\\[.*?\\]\\s*\\])\\s*<[|｜]/box[|｜]>",
            Pattern.DOTALL
    );

    /**
     * 匹配坐标数组中的单个 [x1, y1, x2, y2] 矩形框
     */
    private static final Pattern SINGLE_BOX_PATTERN = Pattern.compile(
            "\\[\\s*(-?\\d+(?:\\.\\d+)?)\\s*,\\s*(-?\\d+(?:\\.\\d+)?)\\s*,\\s*(-?\\d+(?:\\.\\d+)?)\\s*,\\s*(-?\\d+(?:\\.\\d+)?)\\s*\\]"
    );

    private static final Pattern EXCESS_NEWLINES_PATTERN = Pattern.compile("\\n{3,}");

    private static final List<String> DEFAULT_IMAGE_REF_TYPES = List.of(
            "image", "figure", "img", "picture", "photo", "diagram", "chart", "图", "图片", "插图"
    );

    private static final List<String> NON_IMAGE_TEXT_MARKERS = List.of(
            "caption", "footnote", "title", "label", "text", "note", "desc", "图注", "标题"
    );

    /**
     * 逐页处理 OCR 识别文本，执行图片裁切回调并组装整卷干净 Markdown
     *
     * @param pages         OCR 返回的有序分页结果
     * @param imageRefTypes 图片类 ref 标签集合（可空，为空时使用默认列表）
     * @param imageCropper  图片裁切与落盘回调，返回落盘后的 fileId（返回 null 时保留提示）
     * @return 处理后的整卷 Markdown 与图片文件名到 fileId 的映射
     */
    public ProcessedOcrResult processPages(
            List<OcrPage> pages,
            List<String> imageRefTypes,
            PageBoxImageCropper imageCropper) {
        if (CollectionUtils.isEmpty(pages)) {
            return new ProcessedOcrResult("", Map.of());
        }

        Set<String> normalizedImageTypes = normalizeImageTypes(imageRefTypes);
        List<String> pageMarkdowns = new ArrayList<>(pages.size());
        Map<String, Long> imageFileIds = new LinkedHashMap<>();
        Map<String, Integer> refTypeStats = new LinkedHashMap<>();

        for (OcrPage page : pages) {
            if (page == null) {
                continue;
            }
            int pageIndex = page.index();
            String rawText = page.text() == null ? "" : page.text();
            String processedPage = processSinglePage(
                    pageIndex, rawText, page.finishReason(), normalizedImageTypes, imageCropper,
                    imageFileIds, refTypeStats);
            if (StringUtils.hasText(processedPage)) {
                pageMarkdowns.add(processedPage);
            }
        }

        log.debug("DeepSeek OCR 页面标记解析统计: [pages={}, croppedImages={}, refTypes={}]",
                pages.size(), imageFileIds.size(), refTypeStats);

        String joined = String.join("\n\n", pageMarkdowns);
        String cleaned = EXCESS_NEWLINES_PATTERN.matcher(joined).replaceAll("\n\n").trim();
        return new ProcessedOcrResult(cleaned, imageFileIds);
    }

    /**
     * 处理单页 OCR 原始文本：识别 {@code <|ref|>} / {@code <|det|>} 坐标标记，
     * 仅对插图类型调用 PDFBox 裁图入库并回写 {@code ![](/api/files/{id})}，同时剥离图注等非插图标签头。
     */
    private String processSinglePage(
            int pageIndex,
            String rawText,
            String finishReason,
            Set<String> imageTypes,
            PageBoxImageCropper imageCropper,
            Map<String, Long> imageFileIds,
            Map<String, Integer> refTypeStats) {
        Matcher matcher = REF_BOX_PATTERN.matcher(rawText);
        StringBuilder sb = new StringBuilder();
        int imgSeq = 0;

        while (matcher.find()) {
            String refType = matcher.group(1) == null ? "" : matcher.group(1).trim();
            String statKey = refType.isEmpty() ? "<empty>" : refType.toLowerCase(Locale.ROOT);
            refTypeStats.merge(statKey, 1, Integer::sum);

            String boxesRaw = matcher.group(2);
            if (isImageRefType(refType, imageTypes) && imageCropper != null) {
                List<int[]> boxes = parseBoxes(boxesRaw);
                StringBuilder replacement = new StringBuilder();
                for (int[] box : boxes) {
                    imgSeq++;
                    String imageName = "page_" + (pageIndex + 1) + "_img_" + imgSeq + ".png";
                    Long fileId = imageCropper.cropAndStore(pageIndex, box, imageName);
                    if (fileId != null) {
                        imageFileIds.put(imageName, fileId);
                        replacement.append("\n![](/api/files/").append(fileId).append(")\n");
                    }
                }
                matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement.toString()));
            } else {
                // 非图片类区块（含 image_caption/figure_caption 等图注文本）直接剥离标注头，保留后面的正文、图注或公式
                matcher.appendReplacement(sb, "");
            }
        }
        matcher.appendTail(sb);

        String pageText = sb.toString().replace("\r\n", "\n").replace('\r', '\n');
        pageText = EXCESS_NEWLINES_PATTERN.matcher(pageText).replaceAll("\n\n").trim();

        if ("length".equalsIgnoreCase(finishReason)) {
            String warning = "<!-- ⚠️ 第 " + (pageIndex + 1) + " 页 OCR 识别达到长度上限，请人工核对补全 -->";
            pageText = StringUtils.hasText(pageText) ? pageText + "\n\n" + warning : warning;
        }
        return pageText;
    }

    /**
     * 解析 box 标记字符串中的所有矩形框 {@code [x1, y1, x2, y2]}
     *
     * @param boxesRaw 例如 {@code [[52, 40, 948, 96]]}
     * @return 解析得到的整数坐标框列表
     */
    List<int[]> parseBoxes(String boxesRaw) {
        List<int[]> boxes = new ArrayList<>();
        if (!StringUtils.hasText(boxesRaw)) {
            return boxes;
        }
        Matcher boxMatcher = SINGLE_BOX_PATTERN.matcher(boxesRaw);
        while (boxMatcher.find()) {
            int x1 = Math.round(Float.parseFloat(boxMatcher.group(1)));
            int y1 = Math.round(Float.parseFloat(boxMatcher.group(2)));
            int x2 = Math.round(Float.parseFloat(boxMatcher.group(3)));
            int y2 = Math.round(Float.parseFloat(boxMatcher.group(4)));
            boxes.add(new int[]{x1, y1, x2, y2});
        }
        return boxes;
    }

    private Set<String> normalizeImageTypes(List<String> configuredTypes) {
        List<String> source = CollectionUtils.isEmpty(configuredTypes) ? DEFAULT_IMAGE_REF_TYPES : configuredTypes;
        return source.stream()
                .filter(StringUtils::hasText)
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }

    private boolean isImageRefType(String refType, Set<String> imageTypes) {
        if (!StringUtils.hasText(refType)) {
            return false;
        }
        String lower = refType.trim().toLowerCase(Locale.ROOT);
        for (String marker : NON_IMAGE_TEXT_MARKERS) {
            if (lower.contains(marker)) {
                return false;
            }
        }
        return imageTypes.contains(lower);
    }

    /**
     * 单页 OCR 原始输出记录
     */
    public record OcrPage(int index, String text, String finishReason) {
    }

    /**
     * 单区域裁切并落盘回调接口
     */
    @FunctionalInterface
    public interface PageBoxImageCropper {
        Long cropAndStore(int pageIndex, int[] box, String suggestedFilename);
    }

    /**
     * OCR 文本与裁图汇总结果
     */
    public record ProcessedOcrResult(String markdown, Map<String, Long> imageFileIds) {
    }
}
