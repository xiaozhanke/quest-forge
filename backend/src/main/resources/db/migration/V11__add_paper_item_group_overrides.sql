-- 为试卷编排项表新增本卷级情境题组标题与开篇共享材料覆写字段，支持改材料时不重复复制原大题与未改子问
ALTER TABLE paper_item
    ADD COLUMN IF NOT EXISTS override_title VARCHAR(255),
    ADD COLUMN IF NOT EXISTS override_shared_material TEXT;

COMMENT ON COLUMN paper_item.override_title IS '本卷覆写的情境题组标题（可选，不修改题库原大题）';
COMMENT ON COLUMN paper_item.override_shared_material IS '本卷覆写的情境题组开篇共享背景材料（可选，不修改题库原大题）';
