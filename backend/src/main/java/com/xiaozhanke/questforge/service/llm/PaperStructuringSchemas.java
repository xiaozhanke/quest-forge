package com.xiaozhanke.questforge.service.llm;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 试卷元数据与结构化拆题的 JSON Schema 定义工具。
 *
 * <p>严格遵循 DeepSeek 结构化 Schema 子集约定：所有对象均显式声明 {@code additionalProperties: false}
 * 且全部属性列入 {@code required}，可空字段采用 {@code anyOf: [..., {"type": "null"}]} 表示。</p>
 *
 * @author xiaozhanke
 */
public final class PaperStructuringSchemas {

    private static final Map<String, Object> METADATA_SCHEMA = buildMetadataSchema();
    private static final Map<String, Object> ITEMS_SCHEMA = buildItemsSchema();

    private PaperStructuringSchemas() {
    }

    /**
     * 获取试卷头部元数据提取的 JSON Schema
     *
     * @return 不可变 Schema Map
     */
    public static Map<String, Object> metadataSchema() {
        return METADATA_SCHEMA;
    }

    /**
     * 获取试卷正文内容流（{@code {"items": [...]}}）提取的 JSON Schema
     *
     * @return 不可变 Schema Map
     */
    public static Map<String, Object> itemsSchema() {
        return ITEMS_SCHEMA;
    }

    private static Map<String, Object> buildMetadataSchema() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("title", nullableType("string"));
        props.put("year", nullableType("string"));
        props.put("region", nullableType("string"));
        props.put("subject", nullableEnum("string", List.of(
                "CHINESE", "MATH", "ENGLISH", "PHYSICS", "CHEMISTRY",
                "BIOLOGY", "HISTORY", "GEOGRAPHY", "POLITICS", "SCIENCE", "IT"
        )));
        props.put("grade", nullableEnum("string", List.of("GRADE_10", "GRADE_11", "GRADE_12")));
        props.put("semester", nullableEnum("string", List.of("FIRST", "SECOND")));
        props.put("fullScore", nullableType("number"));
        props.put("duration", nullableType("integer"));
        props.put("paperType", nullableEnum("string", List.of(
                "REAL", "MOCK", "MOCK_1", "MOCK_2", "MOCK_3", "JOINT",
                "FINAL", "MIDTERM", "MONTHLY", "UNIT", "SYNC", "ACADEMIC",
                "START", "QUALIFYING_EXAM", "GRADING_EXAM"
        )));
        props.put("examNotice", nullableType("string"));
        return strictObject(props);
    }

    private static Map<String, Object> buildItemsSchema() {
        Map<String, Object> optionSchema = strictObject(orderedMap(
                "key", Map.of("type", "string"),
                "content", Map.of("type", "string")
        ));

        Map<String, Object> scoringPointSchema = strictObject(orderedMap(
                "point", Map.of("type", "string"),
                "score", nullableType("number")
        ));

        Map<String, Object> subQuestionProps = new LinkedHashMap<>();
        subQuestionProps.put("localMaterial", nullableType("string"));
        subQuestionProps.put("questionNo", nullableType("string"));
        subQuestionProps.put("questionType", Map.of(
                "type", "string",
                "enum", List.of("SINGLE_CHOICE", "MULTIPLE_CHOICE", "TRUE_FALSE",
                        "FILL_IN_THE_BLANK", "NUMBER_SELECTION", "ESSAY")
        ));
        subQuestionProps.put("stem", Map.of("type", "string"));
        subQuestionProps.put("options", Map.of("type", "array", "items", optionSchema));
        subQuestionProps.put("answer", nullableType("string"));
        subQuestionProps.put("scoringRubric", Map.of("type", "array", "items", scoringPointSchema));
        subQuestionProps.put("analysis", nullableType("string"));
        subQuestionProps.put("score", nullableType("number"));
        subQuestionProps.put("difficultyValue", nullableType("number"));
        subQuestionProps.put("difficultyLevel", nullableEnum("string", List.of("EASY", "MEDIUM", "HARD")));
        subQuestionProps.put("cognitiveLevel", nullableEnum("string", List.of("REMEMBER", "UNDERSTAND", "APPLY", "ANALYZE")));
        subQuestionProps.put("thinkingLevel", nullableEnum("string", List.of("LEVEL_1", "LEVEL_2", "LEVEL_3")));
        subQuestionProps.put("coreCompetencies", stringArray());
        subQuestionProps.put("knowledgePointNames", stringArray());
        Map<String, Object> subQuestionSchema = strictObject(subQuestionProps);

        Map<String, Object> itemProps = new LinkedHashMap<>();
        itemProps.put("itemType", Map.of(
                "type", "string",
                "enum", List.of("SECTION", "QUESTION_GROUP", "STANDALONE_QUESTION")
        ));
        itemProps.put("name", nullableType("string"));
        itemProps.put("description", nullableType("string"));
        itemProps.put("title", nullableType("string"));
        itemProps.put("sharedMaterial", nullableType("string"));
        itemProps.put("contextType", nullableEnum("string", List.of(
                "PURE_DISCIPLINE", "PERSONAL_LIFE", "SOCIAL_PRODUCTION", "ACADEMIC_FRONTIER"
        )));
        itemProps.put("subQuestions", nullableArray(subQuestionSchema));
        itemProps.put("localMaterial", nullableType("string"));
        itemProps.put("questionNo", nullableType("string"));
        itemProps.put("questionType", nullableEnum("string", List.of(
                "SINGLE_CHOICE", "MULTIPLE_CHOICE", "TRUE_FALSE",
                "FILL_IN_THE_BLANK", "NUMBER_SELECTION", "ESSAY"
        )));
        itemProps.put("stem", nullableType("string"));
        itemProps.put("options", nullableArray(optionSchema));
        itemProps.put("answer", nullableType("string"));
        itemProps.put("scoringRubric", nullableArray(scoringPointSchema));
        itemProps.put("analysis", nullableType("string"));
        itemProps.put("score", nullableType("number"));
        itemProps.put("difficultyValue", nullableType("number"));
        itemProps.put("difficultyLevel", nullableEnum("string", List.of("EASY", "MEDIUM", "HARD")));
        itemProps.put("cognitiveLevel", nullableEnum("string", List.of("REMEMBER", "UNDERSTAND", "APPLY", "ANALYZE")));
        itemProps.put("thinkingLevel", nullableEnum("string", List.of("LEVEL_1", "LEVEL_2", "LEVEL_3")));
        itemProps.put("coreCompetencies", nullableStringArray());
        itemProps.put("knowledgePointNames", nullableStringArray());

        Map<String, Object> itemSchema = strictObject(itemProps);
        return strictObject(Map.of("items", Map.of("type", "array", "items", itemSchema)));
    }

    private static Map<String, Object> strictObject(Map<String, Object> properties) {
        Map<String, Object> obj = new LinkedHashMap<>();
        obj.put("type", "object");
        obj.put("properties", properties);
        obj.put("required", List.copyOf(properties.keySet()));
        obj.put("additionalProperties", Boolean.FALSE);
        return obj;
    }

    private static Map<String, Object> nullableType(String type) {
        return Map.of("anyOf", List.of(Map.of("type", type), Map.of("type", "null")));
    }

    private static Map<String, Object> nullableEnum(String type, List<String> values) {
        return Map.of("anyOf", List.of(Map.of("type", type, "enum", values), Map.of("type", "null")));
    }

    private static Map<String, Object> stringArray() {
        return Map.of("type", "array", "items", Map.of("type", "string"));
    }

    private static Map<String, Object> nullableStringArray() {
        return Map.of("anyOf", List.of(stringArray(), Map.of("type", "null")));
    }

    private static Map<String, Object> nullableArray(Map<String, Object> itemSchema) {
        return Map.of("anyOf", List.of(Map.of("type", "array", "items", itemSchema), Map.of("type", "null")));
    }

    private static Map<String, Object> orderedMap(String k1, Object v1, String k2, Object v2) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put(k1, v1);
        map.put(k2, v2);
        return map;
    }
}
