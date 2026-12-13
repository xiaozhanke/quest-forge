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
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

/**
 * 试卷 AI 命题助手参考文件附件实体类
 * <p>记录经由 DeepSeek Files API 同步解析后返回的 {@code file_id}，
 * 并通过 {@code owner_username} 与上传者的 API Key 严格隔离。</p>
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Entity
@SQLDelete(sql = "UPDATE paper_chat_attachment SET deleted = 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted = 0")
@Table(name = "paper_chat_attachment", indexes = {
        @Index(name = "idx_chat_attach_paper_owner", columnList = "paper_id, owner_username"),
        @Index(name = "idx_chat_attach_ds_file_id", columnList = "deepseek_file_id")
})
@Comment("试卷对话参考文件附件表")
public class PaperChatAttachment extends BaseEntity {

    @Comment("关联试卷 ID")
    @Column(name = "paper_id", nullable = false)
    private Long paperId;

    @Comment("上传人用户名（与 DeepSeek API Key 归属一致）")
    @Column(name = "owner_username", nullable = false, length = 64)
    private String ownerUsername;

    @Comment("原始文件名")
    @Column(name = "original_filename", nullable = false, length = 255)
    private String originalFilename;

    @Comment("文件 MIME 类型")
    @Column(name = "content_type", nullable = false, length = 128)
    private String contentType;

    @Comment("文件大小（字节）")
    @Column(name = "file_size", nullable = false)
    private Long fileSize;

    @Comment("DeepSeek Files API 解析用途 (text_recognition / rich_layout_recognition)")
    @Column(name = "parse_purpose", nullable = false, length = 32)
    private String parsePurpose;

    @Comment("DeepSeek Files API 返回的 file_id")
    @Column(name = "deepseek_file_id", nullable = false, length = 128)
    private String deepseekFileId;

}
