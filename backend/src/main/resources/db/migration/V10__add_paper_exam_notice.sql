-- 为试卷表新增可选的卷首“考生注意 / 考试说明”字段（为空时前端预览与 Word 导出均不渲染）
ALTER TABLE paper
    ADD COLUMN IF NOT EXISTS exam_notice TEXT;

COMMENT ON COLUMN paper.exam_notice IS '考生注意 / 考试说明（可选，多行文本）';
