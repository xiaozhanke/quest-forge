package com.xiaozhanke.questforge.model.vo;

import com.xiaozhanke.questforge.enums.DashboardScope;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 首页工作台聚合总览视图对象
 *
 * @author xiaozhanke
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "首页工作台总览")
public class DashboardOverviewVO {

    @Schema(description = "数据视角（管理员/教研员默认 ALL，其余角色默认 PERSONAL）")
    private DashboardScope scope;

    @Schema(description = "核心统计指标")
    private Stats stats;

    @Schema(description = "最近 5 条核心动态（活跃导入置顶，涵盖试卷导入与工坊自组试卷）")
    private List<WorkspaceActivityVO> recentActivities;

    /**
     * 核心统计指标
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "工作台核心统计指标")
    public static class Stats {

        @Schema(description = "母题总数")
        private long questionTotal;

        @Schema(description = "情境题组总数")
        private long questionGroupTotal;

        @Schema(description = "近 7 天新增母题数")
        private long recentQuestionCount;

        @Schema(description = "试卷总数")
        private long paperTotal;

        @Schema(description = "上传解析试卷数")
        private long uploadedPaperTotal;

        @Schema(description = "工坊自组试卷数")
        private long composedPaperTotal;

        @Schema(description = "近 7 天新增试卷数")
        private long recentPaperCount;

        @Schema(description = "导入任务总数")
        private long importJobTotal;

        @Schema(description = "进行中的导入任务数（PENDING / PARSING_MD / AI_STRUCTURING）")
        private long importInProgressCount;

        @Schema(description = "待人工校对的导入任务数（MD_REVIEW）")
        private long importPendingReviewCount;

        @Schema(description = "处理失败的导入任务数（FAILED）")
        private long importFailedCount;

    }

}
