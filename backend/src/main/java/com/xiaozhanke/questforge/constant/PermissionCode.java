package com.xiaozhanke.questforge.constant;

/**
 * 权限编码常量
 *
 * @author xiaozhanke
 */
public final class PermissionCode {

    /**
     * 试题上传
     */
    public static final String QUESTION_UPLOAD = "question:upload";
    /**
     * 公共题库访问
     */
    public static final String BANK_PUBLIC_ACCESS = "bank:public:access";
    /**
     * 个人题库管理
     */
    public static final String BANK_PERSONAL_MANAGE = "bank:personal:manage";
    /**
     * 智能组卷
     */
    public static final String PAPER_GENERATE = "paper:generate";
    /**
     * 数据分析
     */
    public static final String DATA_ANALYSIS = "data:analysis";
    /**
     * 用户管理
     */
    public static final String USER_MANAGE = "user:manage";

    private PermissionCode() {
    }

}
