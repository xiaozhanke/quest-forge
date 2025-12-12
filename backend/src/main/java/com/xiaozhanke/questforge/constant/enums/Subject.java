package com.xiaozhanke.questforge.constant.enums;

import lombok.Getter;

/**
 * 学科枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum Subject {

    CHINESE("语文"),
    MATH("数学"),
    ENGLISH("英语"),
    PHYSICS("物理"),
    CHEMISTRY("化学"),
    BIOLOGY("生物"),
    HISTORY("历史"),
    GEOGRAPHY("地理"),
    POLITICS("政治"),
    SCIENCE("科学"),
    IT("信息技术");

    private final String description;

    Subject(String description) {
        this.description = description;
    }

}
