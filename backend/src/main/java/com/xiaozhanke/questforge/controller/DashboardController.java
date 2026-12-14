package com.xiaozhanke.questforge.controller;

import com.xiaozhanke.questforge.enums.ActivityFilterCategory;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.DashboardOverviewVO;
import com.xiaozhanke.questforge.model.vo.WorkspaceActivityVO;
import com.xiaozhanke.questforge.service.DashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 首页工作台统计与动态接口控制器
 *
 * @author xiaozhanke
 */
@Tag(name = "首页工作台")
@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    /**
     * 获取首页工作台聚合总览数据（管理员/教研员自动返回全员范围，其余角色返回个人范围）
     *
     * @return 工作台总览视图
     */
    @Operation(summary = "获取首页工作台总览", description = "一次聚合返回核心统计与最新 5 条核心动态")
    @GetMapping("/overview")
    public DashboardOverviewVO getOverview() {
        return dashboardService.getOverview();
    }

    /**
     * 分页查询工作台历史业务动态（支持按全部/试卷导入/自组试卷筛选）
     *
     * @param category 分类筛选（ALL / IMPORT / COMPOSED）
     * @param pageable 分页参数
     * @return 动态分页结果
     */
    @Operation(summary = "分页查询工作台历史动态")
    @GetMapping("/activities")
    public PageResult<WorkspaceActivityVO> listActivities(
            @RequestParam(defaultValue = "ALL") ActivityFilterCategory category,
            @PageableDefault(size = 20) Pageable pageable) {
        return dashboardService.queryActivities(category, pageable);
    }

}
