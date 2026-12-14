package com.xiaozhanke.questforge.enums;

import lombok.Getter;

/**
 * 通知与动态关联业务对象类型枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum WorkspaceBizType {

    IMPORT_JOB("导入任务"),
    PAPER("试卷"),
    QUESTION("母题"),
    QUESTION_GROUP("情境题组");

    private final String description;

    WorkspaceBizType(String description) {
        this.description = description;
    }

}
