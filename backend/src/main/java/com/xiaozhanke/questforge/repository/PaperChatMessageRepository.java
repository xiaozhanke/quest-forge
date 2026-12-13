package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.entity.PaperChatMessage;

import java.util.List;
import java.util.Optional;

/**
 * 试卷对话消息持久层接口
 *
 * @author xiaozhanke
 */
public interface PaperChatMessageRepository extends BaseRepository<PaperChatMessage, Long> {

    /**
     * 按会话 ID 查询全部消息（按序号升序）
     *
     * @param sessionId 会话 ID
     * @return 消息列表
     */
    List<PaperChatMessage> findBySessionIdOrderBySeqNoAsc(Long sessionId);

    /**
     * 按消息 ID 与会话 ID 精确查询消息（防止跨会话越权修改提案）
     *
     * @param id        消息 ID
     * @param sessionId 会话 ID
     * @return 消息对象
     */
    Optional<PaperChatMessage> findByIdAndSessionId(Long id, Long sessionId);

    /**
     * 查询会话中序号最大的一条消息（用于分配下一条消息的 seqNo）
     *
     * @param sessionId 会话 ID
     * @return 最新消息
     */
    Optional<PaperChatMessage> findTopBySessionIdOrderBySeqNoDesc(Long sessionId);

    /**
     * 统计指定会话中的消息数量
     *
     * @param sessionId 会话 ID
     * @return 消息数量
     */
    long countBySessionId(Long sessionId);

    /**
     * 删除指定会话下的全部消息（触发软删除）
     *
     * @param sessionId 会话 ID
     */
    void deleteBySessionId(Long sessionId);

}
