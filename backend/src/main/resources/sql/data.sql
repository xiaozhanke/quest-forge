-- 初始化地区数据：上海市及其16个区
-- 使用 MERGE INTO 语法确保数据不会重复插入

-- 上海市（顶级节点）
MERGE INTO region (id, name, code, parent_id, level, sort)
    KEY (code)
    VALUES (1, '上海市', '310000', NULL, 1, 1);

-- 上海市下属16个区
MERGE INTO region (id, name, code, parent_id, level, sort)
    KEY (code)
    VALUES (2, '黄浦区', '310101', 1, 2, 1);

MERGE INTO region (id, name, code, parent_id, level, sort)
    KEY (code)
    VALUES (3, '徐汇区', '310104', 1, 2, 2);

MERGE INTO region (id, name, code, parent_id, level, sort)
    KEY (code)
    VALUES (4, '长宁区', '310105', 1, 2, 3);

MERGE INTO region (id, name, code, parent_id, level, sort)
    KEY (code)
    VALUES (5, '静安区', '310106', 1, 2, 4);

MERGE INTO region (id, name, code, parent_id, level, sort)
    KEY (code)
    VALUES (6, '普陀区', '310107', 1, 2, 5);

MERGE INTO region (id, name, code, parent_id, level, sort)
    KEY (code)
    VALUES (7, '虹口区', '310109', 1, 2, 6);

MERGE INTO region (id, name, code, parent_id, level, sort)
    KEY (code)
    VALUES (8, '杨浦区', '310110', 1, 2, 7);

MERGE INTO region (id, name, code, parent_id, level, sort)
    KEY (code)
    VALUES (9, '闵行区', '310112', 1, 2, 8);

MERGE INTO region (id, name, code, parent_id, level, sort)
    KEY (code)
    VALUES (10, '宝山区', '310113', 1, 2, 9);

MERGE INTO region (id, name, code, parent_id, level, sort)
    KEY (code)
    VALUES (11, '嘉定区', '310114', 1, 2, 10);

MERGE INTO region (id, name, code, parent_id, level, sort)
    KEY (code)
    VALUES (12, '浦东新区', '310115', 1, 2, 11);

MERGE INTO region (id, name, code, parent_id, level, sort)
    KEY (code)
    VALUES (13, '金山区', '310116', 1, 2, 12);

MERGE INTO region (id, name, code, parent_id, level, sort)
    KEY (code)
    VALUES (14, '松江区', '310117', 1, 2, 13);

MERGE INTO region (id, name, code, parent_id, level, sort)
    KEY (code)
    VALUES (15, '青浦区', '310118', 1, 2, 14);

MERGE INTO region (id, name, code, parent_id, level, sort)
    KEY (code)
    VALUES (16, '奉贤区', '310120', 1, 2, 15);

MERGE INTO region (id, name, code, parent_id, level, sort)
    KEY (code)
    VALUES (17, '崇明区', '310151', 1, 2, 16);

INSERT INTO PLATFORM_USER (ID,CREATE_TIME,CREATE_USER,DELETED,UPDATE_TIME,UPDATE_USER,VERSION,AVATAR,EMAIL,NICKNAME,PASSWORD,PHONE,USERNAME,DESCRIPTION,LAST_LOGIN_TIME,FAILED_LOGIN_ATTEMPTS,LOCK_EXPIRE_TIME,STATUS) VALUES (1,'2025-11-19 13:54:39.674572','system',0,'2025-11-23 20:55:03.203267','system',33,NULL,NULL,'系统管理员','{bcrypt}$2a$10$/n6aSCkqAsF3T82jT4RxiujmR8Ft7TBHwk4n/T6GWTAvGgKoDl7q.',NULL,'admin',NULL,'2025-11-23 20:18:53.458416',1,NULL,'ENABLED');


INSERT INTO PLATFORM_PERMISSION (ID,CREATE_TIME,CREATE_USER,DELETED,UPDATE_TIME,UPDATE_USER,VERSION,CODE,DESCRIPTION,NAME) VALUES (1,'2025-11-22 17:54:40.480426','system',0,'2025-11-22 17:54:40.480426','system',0,'question:upload','允许上传并解析新试题','试题上传');
INSERT INTO PLATFORM_PERMISSION (ID,CREATE_TIME,CREATE_USER,DELETED,UPDATE_TIME,UPDATE_USER,VERSION,CODE,DESCRIPTION,NAME) VALUES (2,'2025-11-22 17:54:40.496061','system',0,'2025-11-22 17:54:40.496061','system',0,'bank:public:access','查看全校共享的试题资源','公共题库访问');
INSERT INTO PLATFORM_PERMISSION (ID,CREATE_TIME,CREATE_USER,DELETED,UPDATE_TIME,UPDATE_USER,VERSION,CODE,DESCRIPTION,NAME) VALUES (3,'2025-11-22 17:54:40.497995','system',0,'2025-11-22 17:54:40.497995','system',0,'bank:personal:manage','增删改查个人的试题','个人题库管理');
INSERT INTO PLATFORM_PERMISSION (ID,CREATE_TIME,CREATE_USER,DELETED,UPDATE_TIME,UPDATE_USER,VERSION,CODE,DESCRIPTION,NAME) VALUES (4,'2025-11-22 17:54:40.499694','system',0,'2025-11-22 17:54:40.499694','system',0,'paper:generate','使用画布功能生成试卷','智能组卷');
INSERT INTO PLATFORM_PERMISSION (ID,CREATE_TIME,CREATE_USER,DELETED,UPDATE_TIME,UPDATE_USER,VERSION,CODE,DESCRIPTION,NAME) VALUES (5,'2025-11-22 17:54:40.501318','system',0,'2025-11-22 17:54:40.501318','system',0,'data:analysis','查看全校考点分布与趋势','数据分析');
INSERT INTO PLATFORM_PERMISSION (ID,CREATE_TIME,CREATE_USER,DELETED,UPDATE_TIME,UPDATE_USER,VERSION,CODE,DESCRIPTION,NAME) VALUES (6,'2025-11-22 17:54:40.503178','system',0,'2025-11-22 17:54:40.503178','system',0,'user:manage','添加用户及修改权限','用户管理');

INSERT INTO PLATFORM_USER_ROLE (USER_ID,"ROLE") VALUES (1,'ADMIN');


