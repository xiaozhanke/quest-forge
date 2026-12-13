package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.entity.PaperChatAttachment;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 试卷对话参考文件附件持久层接口
 *
 * @author xiaozhanke
 */
public interface PaperChatAttachmentRepository extends BaseRepository<PaperChatAttachment, Long> {

    /**
     * 查询指定用户在某试卷下上传的参考文件列表（按创建时间倒序）
     *
     * @param paperId       试卷 ID
     * @param ownerUsername 上传人用户名
     * @return 附件列表
     */
    List<PaperChatAttachment> findByPaperIdAndOwnerUsernameOrderByCreateTimeDesc(Long paperId, String ownerUsername);

    /**
     * 按附件 ID 集合、试卷 ID 与上传人批量查询附件（严格隔离用户 API Key 对应的 file_id）
     *
     * @param ids           附件 ID 集合
     * @param paperId       试卷 ID
     * @param ownerUsername 上传人用户名
     * @return 附件列表
     */
    List<PaperChatAttachment> findByIdInAndPaperIdAndOwnerUsername(
            Collection<Long> ids,
            Long paperId,
            String ownerUsername
    );

    /**
     * 按附件 ID 集合与上传人批量查询附件
     *
     * @param ids           附件 ID 集合
     * @param ownerUsername 上传人用户名
     * @return 附件列表
     */
    List<PaperChatAttachment> findByIdInAndOwnerUsername(Collection<Long> ids, String ownerUsername);

    /**
     * 按附件 ID 与上传人查询单个附件
     *
     * @param id            附件 ID
     * @param ownerUsername 上传人用户名
     * @return 附件对象
     */
    Optional<PaperChatAttachment> findByIdAndOwnerUsername(Long id, String ownerUsername);

}
