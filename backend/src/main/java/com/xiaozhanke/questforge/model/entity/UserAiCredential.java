package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.constant.enums.AiProvider;
import com.xiaozhanke.questforge.model.base.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.Comment;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

/**
 * 用户 AI 凭证实体类
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Entity
@SQLDelete(sql = "UPDATE user_ai_credential SET deleted = 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted = 0")
@Table(name = "user_ai_credential", 
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_ai_cred_user_provider", columnNames = {"username", "provider"})
        },
        indexes = {
                @Index(name = "idx_ai_cred_username", columnList = "username")
        }
)
@Comment("用户 AI 凭证表")
public class UserAiCredential extends BaseEntity {

    /**
     * 用户名
     */
    @Comment("用户名")
    @Column(nullable = false, length = 50)
    private String username;

    /**
     * AI 服务商
     */
    @Comment("AI 服务商")
    @Column(length = 50, nullable = false)
    @Enumerated(EnumType.STRING)
    private AiProvider provider = AiProvider.DEEPSEEK;

    /**
     * API Key
     */
    @Comment("API Key")
    @Column(name = "api_key", length = 512, nullable = false)
    private String apiKey;

}
