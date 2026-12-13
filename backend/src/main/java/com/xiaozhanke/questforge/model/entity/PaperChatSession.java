package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.model.base.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

/**
 * 试卷 AI 命题助手对话会话实体类
 * <p>保存会话归属、默认模型与开关配置，以及用于提升 KV Cache 命中率的冻结整卷基线快照。</p>
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Entity
@SQLDelete(sql = "UPDATE paper_chat_session SET deleted = 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted = 0")
@Table(name = "paper_chat_session", indexes = {
        @Index(name = "idx_chat_session_paper_owner_del", columnList = "paper_id, owner_username, deleted"),
        @Index(name = "idx_chat_session_update_time", columnList = "update_time")
})
@Comment("试卷对话会话表")
public class PaperChatSession extends BaseEntity {

    @Comment("关联试卷 ID")
    @Column(name = "paper_id", nullable = false)
    private Long paperId;

    @Comment("会话归属教师用户名（与用户 API Key 强绑定隔离）")
    @Column(name = "owner_username", nullable = false, length = 64)
    private String ownerUsername;

    @Comment("会话标题（初始为新对话，首轮由 DeepSeek 自动回填）")
    @Column(nullable = false, length = 120)
    private String title = "新对话";

    @Comment("对话模型名称（固定默认 deepseek-flash）")
    @Column(nullable = false, length = 64)
    private String model = "deepseek-flash";

    @Comment("是否开启深度思考")
    @Column(name = "thinking_enabled", nullable = false)
    private Boolean thinkingEnabled = Boolean.TRUE;

    @Comment("是否开启联网搜索与读链接")
    @Column(name = "web_search_enabled", nullable = false)
    private Boolean webSearchEnabled = Boolean.TRUE;

    @Comment("会话创建时冻结的整卷基线上下文（保障 KV Cache 前缀命中）")
    @Column(name = "baseline_snapshot_text", nullable = false, columnDefinition = "TEXT")
    private String baselineSnapshotText;

    @Comment("上次对话已同步的题目内容哈希映射（JSONB）")
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "synced_item_hashes_json", nullable = false, columnDefinition = "jsonb")
    private String syncedItemHashesJson = "{}";

}
