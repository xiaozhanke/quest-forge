package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.enums.ActivityFilterCategory;
import com.xiaozhanke.questforge.enums.DashboardScope;
import com.xiaozhanke.questforge.enums.ImportJobStatus;
import com.xiaozhanke.questforge.enums.PaperSourceType;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.DashboardOverviewVO;
import com.xiaozhanke.questforge.model.vo.DashboardOverviewVO.Stats;
import com.xiaozhanke.questforge.model.vo.WorkspaceActivityVO;
import com.xiaozhanke.questforge.repository.PaperImportJobRepository;
import com.xiaozhanke.questforge.repository.PaperRepository;
import com.xiaozhanke.questforge.repository.QuestionGroupRepository;
import com.xiaozhanke.questforge.repository.QuestionRepository;
import com.xiaozhanke.questforge.security.user.AuthenticationHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 首页工作台聚合统计服务
 * <p>按当前用户角色自动决定数据范围：管理员与教研员覆盖全员（ALL），其余角色仅限本人（PERSONAL）。</p>
 *
 * @author xiaozhanke
 */
@Service
@RequiredArgsConstructor
public class DashboardService {

    private static final int RECENT_ACTIVITY_LIMIT = 5;
    private static final List<ImportJobStatus> IN_PROGRESS_STATUSES = List.of(
            ImportJobStatus.PENDING,
            ImportJobStatus.PARSING_MD,
            ImportJobStatus.AI_STRUCTURING
    );

    private final QuestionRepository questionRepository;
    private final QuestionGroupRepository questionGroupRepository;
    private final PaperRepository paperRepository;
    private final PaperImportJobRepository importJobRepository;
    private final WorkspaceActivityService activityService;
    private final AuthenticationHelper authenticationHelper;

    /**
     * 获取首页工作台聚合总览数据
     *
     * @return 工作台总览视图
     */
    @Transactional(readOnly = true)
    public DashboardOverviewVO getOverview() {
        String username = authenticationHelper.getCurrentUserName()
                .orElseThrow(() -> new IllegalStateException("用户未认证"));
        DashboardScope scope = authenticationHelper.isTeamOverviewViewer()
                ? DashboardScope.ALL
                : DashboardScope.PERSONAL;
        boolean teamView = scope == DashboardScope.ALL;
        LocalDateTime sevenDaysAgo = LocalDateTime.now().minusDays(7);

        Stats stats = buildStats(teamView, username, sevenDaysAgo);
        List<WorkspaceActivityVO> recentActivities = activityService.listRecent(scope, username, RECENT_ACTIVITY_LIMIT);

        return DashboardOverviewVO.builder()
                .scope(scope)
                .stats(stats)
                .recentActivities(recentActivities)
                .build();
    }

    /**
     * 分页查询工作台历史业务动态（支持按全部分类/试卷导入/自组试卷筛选）
     *
     * @param category 分类筛选
     * @param pageable 分页参数
     * @return 动态分页结果
     */
    @Transactional(readOnly = true)
    public PageResult<WorkspaceActivityVO> queryActivities(ActivityFilterCategory category, Pageable pageable) {
        return activityService.queryPageForCurrentUser(category, pageable);
    }

    private Stats buildStats(boolean teamView, String username, LocalDateTime sevenDaysAgo) {
        long questionTotal = teamView
                ? questionRepository.count()
                : questionRepository.countByCreateUser(username);
        long questionGroupTotal = teamView
                ? questionGroupRepository.count()
                : questionGroupRepository.countByCreateUser(username);
        long recentQuestionCount = teamView
                ? questionRepository.countByCreateTimeAfter(sevenDaysAgo)
                : questionRepository.countByCreateUserAndCreateTimeAfter(username, sevenDaysAgo);

        long paperTotal = teamView
                ? paperRepository.count()
                : paperRepository.countByCreateUser(username);
        long uploadedPaperTotal = teamView
                ? paperRepository.countBySourceType(PaperSourceType.UPLOAD)
                : paperRepository.countByCreateUserAndSourceType(username, PaperSourceType.UPLOAD);
        long composedPaperTotal = teamView
                ? paperRepository.countBySourceType(PaperSourceType.COMPOSED)
                : paperRepository.countByCreateUserAndSourceType(username, PaperSourceType.COMPOSED);
        long recentPaperCount = teamView
                ? paperRepository.countByCreateTimeAfter(sevenDaysAgo)
                : paperRepository.countByCreateUserAndCreateTimeAfter(username, sevenDaysAgo);

        long importJobTotal = teamView
                ? importJobRepository.count()
                : importJobRepository.countByCreateUser(username);
        long importInProgressCount = teamView
                ? importJobRepository.countByStatusIn(IN_PROGRESS_STATUSES)
                : importJobRepository.countByCreateUserAndStatusIn(username, IN_PROGRESS_STATUSES);
        long importPendingReviewCount = teamView
                ? importJobRepository.countByStatus(ImportJobStatus.MD_REVIEW)
                : importJobRepository.countByCreateUserAndStatus(username, ImportJobStatus.MD_REVIEW);
        long importFailedCount = teamView
                ? importJobRepository.countByStatus(ImportJobStatus.FAILED)
                : importJobRepository.countByCreateUserAndStatus(username, ImportJobStatus.FAILED);

        return Stats.builder()
                .questionTotal(questionTotal)
                .questionGroupTotal(questionGroupTotal)
                .recentQuestionCount(recentQuestionCount)
                .paperTotal(paperTotal)
                .uploadedPaperTotal(uploadedPaperTotal)
                .composedPaperTotal(composedPaperTotal)
                .recentPaperCount(recentPaperCount)
                .importJobTotal(importJobTotal)
                .importInProgressCount(importInProgressCount)
                .importPendingReviewCount(importPendingReviewCount)
                .importFailedCount(importFailedCount)
                .build();
    }

}
