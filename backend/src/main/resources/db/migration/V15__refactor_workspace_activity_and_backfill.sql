-- Quest Forge 工作台动态表升级：支持单任务原地演进、活跃置顶排序与历史数据回填

-- 1. 增加业务排序时间 event_time 与置顶优先级 priority_rank（0=活跃导入置顶，1=普通动态）
ALTER TABLE workspace_activity
    ADD COLUMN event_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ADD COLUMN priority_rank INTEGER NOT NULL DEFAULT 1;

CREATE INDEX idx_activity_biz_del
    ON workspace_activity (biz_type, biz_id, deleted);
CREATE INDEX idx_activity_actor_rank_time
    ON workspace_activity (actor_username, deleted, priority_rank ASC, event_time DESC);
CREATE INDEX idx_activity_rank_time
    ON workspace_activity (deleted, priority_rank ASC, event_time DESC);

-- 2. 清理历史未归并/非白名单动态，随后按现存主表精准重建历史记录
DELETE FROM workspace_activity;

-- 3. 一次性回填历史试卷导入任务（每份任务 1 条，按当前状态落盘最新快照）
INSERT INTO workspace_activity (
    create_user,
    create_time,
    update_user,
    update_time,
    version,
    deleted,
    actor_username,
    activity_type,
    title,
    description,
    biz_type,
    biz_id,
    metadata_json,
    event_time,
    priority_rank
)
SELECT
    j.create_user,
    j.create_time,
    j.update_user,
    j.update_time,
    0,
    0,
    j.create_user,
    CASE j.status
        WHEN 'MD_REVIEW' THEN 'IMPORT_MD_READY'
        WHEN 'COMPLETED' THEN 'IMPORT_COMPLETED'
        WHEN 'FAILED' THEN 'IMPORT_FAILED'
        ELSE 'IMPORT_IN_PROGRESS'
    END,
    CASE j.status
        WHEN 'MD_REVIEW' THEN '待人工校对'
        WHEN 'COMPLETED' THEN 'AI 拆题完成'
        WHEN 'FAILED' THEN '试卷导入失败'
        WHEN 'AI_STRUCTURING' THEN 'AI 拆题中'
        ELSE '试卷解析中'
    END,
    CASE j.status
        WHEN 'COMPLETED' THEN COALESCE(NULLIF(p.title, ''), COALESCE(f.original_name, '导入任务 #' || j.id))
        ELSE COALESCE(f.original_name, '导入任务 #' || j.id)
    END,
    'IMPORT_JOB',
    j.id,
    jsonb_strip_nulls(
        jsonb_build_object(
            'jobId', j.id::text,
            'fileName', f.original_name,
            'fileType', j.file_type,
            'paperId', CASE WHEN j.generated_paper_id IS NOT NULL THEN j.generated_paper_id::text ELSE NULL END,
            'paperTitle', p.title,
            'errorMessage', j.error_message
        )
    ),
    j.update_time,
    CASE
        WHEN j.status IN ('PENDING', 'PARSING_MD', 'MD_REVIEW', 'AI_STRUCTURING') THEN 0
        ELSE 1
    END
FROM paper_import_job j
LEFT JOIN file_record f ON f.id = j.source_file_id AND f.deleted = 0
LEFT JOIN paper p ON p.id = j.generated_paper_id AND p.deleted = 0
WHERE j.deleted = 0;

-- 4. 一次性回填历史工坊自组试卷（仅 source_type = 'COMPOSED'，按 create_time 排序）
INSERT INTO workspace_activity (
    create_user,
    create_time,
    update_user,
    update_time,
    version,
    deleted,
    actor_username,
    activity_type,
    title,
    description,
    biz_type,
    biz_id,
    metadata_json,
    event_time,
    priority_rank
)
SELECT
    p.create_user,
    p.create_time,
    p.update_user,
    p.update_time,
    0,
    0,
    p.create_user,
    'PAPER_CREATED',
    '新建组卷',
    p.title,
    'PAPER',
    p.id,
    jsonb_strip_nulls(
        jsonb_build_object(
            'paperId', p.id::text,
            'paperTitle', p.title,
            'subject', p.subject
        )
    ),
    p.create_time,
    1
FROM paper p
WHERE p.deleted = 0
  AND p.source_type = 'COMPOSED';
