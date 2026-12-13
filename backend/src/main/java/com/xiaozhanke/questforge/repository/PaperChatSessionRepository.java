package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.entity.PaperChatSession;

import java.util.List;
import java.util.Optional;

/**
 * 试卷对话会话持久层接口
 *
 * @author xiaozhanke
 */
public interface PaperChatSessionRepository extends BaseRepository<PaperChatSession, Long> {

    /**
     * 查询指定用户在某试卷下的全部活跃会话（按更新时间倒序）
     *
     * @param paperId       试卷 ID
     * @param ownerUsername 会话归属用户名
     * @return 会话列表
     */
    List<PaperChatSession> findByPaperIdAndOwnerUsernameOrderByUpdateTimeDesc(Long paperId, String ownerUsername);

    /**
     * 按会话 ID、试卷 ID 与归属用户精确查询会话（用于越权校验）
     *
     * @param id            会话 ID
     * @param paperId       试卷 ID
     * @param ownerUsername 会话归属用户名
     * @return 会话对象
     */
    Optional<PaperChatSession> findByIdAndPaperIdAndOwnerUsername(Long id, Long paperId, String ownerUsername);

    /**
     * 按会话 ID 与归属用户查询会话
     *
     * @param id            会话 ID
     * @param ownerUsername 会话归属用户名
     * @return 会话对象
     */
    Optional<PaperChatSession> findByIdAndOwnerUsername(Long id, String ownerUsername);

    /**
     * 查询指定试卷下的所有活跃会话
     *
     * @param paperId 试卷 ID
     * @return 会话列表
     */
    List<PaperChatSession> findByPaperId(Long paperId);

}
