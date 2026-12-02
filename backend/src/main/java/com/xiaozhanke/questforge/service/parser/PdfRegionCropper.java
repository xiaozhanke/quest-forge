package com.xiaozhanke.questforge.service.parser;

import com.xiaozhanke.questforge.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 基于 Apache PDFBox 的 PDF 页面渲染与归一化坐标区域裁图工具。
 *
 * <p>配合 DeepSeek OCR API 返回的 {@code [0..1000]} 归一化坐标，对包含插图的页面执行按需懒渲染与精准裁切。</p>
 *
 * @author xiaozhanke
 */
@Slf4j
@Component
public class PdfRegionCropper {

    private static final double NORMALIZED_SCALE = 1000.0d;
    private static final int CROP_PADDING_PX = 2;
    private static final int MIN_CROP_SIZE_PX = 4;

    /**
     * 打开一份 PDF 字节流的可复用裁图会话（同页多次裁图仅渲染一次页面图像）
     *
     * @param pdfBytes PDF 二进制内容
     * @param dpi      渲染 DPI（例如 200）
     * @return 页面裁图会话
     */
    public PdfPageSession openSession(byte[] pdfBytes, int dpi) {
        if (pdfBytes == null || pdfBytes.length == 0) {
            throw new BusinessException("PDF 内容为空，无法执行区域裁图");
        }
        try {
            PDDocument document = Loader.loadPDF(pdfBytes);
            return new PdfPageSession(document, dpi > 0 ? dpi : 200);
        } catch (IOException ex) {
            throw new BusinessException("加载 PDF 文档进行坐标裁图失败：" + ex.getMessage(), ex);
        }
    }

    /**
     * 对指定页码的一组归一化坐标框执行批量裁图并返回 PNG 字节列表
     *
     * @param pdfBytes        PDF 二进制内容
     * @param pageIndex       页码（从 0 开始）
     * @param normalizedBoxes 归一化坐标列表，每个元素为 {@code [x1, y1, x2, y2]}
     * @param dpi             渲染 DPI
     * @return PNG 图片字节列表
     */
    public List<byte[]> cropRegions(byte[] pdfBytes, int pageIndex, List<int[]> normalizedBoxes, int dpi) {
        if (normalizedBoxes == null || normalizedBoxes.isEmpty()) {
            return List.of();
        }
        try (PdfPageSession session = openSession(pdfBytes, dpi)) {
            List<byte[]> images = new ArrayList<>(normalizedBoxes.size());
            for (int[] box : normalizedBoxes) {
                byte[] cropped = session.cropRegion(pageIndex, box);
                if (cropped != null && cropped.length > 0) {
                    images.add(cropped);
                }
            }
            return images;
        }
    }

    /**
     * PDF 页面懒渲染与区域裁切会话，使用后需关闭释放 {@link PDDocument}
     */
    public static final class PdfPageSession implements AutoCloseable {

        private final PDDocument document;
        private final PDFRenderer renderer;
        private final int dpi;
        private final Map<Integer, BufferedImage> renderedPageCache = new HashMap<>();

        private PdfPageSession(PDDocument document, int dpi) {
            this.document = document;
            this.renderer = new PDFRenderer(document);
            this.dpi = dpi;
        }

        /**
         * 裁切指定页码上的单个归一化矩形区域并编码为 PNG 字节
         *
         * @param pageIndex 页码（从 0 开始）
         * @param box       归一化坐标 {@code [x1, y1, x2, y2]}（范围 0~1000）
         * @return PNG 字节数组；若坐标无效或区域过小则返回 null
         */
        public byte[] cropRegion(int pageIndex, int[] box) {
            if (box == null || box.length < 4) {
                return null;
            }
            if (pageIndex < 0 || pageIndex >= document.getNumberOfPages()) {
                log.warn("OCR 坐标页码越界，跳过裁图: [pageIndex={}, totalPages={}]",
                        pageIndex, document.getNumberOfPages());
                return null;
            }

            BufferedImage pageImage = getOrRenderPage(pageIndex);
            int imgWidth = pageImage.getWidth();
            int imgHeight = pageImage.getHeight();

            int rawX1 = Math.min(box[0], box[2]);
            int rawY1 = Math.min(box[1], box[3]);
            int rawX2 = Math.max(box[0], box[2]);
            int rawY2 = Math.max(box[1], box[3]);

            int px1 = clamp((int) Math.floor(rawX1 * imgWidth / NORMALIZED_SCALE) - CROP_PADDING_PX, 0, imgWidth);
            int py1 = clamp((int) Math.floor(rawY1 * imgHeight / NORMALIZED_SCALE) - CROP_PADDING_PX, 0, imgHeight);
            int px2 = clamp((int) Math.ceil(rawX2 * imgWidth / NORMALIZED_SCALE) + CROP_PADDING_PX, 0, imgWidth);
            int py2 = clamp((int) Math.ceil(rawY2 * imgHeight / NORMALIZED_SCALE) + CROP_PADDING_PX, 0, imgHeight);

            int cropWidth = px2 - px1;
            int cropHeight = py2 - py1;
            if (cropWidth < MIN_CROP_SIZE_PX || cropHeight < MIN_CROP_SIZE_PX) {
                log.debug("OCR 坐标区域过小，跳过裁图: [pageIndex={}, width={}, height={}]",
                        pageIndex, cropWidth, cropHeight);
                return null;
            }

            BufferedImage subImage = pageImage.getSubimage(px1, py1, cropWidth, cropHeight);
            try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                ImageIO.write(subImage, "png", baos);
                return baos.toByteArray();
            } catch (IOException ex) {
                throw new BusinessException("编码裁切插图为 PNG 失败", ex);
            }
        }

        private BufferedImage getOrRenderPage(int pageIndex) {
            BufferedImage cached = renderedPageCache.get(pageIndex);
            if (cached != null) {
                return cached;
            }
            try {
                BufferedImage rendered = renderer.renderImageWithDPI(pageIndex, dpi, ImageType.RGB);
                renderedPageCache.put(pageIndex, rendered);
                return rendered;
            } catch (IOException ex) {
                throw new BusinessException("渲染 PDF 第 " + (pageIndex + 1) + " 页失败", ex);
            }
        }

        private static int clamp(int value, int min, int max) {
            return Math.max(min, Math.min(max, value));
        }

        @Override
        public void close() {
            renderedPageCache.clear();
            try {
                document.close();
            } catch (IOException ex) {
                log.warn("关闭 PDF 文档句柄失败（忽略）: {}", ex.getMessage());
            }
        }
    }
}
