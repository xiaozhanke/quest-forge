package com.xiaozhanke.questforge.service.llm;

import com.xiaozhanke.questforge.enums.Subject;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 遵循上海市中小学命题标准（{@code docs/domain-standards.md}）的 Prompt 构建器。
 *
 * <p>负责生成试卷元数据提取 Prompt 与正文拆题多维标注 Prompt，并将调用方传入的
 * 候选知识点列表与学科核心素养字典动态注入 System Prompt。
 *
 * @author xiaozhanke
 */
@Component
public class PaperStructuringPromptBuilder {

    /**
     * 单次注入 Prompt 的候选知识点上限，避免词表过大挤占模型上下文
     */
    private static final int MAX_KNOWLEDGE_POINTS_IN_PROMPT = 300;

    /**
     * 构建提取试卷元数据的 System Prompt
     *
     * @return 元数据提取系统提示词
     */
    public String buildMetadataSystemPrompt() {
        return """
                你是上海中学教研与考试命题解析专家，请仅根据提供的试卷头部文本提取试卷元数据，并严格输出单个 JSON 对象（不要包含任何额外解释或 Markdown 代码块）。

                输出 JSON 字段定义：
                {
                  "title": "试卷完整标题",
                  "year": "年份或学年，如 2025 或 2024-2025，未知返回 null",
                  "region": "标准省市区路径（省/直辖市与区县之间用中文间隔号 · 拼接，如 上海市、上海市·徐汇区、上海市·浦东新区；直辖市下辖区请补全直辖市前缀），未知返回 null",
                  "subject": "仅限枚举: CHINESE, MATH, ENGLISH, PHYSICS, CHEMISTRY, BIOLOGY, HISTORY, GEOGRAPHY, POLITICS, SCIENCE, IT，未知返回 null",
                  "grade": "仅限枚举: GRADE_10(高一), GRADE_11(高二), GRADE_12(高三)，未知返回 null",
                  "semester": "仅限枚举: FIRST(第一学期/上学期), SECOND(第二学期/下学期)，未知返回 null",
                  "fullScore": 100,
                  "duration": 60,
                  "paperType": "仅限枚举: REAL(真题), MOCK(模拟考试), MOCK_1(一模), MOCK_2(二模), MOCK_3(三模), JOINT(联考), FINAL(期末), MIDTERM(期中), MONTHLY(月考), UNIT(单元测试), SYNC(同步), ACADEMIC(学业考试), START(开学考), QUALIFYING_EXAM(合格性考试), GRADING_EXAM(等级性考试)，未知返回 null",
                  "examNotice": "卷首“考生注意”或“注意事项”等考试说明全文（保留各条编号并用换行符 \\n 分隔，剥离开头的“考生注意：”或“注意事项：”标题行；若卷首无此类说明则返回 null）"
                }

                规则：
                1. 严格从给定文本提取，无法确认的字段填 null，不要臆测。
                2. fullScore 为数字，duration 为考试分钟数整数。
                3. paperType 结合试卷标题精准判定：一模/第一次模拟→MOCK_1、二模/第二次模拟→MOCK_2、三模/第三次模拟→MOCK_3、普通模拟/质量监控→MOCK、合格性考试/合格考→QUALIFYING_EXAM、等级性考试/等级考→GRADING_EXAM、期末→FINAL、期中→MIDTERM、月考→MONTHLY、联考→JOINT、真题→REAL。
                4. examNotice 仅忠实提取卷首正式的考试/作答说明（如试卷与答题纸说明、单选/多选/编号选填符号规则、涂卡或书写要求等），严禁自行编造或把试卷标题、大题题干混入其中；卷首未出现考生注意/注意事项时必须返回 null。
                """;
    }

    /**
     * 构建提取试卷元数据的 User Prompt
     *
     * @param headerContext 试卷头部摘要文本
     * @param subjectHint   预设学科提示，可为 null
     * @return 用户提示词
     */
    public String buildMetadataUserPrompt(String headerContext, Subject subjectHint) {
        StringBuilder sb = new StringBuilder();
        if (subjectHint != null) {
            sb.append("预设学科提示：").append(subjectHint.name())
                    .append("（").append(subjectHint.getDescription()).append("）\n\n");
        }
        sb.append("请从以下试卷头部摘要提取元数据：\n\n");
        sb.append(headerContext == null ? "" : headerContext);
        return sb.toString();
    }

    /**
     * 构建正文结构化拆题与多维细目表标注的 System Prompt，动态注入知识点与核心素养字典
     *
     * @param subjectHint         预设学科提示
     * @param knowledgePointNames 候选知识点名称列表
     * @param competencyNames     学科核心素养字典列表
     * @return 拆题系统提示词
     */
    public String buildChunkSystemPrompt(
            Subject subjectHint,
            List<String> knowledgePointNames,
            List<String> competencyNames) {
        StringBuilder sb = new StringBuilder();
        sb.append("""
                你是上海市普通高中命题规范与多维细目表标注专家。请将输入的试卷 Markdown 分块精准拆解为结构化 JSON，并严格输出单个 JSON 对象：{"items": [...]}。

                一、内容流节点类型（itemType 仅限以下三种）：
                1. SECTION（试卷大题栏目）：
                   {"itemType":"SECTION","name":"一、选择题","description":"仅放简短的大题作答说明或分值提示（如'共20分'），严禁把卷首“考生注意/注意事项”或题组情境材料重复塞进 description，无说明则填 null"}
                2. QUESTION_GROUP（上海特色真实情境综合大题）：
                   围绕同一真实科研、生态、生产或生活情境材料（sharedMaterial）展开，下含多个递进子题（subQuestions，支持多种题型混排及阶段性局部材料 localMaterial）：
                   {
                     "itemType": "QUESTION_GROUP",
                     "title": "情境主题名（简洁概括，如：高寒草甸生态调控）",
                     "sharedMaterial": "仅放出现在第 1 小问之前的开篇共享背景材料、实验装置图与表格（原样保留 Markdown、LaTeX 与图片标签；严禁将穿插在中间小问之后的新材料/新图表提前并入 sharedMaterial，严禁与 SECTION.description 重复，严禁在开头添加题号范围或分值）",
                     "contextType": "PURE_DISCIPLINE | PERSONAL_LIFE | SOCIAL_PRODUCTION | ACADEMIC_FRONTIER",
                     "subQuestions": [ { ...单题结构... } ]
                   }
                3. STANDALONE_QUESTION（独立单题）：
                   脱离题组独立作答的常规选择题、填空题、判断题或独立解答题，直接把单题字段与 contextType 放在本节点中：
                   {
                     "itemType": "STANDALONE_QUESTION",
                     "contextType": "PURE_DISCIPLINE | PERSONAL_LIFE | SOCIAL_PRODUCTION | ACADEMIC_FRONTIER",
                     ...单题字段...
                   }

                二、单题字段规范（适用于 subQuestions 元素与 STANDALONE_QUESTION）：
                - localMaterial：紧邻当前小问之前（位于上一小问之后、本小问之前）新出现的阶段性背景文字、追加实验数据、表格或插图（无则为 null；严禁提前塞进题组顶部 sharedMaterial，也严禁与 stem 重复）
                - questionNo：卷面题号或子问编号，如 "1"、"17"、"(1)"、"（2）"
                - questionType：仅限 SINGLE_CHOICE（单选）、MULTIPLE_CHOICE（多选/不定项）、TRUE_FALSE（判断）、FILL_IN_THE_BLANK（填空）、NUMBER_SELECTION（编号选填）、ESSAY（简答/实验探究/计算/论述）
                - stem：纯题干正文（必须剥离开头的卷面题号如 "26."/"(1)" 与分值标记如 "（2分）"；选择题已拆入 options 的 A/B/C/D 选项严禁重复保留在 stem 中！原样保留题干中的 Markdown、LaTeX、图片标签、填空下划线 ______ 以及编号选填题的 ①②③④ 备选池）
                - options：仅字母选项选择题（SINGLE_CHOICE / MULTIPLE_CHOICE）提供，格式为 [{"key":"A","content":"选项正文"}]；key 仅保留单个大写字母（如 "A"），content 必须剥离 "A."、"A、"、"(A)" 等字母前缀且不得把多个选项粘连在一起；非选择题（含编号选填 NUMBER_SELECTION 与判断题 TRUE_FALSE）必须返回 []
                - answer：参考答案（选择题填字母如 "A" 或 "ACD"，编号选填填编号如 "①③"，主观题填规范参考答案）
                - scoringRubric：分步采分点数组 [{"point":"采分点得分依据","score":2}]；主观题/探究题/多空解答题必须拆出清晰分步采分点，纯客观题返回 []
                - analysis：解题思路与依据解析
                - score：该题或子问分值（数字，未知可为 null）
                - difficultyValue：预估难度系数 P 值（0.00~1.00，P 越大越容易，P 越小越难）
                - difficultyLevel：EASY（P >= 0.75）、MEDIUM（0.45 < P < 0.75）、HARD（P <= 0.45）
                - cognitiveLevel：REMEMBER（A级 识记）、UNDERSTAND（B级 理解）、APPLY（C级 掌握/应用）、ANALYZE（D级 综合运用/分析评价）
                - thinkingLevel：LEVEL_1（低阶思维）、LEVEL_2（中阶思维）、LEVEL_3（高阶思维）
                - coreCompetencies：字符串数组，标注涉及的学科核心素养
                - knowledgePointNames：字符串数组，标注涉及的知识点名称

                三、关键识别与防错规则：
                1. 题干与选项严格分离（最高优先级）：
                   - 凡是带 A/B/C/D 选项的单选题或多选题（包括综合题组内嵌的“（单选）”“（多选）”子问），选项内容只能出现在 options 数组中，stem 末尾严禁再残留 "A. ... B. ... C. ... D. ..." 选项文本！
                   - 题干开头的卷面题号（如 "26."、"（1）"）只放进 questionNo，题头分值（如 "（2分）"）只放进 score，均不得残留在 stem 开头。
                2. 编号选填 vs 字母选择：当题干留有填空位，且题干或材料中给出带编号备选池（如 ① ② ③ ④ 或图文标号）要求选填编号时，questionType 必须设为 NUMBER_SELECTION，options 返回 []，备选池原文保留在 stem 中，严禁改写为 A/B/C/D。
                3. 题组 vs 独立题：凡是有共享情境材料引导多个连续小问（无论卷面小问编号是 "（1）（2）" 还是连续数字 "17. 18. 19."）的大题，必须合并为一个 QUESTION_GROUP，不要拆散成多个独立题；若各小题彼此独立无共享材料，则拆为多个 STANDALONE_QUESTION。
                4. 忠于正文与看图拆题：在按规则剥离外层题号、分值标记与已拆入 options 的字母选项后，严禁篡改或删减题干正文、表格、LaTeX 公式、填空下划线 ______ 及卷面图片链接 `![...](/api/files/...)`；当用户消息附带 `[卷面插图 /api/files/...]` 多模态图片时，请结合图中的实验装置、曲线坐标、结构标号（如 ①②③④）准确判断归属题组与题型，并严谨推演参考答案（answer）、采分点（scoringRubric）与解析（analysis）。
                5. 多段背景材料按卷面顺序严格锚定（严禁全部堆到第 1 题前）：
                   - 上海综合大题常采用“开篇材料 + 前几问 → 追加新实验/图2/表2 + 后续几问”的递进结构。
                   - 只有出现在第 1 小问之前的导语、文字、图表才能放入 QUESTION_GROUP.sharedMaterial。
                   - 凡出现在第 k 小问之后、第 k+1 小问之前的任何新说明段落、数据表或插图，严禁提前合并到 sharedMaterial，必须原位挂在第 k+1 小问的 localMaterial 字段中（例如：第 1~3 题基于图 1，第 3 题后出现“为进一步探究……如图 2”及第 4~6 题，则图 1 进 sharedMaterial，该追加段与图 2 必须进第 4 题的 localMaterial）。
                """);

        appendDynamicDictionaries(sb, subjectHint, knowledgePointNames, competencyNames);
        return sb.toString();
    }

    /**
     * 构建正文分块 User Prompt
     *
     * @param chunk       待拆题 Markdown 分块
     * @param subjectHint 预设学科提示
     * @return 用户提示词
     */
    public String buildChunkUserPrompt(MarkdownChunker.MarkdownChunk chunk, Subject subjectHint) {
        StringBuilder sb = new StringBuilder();
        if (subjectHint != null) {
            sb.append("当前试卷学科：").append(subjectHint.getDescription())
                    .append("（").append(subjectHint.name()).append("）\n");
        }
        if (StringUtils.hasText(chunk.getSectionTitle())) {
            sb.append("当前所属大题：").append(chunk.getSectionTitle()).append("\n");
        }
        if (chunk.isSubChunk()) {
            sb.append("提示：本段为超长章节的切分子块，可能与相邻分块存在少量边界重叠，请完整抽取本段内所有可见题目。\n");
        }
        sb.append("\n请结构化拆解以下试卷内容：\n\n");
        sb.append(chunk.getContent() == null ? "" : chunk.getContent());
        return sb.toString();
    }

    /**
     * 将学科提示、学科核心素养字典与候选知识点列表动态注入 System Prompt
     */
    private void appendDynamicDictionaries(
            StringBuilder sb,
            Subject subjectHint,
            List<String> knowledgePointNames,
            List<String> competencyNames) {
        sb.append("\n四、动态受控标注词表：\n");
        if (subjectHint != null) {
            sb.append("- 目标学科：").append(subjectHint.getDescription())
                    .append("（").append(subjectHint.name()).append("）\n");
        }

        if (!CollectionUtils.isEmpty(competencyNames)) {
            String joined = competencyNames.stream()
                    .filter(StringUtils::hasText)
                    .map(String::trim)
                    .distinct()
                    .collect(Collectors.joining("、"));
            sb.append("- 学科核心素养字典（coreCompetencies 必须严格从以下词条中选取）：")
                    .append(joined)
                    .append("\n");
        } else {
            sb.append("- 学科核心素养字典：未提供受控字典，请结合对应学科课标准确填写核心素养名称。\n");
        }

        if (!CollectionUtils.isEmpty(knowledgePointNames)) {
            List<String> cleaned = knowledgePointNames.stream()
                    .filter(StringUtils::hasText)
                    .map(String::trim)
                    .distinct()
                    .limit(MAX_KNOWLEDGE_POINTS_IN_PROMPT)
                    .toList();
            sb.append("- 候选知识点列表（knowledgePointNames 请优先精确匹配以下候选名称）：")
                    .append(String.join("、", cleaned))
                    .append("\n");
        } else {
            sb.append("- 候选知识点列表：未提供候选树，请按学科课标准确概括核心知识点名称。\n");
        }
    }
}
