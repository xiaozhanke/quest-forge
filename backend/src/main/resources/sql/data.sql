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
