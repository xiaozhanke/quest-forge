package com.xiaozhanke.questforge.model.vo;

/**
 * 会话状态探测响应对象：未登录返回 {@code authenticated=false, user=null}，避免未登录访问登录页触发 401 噪声
 *
 * @param authenticated 是否已建立有效登录会话
 * @param user          当前登录用户信息；未登录时为 {@code null}
 * @author xiaozhanke
 */
public record AuthSessionVO(boolean authenticated, PlatformUserVO user) {

    /**
     * 构造未登录会话状态响应
     */
    public static AuthSessionVO anonymous() {
        return new AuthSessionVO(false, null);
    }

    /**
     * 构造已登录会话状态响应
     */
    public static AuthSessionVO authenticated(PlatformUserVO user) {
        return new AuthSessionVO(true, user);
    }

}
