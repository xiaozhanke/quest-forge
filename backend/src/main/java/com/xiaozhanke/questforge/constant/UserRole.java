package com.xiaozhanke.questforge.constant;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Getter;

/**
 * 用户角色枚举
 *
 * @author xiaozhanke
 */
@Getter
@JsonFormat(shape = JsonFormat.Shape.OBJECT)
public enum UserRole {

    /**
     * 管理员
     */
    ADMIN("ADMIN", "管理员"),
    /**
     * 教研员
     */
    RESEARCHER("RESEARCHER", "教研员"),
    /**
     * 教师
     */
    TEACHER("TEACHER", "教师"),
    /**
     * 学生
     */
    STUDENT("STUDENT", "学生");

    private final String code;
    private final String name;

    UserRole(String code, String name) {
        this.code = code;
        this.name = name;
    }

}
