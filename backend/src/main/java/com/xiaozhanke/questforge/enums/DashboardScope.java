package com.xiaozhanke.questforge.enums;

import lombok.Getter;

/**
 * 工作台数据视角枚举（由服务端按用户角色自动判定）
 *
 * @author xiaozhanke
 */
@Getter
public enum DashboardScope {

    /**
     * 仅当前登录用户本人数据
     */
    PERSONAL("个人视图"),

    /**
     * 全员教研数据（管理员与教研员默认视角）
     */
    ALL("全员视图");

    private final String description;

    DashboardScope(String description) {
        this.description = description;
    }

}
