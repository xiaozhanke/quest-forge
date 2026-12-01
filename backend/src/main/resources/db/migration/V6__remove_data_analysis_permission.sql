-- 移除尚未实现的“数据分析”功能权限及其角色关联
DELETE FROM platform_role_permission
WHERE permission_id IN (
    SELECT id FROM platform_permission WHERE code = 'data:analysis'
);

DELETE FROM platform_permission
WHERE code = 'data:analysis';
