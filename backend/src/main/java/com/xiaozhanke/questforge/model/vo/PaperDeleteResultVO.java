package com.xiaozhanke.questforge.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 试卷删除结果视图对象
 *
 * @author xiaozhanke
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "试卷删除结果")
public class PaperDeleteResultVO {

    @Schema(description = "已删除的试卷数量")
    private int deletedPaperCount;

    @Schema(description = "同步软删除的独占关联小题数量")
    private int deletedQuestionCount;

    @Schema(description = "因被其他试卷引用而自动保留的小题数量")
    private int preservedSharedQuestionCount;

}
