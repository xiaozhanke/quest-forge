-- 将原考试规格中的合格性考试/等级性考试并入试卷类型，并清理冗余 exam_spec 字段；
-- 同时将历史上传导入且仍处于待审核状态的试卷统一归档为已发布状态。

UPDATE paper
SET paper_type = exam_spec
WHERE paper_type IS NULL
  AND exam_spec IN ('QUALIFYING_EXAM', 'GRADING_EXAM');

ALTER TABLE paper
    DROP COLUMN IF EXISTS exam_spec;

UPDATE paper
SET status = 'PUBLISHED'
WHERE source_type = 'UPLOAD'
  AND status = 'PENDING_REVIEW';
