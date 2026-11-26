-- Quest Forge 初始化种子数据（兼容 PostgreSQL 16+ 与 H2 PostgreSQL 模式）

-- 1. 上海市及下属 16 个区
INSERT INTO region (id, name, code, parent_id, level, sort) VALUES (1, '上海市', '310000', NULL, 1, 1);
INSERT INTO region (id, name, code, parent_id, level, sort) VALUES (2, '黄浦区', '310101', 1, 2, 1);
INSERT INTO region (id, name, code, parent_id, level, sort) VALUES (3, '徐汇区', '310104', 1, 2, 2);
INSERT INTO region (id, name, code, parent_id, level, sort) VALUES (4, '长宁区', '310105', 1, 2, 3);
INSERT INTO region (id, name, code, parent_id, level, sort) VALUES (5, '静安区', '310106', 1, 2, 4);
INSERT INTO region (id, name, code, parent_id, level, sort) VALUES (6, '普陀区', '310107', 1, 2, 5);
INSERT INTO region (id, name, code, parent_id, level, sort) VALUES (7, '虹口区', '310109', 1, 2, 6);
INSERT INTO region (id, name, code, parent_id, level, sort) VALUES (8, '杨浦区', '310110', 1, 2, 7);
INSERT INTO region (id, name, code, parent_id, level, sort) VALUES (9, '闵行区', '310112', 1, 2, 8);
INSERT INTO region (id, name, code, parent_id, level, sort) VALUES (10, '宝山区', '310113', 1, 2, 9);
INSERT INTO region (id, name, code, parent_id, level, sort) VALUES (11, '嘉定区', '310114', 1, 2, 10);
INSERT INTO region (id, name, code, parent_id, level, sort) VALUES (12, '浦东新区', '310115', 1, 2, 11);
INSERT INTO region (id, name, code, parent_id, level, sort) VALUES (13, '金山区', '310116', 1, 2, 12);
INSERT INTO region (id, name, code, parent_id, level, sort) VALUES (14, '松江区', '310117', 1, 2, 13);
INSERT INTO region (id, name, code, parent_id, level, sort) VALUES (15, '青浦区', '310118', 1, 2, 14);
INSERT INTO region (id, name, code, parent_id, level, sort) VALUES (16, '奉贤区', '310120', 1, 2, 15);
INSERT INTO region (id, name, code, parent_id, level, sort) VALUES (17, '崇明区', '310151', 1, 2, 16);

-- 2. 默认管理员账号
INSERT INTO platform_user (id, create_time, create_user, deleted, update_time, update_user, version, avatar, email, nickname, password, phone, username, description, last_login_time, failed_login_attempts, lock_expire_time, status)
VALUES (1, '2025-11-19 13:54:39.674572', 'system', 0, '2025-11-23 20:55:03.203267', 'system', 33, NULL, NULL, '系统管理员', '{bcrypt}$2a$10$/n6aSCkqAsF3T82jT4RxiujmR8Ft7TBHwk4n/T6GWTAvGgKoDl7q.', NULL, 'admin', NULL, '2025-11-23 20:18:53.458416', 1, NULL, 'ENABLED');


-- 3. 平台权限字典
INSERT INTO platform_permission (id, create_time, create_user, deleted, update_time, update_user, version, code, description, name)
VALUES (1, '2025-11-22 17:54:40.480426', 'system', 0, '2025-11-22 17:54:40.480426', 'system', 0, 'question:upload', '允许上传并解析新试题', '试题上传');

INSERT INTO platform_permission (id, create_time, create_user, deleted, update_time, update_user, version, code, description, name)
VALUES (2, '2025-11-22 17:54:40.496061', 'system', 0, '2025-11-22 17:54:40.496061', 'system', 0, 'bank:public:access', '查看全校共享的试题资源', '公共题库访问');

INSERT INTO platform_permission (id, create_time, create_user, deleted, update_time, update_user, version, code, description, name)
VALUES (3, '2025-11-22 17:54:40.497995', 'system', 0, '2025-11-22 17:54:40.497995', 'system', 0, 'bank:personal:manage', '增删改查个人的试题', '个人题库管理');

INSERT INTO platform_permission (id, create_time, create_user, deleted, update_time, update_user, version, code, description, name)
VALUES (4, '2025-11-22 17:54:40.499694', 'system', 0, '2025-11-22 17:54:40.499694', 'system', 0, 'paper:generate', '使用画布功能生成试卷', '智能组卷');

INSERT INTO platform_permission (id, create_time, create_user, deleted, update_time, update_user, version, code, description, name)
VALUES (5, '2025-11-22 17:54:40.501318', 'system', 0, '2025-11-22 17:54:40.501318', 'system', 0, 'data:analysis', '查看全校考点分布与趋势', '数据分析');

INSERT INTO platform_permission (id, create_time, create_user, deleted, update_time, update_user, version, code, description, name)
VALUES (6, '2025-11-22 17:54:40.503178', 'system', 0, '2025-11-22 17:54:40.503178', 'system', 0, 'user:manage', '添加用户及修改权限', '用户管理');

-- 4. 用户角色关联
INSERT INTO platform_user_role (user_id, role) VALUES (1, 'ADMIN');

-- 5. 默认角色权限关联（管理员全量权限，教研员/教师常用业务权限）
INSERT INTO platform_role_permission (id, create_time, create_user, deleted, update_time, update_user, version, role, permission_id)
VALUES (1, '2025-11-22 17:55:00.000000', 'system', 0, '2025-11-22 17:55:00.000000', 'system', 0, 'ADMIN', 1);
INSERT INTO platform_role_permission (id, create_time, create_user, deleted, update_time, update_user, version, role, permission_id)
VALUES (2, '2025-11-22 17:55:00.000000', 'system', 0, '2025-11-22 17:55:00.000000', 'system', 0, 'ADMIN', 2);
INSERT INTO platform_role_permission (id, create_time, create_user, deleted, update_time, update_user, version, role, permission_id)
VALUES (3, '2025-11-22 17:55:00.000000', 'system', 0, '2025-11-22 17:55:00.000000', 'system', 0, 'ADMIN', 3);
INSERT INTO platform_role_permission (id, create_time, create_user, deleted, update_time, update_user, version, role, permission_id)
VALUES (4, '2025-11-22 17:55:00.000000', 'system', 0, '2025-11-22 17:55:00.000000', 'system', 0, 'ADMIN', 4);
INSERT INTO platform_role_permission (id, create_time, create_user, deleted, update_time, update_user, version, role, permission_id)
VALUES (5, '2025-11-22 17:55:00.000000', 'system', 0, '2025-11-22 17:55:00.000000', 'system', 0, 'ADMIN', 5);
INSERT INTO platform_role_permission (id, create_time, create_user, deleted, update_time, update_user, version, role, permission_id)
VALUES (6, '2025-11-22 17:55:00.000000', 'system', 0, '2025-11-22 17:55:00.000000', 'system', 0, 'ADMIN', 6);
INSERT INTO platform_role_permission (id, create_time, create_user, deleted, update_time, update_user, version, role, permission_id)
VALUES (7, '2025-11-22 17:55:00.000000', 'system', 0, '2025-11-22 17:55:00.000000', 'system', 0, 'RESEARCHER', 1);
INSERT INTO platform_role_permission (id, create_time, create_user, deleted, update_time, update_user, version, role, permission_id)
VALUES (8, '2025-11-22 17:55:00.000000', 'system', 0, '2025-11-22 17:55:00.000000', 'system', 0, 'RESEARCHER', 2);
INSERT INTO platform_role_permission (id, create_time, create_user, deleted, update_time, update_user, version, role, permission_id)
VALUES (9, '2025-11-22 17:55:00.000000', 'system', 0, '2025-11-22 17:55:00.000000', 'system', 0, 'RESEARCHER', 3);
INSERT INTO platform_role_permission (id, create_time, create_user, deleted, update_time, update_user, version, role, permission_id)
VALUES (10, '2025-11-22 17:55:00.000000', 'system', 0, '2025-11-22 17:55:00.000000', 'system', 0, 'RESEARCHER', 4);
INSERT INTO platform_role_permission (id, create_time, create_user, deleted, update_time, update_user, version, role, permission_id)
VALUES (11, '2025-11-22 17:55:00.000000', 'system', 0, '2025-11-22 17:55:00.000000', 'system', 0, 'RESEARCHER', 5);
INSERT INTO platform_role_permission (id, create_time, create_user, deleted, update_time, update_user, version, role, permission_id)
VALUES (12, '2025-11-22 17:55:00.000000', 'system', 0, '2025-11-22 17:55:00.000000', 'system', 0, 'TEACHER', 1);
INSERT INTO platform_role_permission (id, create_time, create_user, deleted, update_time, update_user, version, role, permission_id)
VALUES (13, '2025-11-22 17:55:00.000000', 'system', 0, '2025-11-22 17:55:00.000000', 'system', 0, 'TEACHER', 2);
INSERT INTO platform_role_permission (id, create_time, create_user, deleted, update_time, update_user, version, role, permission_id)
VALUES (14, '2025-11-22 17:55:00.000000', 'system', 0, '2025-11-22 17:55:00.000000', 'system', 0, 'TEACHER', 3);
INSERT INTO platform_role_permission (id, create_time, create_user, deleted, update_time, update_user, version, role, permission_id)
VALUES (15, '2025-11-22 17:55:00.000000', 'system', 0, '2025-11-22 17:55:00.000000', 'system', 0, 'TEACHER', 4);
