-- 当前面向教研员自建自用，导入解析与手动录入的题目默认免审直接入库（APPROVED），
-- 保留 status 字段及后端审核流转能力以兼容后续多人三审三校扩展。

ALTER TABLE question_group
    ALTER COLUMN status SET DEFAULT 'APPROVED';

ALTER TABLE question
    ALTER COLUMN status SET DEFAULT 'APPROVED';

UPDATE question_group
SET status = 'APPROVED'
WHERE deleted = 0
  AND status IN ('DRAFT', 'PENDING_REVIEW');

UPDATE question
SET status = 'APPROVED'
WHERE deleted = 0
  AND status IN ('DRAFT', 'PENDING_REVIEW');
