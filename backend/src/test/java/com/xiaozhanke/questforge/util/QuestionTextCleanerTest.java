package com.xiaozhanke.questforge.util;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link QuestionTextCleaner} 题干、选项与重复材料清洗单元测试。
 *
 * @author xiaozhanke
 */
class QuestionTextCleanerTest {

    @Test
    void 剥离多行重复选项与开头题号分值_还原真实多选题干() {
        String rawStem = """
                26.（2分）据图4分析，下列关于皮肤过敏性炎症中的JAK1叙述正确的是______。（多选）
                A. JAK1和细胞因子竞争细胞因子受体
                B. JAKI的激活依赖于结合了细胞因子的受体
                C. JAKI信号传导可引起化学信号→电信号的转换
                D. JAKI信号传导最终产生瘙痒感觉是非条件反射
                """;
        Map<String, String> options = new LinkedHashMap<>();
        options.put("A", "JAK1和细胞因子竞争细胞因子受体");
        options.put("B", "JAK1的激活依赖于结合了细胞因子的受体");
        options.put("C", "JAK1信号传导可引起化学信号→电信号的转换");
        options.put("D", "JAK1信号传导最终产生瘙痒感觉是非条件反射");

        String cleaned = QuestionTextCleaner.cleanQuestionStem(rawStem, options);

        assertThat(cleaned).isEqualTo("据图4分析，下列关于皮肤过敏性炎症中的JAK1叙述正确的是______。（多选）");
    }

    @Test
    void 剥离带列表加粗和双列排版的重复选项() {
        String rawStem = """
                (1) (3分) 下列叙述正确的是（ ）。
                - **A.** 细胞膜具有选择透过性    - **B.** 线粒体能进行有氧呼吸
                - **C.** 叶绿体只存在于动物细胞  - **D.** 核糖体合成蛋白质
                """;
        Map<String, String> options = new LinkedHashMap<>();
        options.put("A", "细胞膜具有选择透过性");
        options.put("B", "线粒体能进行有氧呼吸");
        options.put("C", "叶绿体只存在于动物细胞");
        options.put("D", "核糖体合成蛋白质");

        String cleaned = QuestionTextCleaner.cleanQuestionStem(rawStem, options);

        assertThat(cleaned).isEqualTo("下列叙述正确的是（ ）。");
    }

    @Test
    void 剥离单行内联重复选项() {
        String rawStem = "ATP 分子的结构简式是 A-P~P~P，下列说法正确的是（ ）。 A. ATP 合成需要酶的催化 B. 细胞内大量储存 ATP C. ATP 是主要能源物质 D. 吸能反应伴随 ATP 合成";
        Map<String, String> options = new LinkedHashMap<>();
        options.put("A", "ATP 合成需要酶的催化");
        options.put("B", "细胞内大量储存 ATP");
        options.put("C", "ATP 是主要能源物质");
        options.put("D", "吸能反应伴随 ATP 合成");

        String cleaned = QuestionTextCleaner.cleanQuestionStem(rawStem, options);

        assertThat(cleaned).isEqualTo("ATP 分子的结构简式是 A-P~P~P，下列说法正确的是（ ）。");
    }

    @Test
    void 编号选填题无结构化选项时完整保留编号备选池且不误伤数字开头正文() {
        String numberSelectionStem = """
                （2）图4中属于内环境的物质或结构有______。（编号选填）
                ① JAK1 ② JAK1受体 ③ 神经肽
                ④ 神经肽受体 ⑤ 淋巴细胞 ⑥ 细胞因子
                """;
        String cleanedNumberSelection = QuestionTextCleaner.cleanQuestionStem(numberSelectionStem, Map.of());
        assertThat(cleanedNumberSelection)
                .startsWith("图4中属于内环境的物质或结构有______。")
                .contains("① JAK1")
                .contains("⑥ 细胞因子");

        String yearStem = "2024年科研团队在3.5 mL缓冲液中测定了酶活性变化。";
        assertThat(QuestionTextCleaner.cleanQuestionStem(yearStem, Map.of())).isEqualTo(yearStem);

        String decimalStem = "3.14 mol 葡萄糖彻底氧化分解可释放大量能量。";
        assertThat(QuestionTextCleaner.cleanQuestionStem(decimalStem, Map.of())).isEqualTo(decimalStem);
    }

    @Test
    void 题干提及字母但非选项列表时绝不误删() {
        String stem = "实验将 A. 组与 B. 组对照处理后，测定其光合速率差异，据此判断正确的结论是（ ）。";
        Map<String, String> options = new LinkedHashMap<>();
        options.put("A", "光照强度是唯一限制因素");
        options.put("B", "温度升高抑制光反应");
        options.put("C", "二氧化碳浓度不足导致暗反应减慢");
        options.put("D", "叶绿素含量显著增加");

        assertThat(QuestionTextCleaner.cleanQuestionStem(stem, options)).isEqualTo(stem);
    }

    @Test
    void 规范化选项键并识别大题说明与题组共享材料重复() {
        assertThat(QuestionTextCleaner.cleanOptionKey(" A. ")).isEqualTo("A");
        assertThat(QuestionTextCleaner.cleanOptionKey("（b）")).isEqualTo("B");
        assertThat(QuestionTextCleaner.cleanOptionKey("c、")).isEqualTo("C");

        String material = "一些细胞因子主要依赖酪氨酸激酶JAK1促进过敏性炎症，研究机制如图4。";
        assertThat(QuestionTextCleaner.isRedundantSectionDescription(material, material)).isTrue();
        assertThat(QuestionTextCleaner.isRedundantSectionDescription("本题共17分", material)).isFalse();
    }

}
