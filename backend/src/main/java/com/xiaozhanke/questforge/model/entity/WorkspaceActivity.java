package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.enums.WorkspaceActivityType;
import com.xiaozhanke.questforge.enums.WorkspaceBizType;
import com.xiaozhanke.questforge.model.base.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.Comment;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/**
 * 工作台业务动态实体类
 * <p>收录试卷导入任务（按任务 ID 原地演进为单条记录）与工坊自组试卷新建动态，支持活跃导入置顶排序与删除联动。</p>
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Entity
@SQLDelete(sql = "UPDATE workspace_activity SET deleted = 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted = 0")
@Table(name = "workspace_activity", indexes = {
        @Index(name = "idx_activity_actor_del_time", columnList = "actor_username, deleted, create_time"),
        @Index(name = "idx_activity_del_time", columnList = "deleted, create_time"),
        @Index(name = "idx_activity_biz_del", columnList = "biz_type, biz_id, deleted"),
        @Index(name = "idx_activity_actor_rank_time",
                columnList = "actor_username, deleted, priority_rank, event_time"),
        @Index(name = "idx_activity_rank_time", columnList = "deleted, priority_rank, event_time")
})
@Comment("工作台业务动态表")
public class WorkspaceActivity extends BaseEntity {

    /**
     * 置顶优先级：活跃导入（进行中 / 待校对）
     */
    public static final int PRIORITY_PINNED = 0;

    /**
     * 置顶优先级：普通动态（已完成导入、失败导入、自组试卷）
     */
    public static final int PRIORITY_NORMAL = 1;

    @Comment("操作人用户名")
    @Column(name = "actor_username", nullable = false, length = 64)
    private String actorUsername;

    @Comment("动态类型")
    @Column(name = "activity_type", nullable = false, length = 64)
    @Enumerated(EnumType.STRING)
    private WorkspaceActivityType activityType;

    @Comment("动态标题")
    @Column(nullable = false, length = 160)
    private String title;

    @Comment("动态详细描述")
    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Comment("关联业务对象类型")
    @Column(name = "biz_type", length = 32)
    @Enumerated(EnumType.STRING)
    private WorkspaceBizType bizType;

    @Comment("关联业务对象 ID")
    @Column(name = "biz_id")
    private Long bizId;

    @Comment("扩展上下文元数据 (JSONB)")
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata_json", nullable = false, columnDefinition = "jsonb")
    private String metadataJson = "{}";

    @Comment("业务排序时间（导入任务为最新状态更新时间，自组试卷为创建时间）")
    @Column(name = "event_time", nullable = false)
    private LocalDateTime eventTime = LocalDateTime.now();

    @Comment("排序优先级（0=进行中/待校对导入置顶，1=普通动态）")
    @Column(name = "priority_rank", nullable = false)
    private Integer priorityRank = PRIORITY_NORMAL;

}
