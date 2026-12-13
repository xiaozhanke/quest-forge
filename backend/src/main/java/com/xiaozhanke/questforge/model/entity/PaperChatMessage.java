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
 * 试卷 AI 命题助手对话消息实体类
 * <p>完整持久化用户提问、模型正文、思考过程、自定义工具调用与服务端工具块、改题提案及 Token 统计，
 * 支撑多轮上下文精确回传与历史会话复现。</p>
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Entity
@SQLDelete(sql = "UPDATE paper_chat_message SET deleted = 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted = 0")
@Table(name = "paper_chat_message", indexes = {
        @Index(name = "idx_chat_msg_session_seq", columnList = "session_id, seq_no"),
        @Index(name = "idx_chat_msg_session_role", columnList = "session_id, role")
})
@Comment("试卷对话消息表")
public class PaperChatMessage extends BaseEntity {

    @Comment("所属会话 ID")
    @Column(name = "session_id", nullable = false)
    private Long sessionId;

    @Comment("会话内严格递增序号")
    @Column(name = "seq_no", nullable = false)
    private Integer seqNo;

    @Comment("消息角色 (user / assistant / tool)")
    @Column(nullable = false, length = 16)
    private String role;

    @Comment("消息正文 (Markdown)")
    @Column(columnDefinition = "TEXT")
    private String content;

    @Comment("DeepSeek 思考过程原文（多轮工具回传必需）")
    @Column(name = "reasoning_content", columnDefinition = "TEXT")
    private String reasoningContent;

    @Comment("role=tool 时关联的工具调用 ID")
    @Column(name = "tool_call_id", length = 128)
    private String toolCallId;

    @Comment("role=tool 时对应的工具名称")
    @Column(name = "tool_name", length = 64)
    private String toolName;

    @Comment("assistant 返回的自定义 tool_calls 原文 (JSONB)")
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "tool_calls_json", columnDefinition = "jsonb")
    private String toolCallsJson;

    @Comment("DeepSeek 服务端工具块与引用来源 (JSONB)")
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "server_tool_blocks_json", columnDefinition = "jsonb")
    private String serverToolBlocksJson;

    @Comment("本条回复产出的改题/加题提案列表 (JSONB)")
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "proposals_json", columnDefinition = "jsonb")
    private String proposalsJson;

    @Comment("本条用户消息引用的附件 ID 列表 (JSONB)")
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "attachment_ids_json", columnDefinition = "jsonb")
    private String attachmentIdsJson;

    @Comment("用户本轮聚焦的题位元数据 (JSONB)")
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "focus_context_json", columnDefinition = "jsonb")
    private String focusContextJson;

    @Comment("本轮自动注入的试卷增量 Diff 文本（供多轮历史复现，前端默认不展示）")
    @Column(name = "context_delta_text", columnDefinition = "TEXT")
    private String contextDeltaText;

    @Comment("Token 用量与缓存命中统计 (JSONB)")
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "usage_json", columnDefinition = "jsonb")
    private String usageJson;

}
