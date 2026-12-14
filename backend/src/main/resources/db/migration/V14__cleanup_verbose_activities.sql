-- 清理不再记录的琐碎工作台动态类型（导出、克隆）
DELETE FROM workspace_activity
WHERE activity_type IN ('PAPER_EXPORTED', 'PAPER_CLONED', 'QUESTION_GROUP_CLONED');
