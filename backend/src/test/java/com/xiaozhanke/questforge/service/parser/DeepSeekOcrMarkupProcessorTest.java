package com.xiaozhanke.questforge.service.parser;

import com.xiaozhanke.questforge.service.parser.DeepSeekOcrMarkupProcessor.OcrPage;
import com.xiaozhanke.questforge.service.parser.DeepSeekOcrMarkupProcessor.ProcessedOcrResult;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link DeepSeekOcrMarkupProcessor} 单元测试：验证全角/半角标记、多框坐标、图片裁切替换与长度告警注入。
 *
 * @author xiaozhanke
 */
class DeepSeekOcrMarkupProcessorTest {

    private final DeepSeekOcrMarkupProcessor processor = new DeepSeekOcrMarkupProcessor();

    @Test
    void 解析全角与半角标记并替换图片框为平台文件链接() {
        List<String> croppedNames = new ArrayList<>();
        List<int[]> croppedBoxes = new ArrayList<>();
        AtomicLong seq = new AtomicLong(500L);

        String page0Text = """
                <｜ref｜>标题<｜/ref｜><｜box｜>[[52, 40, 948, 96]]<｜/box｜>
                # 2025年上海市高三生物学模拟卷

                <｜ref｜>text<｜/ref｜><｜box｜>[[52, 110, 948, 220]]<｜/box｜>
                1. 观察下列实验装置图：

                <｜ref｜>image<｜/ref｜><｜box｜>[[100, 240, 480, 500], [520, 240, 900, 500]]<｜/box｜>

                <|ref|>table<|/ref|><|box|>[[60, 530, 940, 720]]<|/box|>
                | 组别 | 数值 |
                | --- | --- |
                | A | 10 |
                """;

        String page1Text = """
                <｜ref｜>插图<｜/ref｜><｜box｜>[[150.5, 100.2, 850.8, 420.6]]<｜/box｜>
                2. 上述实验结论是 ______。
                """;

        ProcessedOcrResult result = processor.processPages(
                List.of(
                        new OcrPage(0, page0Text, "stop"),
                        new OcrPage(1, page1Text, "length")
                ),
                null,
                (pageIdx, box, suggestedName) -> {
                    croppedNames.add(suggestedName);
                    croppedBoxes.add(box);
                    return seq.incrementAndGet();
                }
        );

        assertThat(croppedNames).containsExactly("page_1_img_1.png", "page_1_img_2.png", "page_2_img_1.png");
        assertThat(croppedBoxes.get(0)).containsExactly(100, 240, 480, 500);
        assertThat(croppedBoxes.get(1)).containsExactly(520, 240, 900, 500);
        assertThat(croppedBoxes.get(2)).containsExactly(151, 100, 851, 421);

        assertThat(result.imageFileIds())
                .containsEntry("page_1_img_1.png", 501L)
                .containsEntry("page_1_img_2.png", 502L)
                .containsEntry("page_2_img_1.png", 503L);

        assertThat(result.markdown())
                .contains("# 2025年上海市高三生物学模拟卷")
                .contains("![](/api/files/501)")
                .contains("![](/api/files/502)")
                .contains("![](/api/files/503)")
                .contains("| 组别 | 数值 |")
                .contains("第 2 页 OCR 识别达到长度上限")
                .doesNotContain("<｜ref｜>")
                .doesNotContain("<|ref|>")
                .doesNotContain("<｜box｜>")
                .doesNotContain("<|box|>");
    }

    @Test
    void 忽略_image_caption_与_figure_caption_等图注文本标签避免图文重复裁切() {
        AtomicLong seq = new AtomicLong(600L);
        String pageText = """
                <｜ref｜>image<｜/ref｜><｜box｜>[[120, 200, 480, 460]]<｜/box｜>
                <｜ref｜>image_caption<｜/ref｜><｜box｜>[[250, 470, 350, 495]]<｜/box｜>
                <center>图1</center>
                <｜ref｜>figure_caption<｜/ref｜><｜box｜>[[250, 720, 350, 745]]<｜/box｜>
                <center>图2</center>
                <｜ref｜>image_footnote<｜/ref｜><｜box｜>[[100, 760, 500, 790]]<｜/box｜>
                注：图中数字代表年份
                """;

        ProcessedOcrResult result = processor.processPages(
                List.of(new OcrPage(0, pageText, "stop")),
                null,
                (pageIdx, box, suggestedName) -> seq.incrementAndGet()
        );

        assertThat(result.imageFileIds()).hasSize(1).containsEntry("page_1_img_1.png", 601L);
        assertThat(result.markdown())
                .contains("![](/api/files/601)")
                .contains("<center>图1</center>")
                .contains("<center>图2</center>")
                .contains("注：图中数字代表年份")
                .doesNotContain("<｜ref｜>");
    }
}
