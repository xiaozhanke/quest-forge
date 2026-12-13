package com.xiaozhanke.questforge.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 情境题组子题按卷微调配置
 *
 * @author xiaozhanke
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "情境题组子题分值微调、显隐与本卷写时替换配置")
public class SubItemOverrideDTO {

    /**
     * 本卷覆盖后的子题分值
     */
    @Schema(description = "覆盖分值")
    private BigDecimal score;

    /**
     * 是否在本卷中隐藏该子题
     */
    @Schema(description = "是否隐藏该子题")
    private Boolean hidden = Boolean.FALSE;

    /**
     * 本卷写时复制替换后的新子题 ID（仅替换该槽位，不复制未修改的其他子问）
     */
    @Schema(description = "本卷替换后的新子题 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long replacementQuestionId;

    /**
     * 仅含分值与显隐配置的便捷构造器
     */
    public SubItemOverrideDTO(BigDecimal score, Boolean hidden) {
        this.score = score;
        this.hidden = hidden;
    }

    /**
     * 按槽位解析子题微调配置（若当前子题经写时替换，优先按原槽位子题 ID 查找）
     *
     * @param overrides             子问微调映射
     * @param originalSubQuestionId 原槽位子题 ID（未替换时为 null）
     * @param currentSubId          当前展示的子题 ID
     * @return 对应的微调配置，未配置时返回 null
     */
    public static SubItemOverrideDTO resolveFor(Map<String, SubItemOverrideDTO> overrides,
                                                Long originalSubQuestionId,
                                                Long currentSubId) {
        if (overrides == null || overrides.isEmpty()) {
            return null;
        }
        if (originalSubQuestionId != null) {
            SubItemOverrideDTO byOrig = overrides.get(String.valueOf(originalSubQuestionId));
            if (byOrig != null) {
                return byOrig;
            }
        }
        return currentSubId != null ? overrides.get(String.valueOf(currentSubId)) : null;
    }

}
