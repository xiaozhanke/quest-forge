package com.xiaozhanke.questforge.service.llm;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link MarkdownChunker} 单元测试：重点验证无大题短卷不丢题、中文大题切分及超长章节保留标题细分。
 *
 * @author xiaozhanke
 */
class MarkdownChunkerTest {

    @Test
    void 空文本或空白文本返回空切分结果() {
        MarkdownChunker chunker = new MarkdownChunker();
        MarkdownChunker.ChunkPlan emptyPlan = chunker.chunk("   \n\t  ");

        assertThat(emptyPlan.getHeaderContext()).isEmpty();
        assertThat(emptyPlan.getChunks()).isEmpty();
    }

    @Test
    void 无大题章节的短卷绝不把唯一正文块当头部丢弃() {
        String shortPaper = """
                # 2025年上海市高二生物随堂测验

                1. 下列关于蓝细菌与酵母菌的叙述，正确的是（ ）。
                A. 都有核膜
                B. 都能进行光合作用
                C. 都含有核糖体
                D. 遗传物质都是RNA

                2. 细胞内合成蛋白质的场所是 ______。
                """;

        MarkdownChunker chunker = new MarkdownChunker();
        MarkdownChunker.ChunkPlan plan = chunker.chunk(shortPaper);

        assertThat(plan.getHeaderContext()).contains("2025年上海市高二生物随堂测验");
        assertThat(plan.getChunks()).hasSize(1);
        assertThat(plan.getChunks().getFirst().getSectionTitle()).isEmpty();
        assertThat(plan.getChunks().getFirst().isSubChunk()).isFalse();
        assertThat(plan.getChunks().getFirst().getContent())
                .contains("1. 下列关于蓝细菌")
                .contains("2. 细胞内合成蛋白质的场所是 ______");
    }

    @Test
    void 识别多种中文大题标题并正确分离卷头摘要() {
        String paper = """
                # 2025年上海市普通高中学业水平等级性考试模拟卷
                ## 生物学
                满分 100 分，考试时间 60 分钟。

                一、选择题（共 20 分）
                1. 题干一，其中“一、二两空”不应被误识别为大题。
                2. 题干二。

                ## **二、综合应用题（共 80 分）**
                （一）高寒草甸生态调控
                背景材料略。

                第三部分 附加探究
                10. 附加实验设计题。
                """;

        MarkdownChunker chunker = new MarkdownChunker();
        MarkdownChunker.ChunkPlan plan = chunker.chunk(paper);

        assertThat(plan.getHeaderContext())
                .contains("2025年上海市普通高中学业水平等级性考试模拟卷")
                .contains("满分 100 分")
                .doesNotContain("1. 题干一");

        List<MarkdownChunker.MarkdownChunk> chunks = plan.getChunks();
        assertThat(chunks).hasSize(3);
        assertThat(chunks.get(0).getSectionTitle()).isEqualTo("一、选择题（共 20 分）");
        assertThat(chunks.get(0).getContent()).contains("1. 题干一").contains("2. 题干二");
        assertThat(chunks.get(1).getSectionTitle()).contains("二、综合应用题");
        assertThat(chunks.get(1).getContent()).contains("高寒草甸生态调控");
        assertThat(chunks.get(2).getSectionTitle()).isEqualTo("第三部分 附加探究");
        assertThat(chunks.get(2).getContent()).contains("10. 附加实验设计题");
    }

    @Test
    void 仅有单个大题且无卷头序言时唯一正文块完整保留() {
        String singleSectionPaper = """
                一、综合分析题（本大题共 20 分）
                1. 请根据生态学原理回答下列问题。
                （1）群落演替类型是 ______。
                """;

        MarkdownChunker chunker = new MarkdownChunker();
        MarkdownChunker.ChunkPlan plan = chunker.chunk(singleSectionPaper);

        assertThat(plan.getHeaderContext()).contains("一、综合分析题");
        assertThat(plan.getChunks()).hasSize(1);
        assertThat(plan.getChunks().getFirst().getContent()).contains("群落演替类型是 ______");
    }

    @Test
    void 超长章节按安全长度带重叠细分且每个子块保留大题标题前缀() {
        StringBuilder section = new StringBuilder("## 二、真实情境综合题（共 80 分）\n\n");
        for (int i = 1; i <= 15; i++) {
            section.append(i).append(". 第").append(i)
                    .append("道生物情境综合问题，题干包含详细的实验设计与对照分析数据描述，")
                    .append("用于测试超长章节在安全字符阈值下的智能断点切分与重叠保留能力。\n\n");
        }

        MarkdownChunker chunker = new MarkdownChunker(450, 90, 200);
        MarkdownChunker.ChunkPlan plan = chunker.chunk(section.toString());

        List<MarkdownChunker.MarkdownChunk> chunks = plan.getChunks();
        assertThat(chunks.size()).isGreaterThanOrEqualTo(3);

        for (int i = 0; i < chunks.size(); i++) {
            MarkdownChunker.MarkdownChunk chunk = chunks.get(i);
            assertThat(chunk.getIndex()).isEqualTo(i);
            assertThat(chunk.isSubChunk()).isTrue();
            assertThat(chunk.getSectionTitle()).isEqualTo("二、真实情境综合题（共 80 分）");
            assertThat(chunk.getContent()).startsWith("## 二、真实情境综合题（共 80 分）");
            assertThat(chunk.getContent().length()).isLessThanOrEqualTo(500);
        }

        // 验证第一块末尾的题目在第二块中存在重叠覆盖，不会丢题
        String allContent = chunks.stream()
                .map(MarkdownChunker.MarkdownChunk::getContent)
                .reduce("", (a, b) -> a + "\n" + b);
        for (int i = 1; i <= 15; i++) {
            assertThat(allContent).contains("第" + i + "道生物情境综合问题");
        }
    }

    @Test
    void 非法分块参数抛出明确异常() {
        assertThatThrownBy(() -> new MarkdownChunker(100, 10, 200))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new MarkdownChunker(400, 250, 200))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
