package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.entity.UserNotification;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 站内消息通知持久层接口
 *
 * @author xiaozhanke
 */
public interface UserNotificationRepository extends BaseRepository<UserNotification, Long> {

    /**
     * 统计指定用户未读消息数
     *
     * @param recipientUsername 接收人用户名
     * @return 未读数
     */
    long countByRecipientUsernameAndIsReadFalse(String recipientUsername);

    /**
     * 按 ID 与接收人查询消息，防越权访问
     *
     * @param id                消息 ID
     * @param recipientUsername 接收人用户名
     * @return 消息实体
     */
    Optional<UserNotification> findByIdAndRecipientUsername(Long id, String recipientUsername);

    /**
     * 将指定用户的全部未读消息批量标记为已读
     *
     * @param recipientUsername 接收人用户名
     * @param readTime          已读时间
     * @return 更新条数
     */
    @Modifying
    @Query("""
            UPDATE UserNotification n
            SET n.isRead = true,
                n.readTime = :readTime,
                n.updateTime = :readTime,
                n.updateUser = :recipientUsername
            WHERE n.recipientUsername = :recipientUsername
              AND n.isRead = false
              AND n.deleted = 0
            """)
    int markAllAsRead(@Param("recipientUsername") String recipientUsername,
                      @Param("readTime") LocalDateTime readTime);

    /**
     * 批量软删除指定用户的全部已读消息
     *
     * @param recipientUsername 接收人用户名
     * @param updateTime        更新时间
     * @return 软删除条数
     */
    @Modifying
    @Query("""
            UPDATE UserNotification n
            SET n.deleted = 1,
                n.updateTime = :updateTime,
                n.updateUser = :recipientUsername
            WHERE n.recipientUsername = :recipientUsername
              AND n.isRead = true
              AND n.deleted = 0
            """)
    int softDeleteAllRead(@Param("recipientUsername") String recipientUsername,
                          @Param("updateTime") LocalDateTime updateTime);

}
