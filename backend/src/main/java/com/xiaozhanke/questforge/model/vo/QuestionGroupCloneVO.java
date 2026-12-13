package com.xiaozhanke.questforge.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 情境大题克隆保存结果视图对象
 *
 * @author xiaozhanke
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "情境大题克隆结果")
public class QuestionGroupCloneVO {

    @Schema(description = "新克隆生成的情境大题详情（含全部递进子问）")
    private QuestionGroupVO group;

    @Schema(description = "旧子问 ID 到新子问 ID 的映射表，用于组卷画布无损迁移子问分值与移出状态")
    private Map<String, String> subQuestionIdMap;

}
