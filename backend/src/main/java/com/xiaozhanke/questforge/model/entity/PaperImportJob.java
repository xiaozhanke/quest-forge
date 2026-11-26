package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.constant.enums.ImportFileType;
import com.xiaozhanke.questforge.constant.enums.ImportJobStatus;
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
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

/**
 * 试卷导入任务实体类
 * <p>承载从原文件上传、Doc Worker 转换 Markdown、试卷工坊校对到 AI 结构化入库的多阶段状态机。</p>
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Entity
@SQLDelete(sql = "UPDATE paper_import_job SET deleted = 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted = 0")
@Table(name = "paper_import_job", indexes = {
        @Index(name = "idx_import_job_status", columnList = "status"),
        @Index(name = "idx_import_job_source_file", columnList = "source_file_id"),
        @Index(name = "idx_import_job_paper", columnList = "generated_paper_id"),
        @Index(name = "idx_import_job_create_user", columnList = "create_user")
})
@Comment("试卷导入任务表")
public class PaperImportJob extends BaseEntity {

    @Comment("原文件记录 ID")
    @Column(nullable = false)
    private Long sourceFileId;

    @Comment("原文件类型 (PDF / DOCX)")
    @Column(nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    private ImportFileType fileType;

    @Comment("Doc Worker 异步任务 ID")
    @Column(length = 128)
    private String workerTaskId;

    @Comment("导入任务状态")
    @Column(nullable = false, length = 32)
    @Enumerated(EnumType.STRING)
    private ImportJobStatus status = ImportJobStatus.PENDING;

    @Comment("进度百分比 (0~100)")
    @Column(nullable = false)
    private Integer progress = 0;

    @Comment("失败错误信息")
    @Column(columnDefinition = "TEXT")
    private String errorMessage;

    @Comment("Doc Worker 转换并重写图片 URL 后的原始 Markdown")
    @Column(columnDefinition = "TEXT")
    private String rawMarkdown;

    @Comment("教师在试卷工坊校对保存后的 Markdown 定稿")
    @Column(columnDefinition = "TEXT")
    private String editedMarkdown;

    @Comment("结构化入库后生成的试卷 ID")
    private Long generatedPaperId;

}
