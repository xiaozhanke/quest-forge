package com.xiaozhanke.questforge.util;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link JsonRepairUtils} 单元测试：校验围栏剥离与截断 JSON 节点挽回能力。
 *
 * @author xiaozhanke
 */
class JsonRepairUtilsTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Test
    void 剥离_Markdown_代码块围栏与前导解释文本() {
        String raw = """
                好的，这是解析结果：
                ```json
                {"items": [{"itemType": "SECTION", "name": "一、选择题"}]}
                ```
                """;

        JsonNode node = JsonRepairUtils.parseWithRepair(raw, objectMapper);
        assertThat(node.path("items")).hasSize(1);
        assertThat(node.path("items").get(0).path("name").asString()).isEqualTo("一、选择题");
    }

    @Test
    void 挽回_items_数组截断前已完整输出的前置题目节点() {
        String truncated = """
                {"items": [
                  {"itemType": "SECTION", "name": "一、选择题"},
                  {"itemType": "STANDALONE_QUESTION", "questionNo": "1", "stem": "完整题干"},
                  {"itemType": "STANDALONE_QUESTION", "questionNo": "2", "stem": "此处输出到一半被截断
                """;

        JsonNode node = JsonRepairUtils.parseWithRepair(truncated, objectMapper);
        assertThat(node.path("items")).hasSize(2);
        assertThat(node.path("items").get(0).path("name").asString()).isEqualTo("一、选择题");
        assertThat(node.path("items").get(1).path("stem").asString()).isEqualTo("完整题干");
    }

    @Test
    void 挽回嵌套情境题组截断前已完整输出的子题() {
        String truncated = """
                {
                  "items": [
                    {
                      "itemType": "QUESTION_GROUP",
                      "title": "高寒草甸生态调控",
                      "subQuestions": [
                        {"questionNo": "(1)", "stem": "已完成第一小问"},
                        {"questionNo": "(2)", "stem": "已完成第二小问"},
                        {"questionNo": "(3)", "stem": "第三小问输出未完成，括号和引号都未闭合
                """;

        JsonNode node = JsonRepairUtils.parseWithRepair(truncated, objectMapper);
        assertThat(node.path("items")).hasSize(1);
        JsonNode group = node.path("items").get(0);
        assertThat(group.path("title").asString()).isEqualTo("高寒草甸生态调控");
        assertThat(group.path("subQuestions")).hasSize(2);
        assertThat(group.path("subQuestions").get(0).path("questionNo").asString()).isEqualTo("(1)");
        assertThat(group.path("subQuestions").get(1).path("questionNo").asString()).isEqualTo("(2)");
    }
}
