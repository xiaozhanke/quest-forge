package com.xiaozhanke.questforge.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 试题或情境大题跨试卷引用情况视图对象
 * <p>用于组卷页在线编辑时判断是否被其他试卷（尤其是历史上传原卷）共享引用，
 * 以便智能分流“原地勘误”与“另存为新题并替换本卷”。</p>
 *
 * @author xiaozhanke
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "试题跨试卷引用统计")
public class QuestionUsageVO {

    @Schema(description = "除当前试卷外，引用该试题或所属大题的其他活跃试卷数量")
    private long otherPaperCount;

    @Schema(description = "是否被历史上传原卷（UPLOAD）引用")
    private boolean referencedByUploadPaper;

}
