package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.enums.PaperSourceType;
import com.xiaozhanke.questforge.model.entity.Paper;
import com.xiaozhanke.questforge.model.entity.PaperChatAttachment;
import com.xiaozhanke.questforge.model.entity.PaperChatMessage;
import com.xiaozhanke.questforge.model.entity.PaperChatSession;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 试卷对话会话、消息与附件持久层测试，验证 Flyway V12 建表、JSONB 原样读写与软删除一致性。
 *
 * @author xiaozhanke
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class PaperChatRepositoryTest {

    @Autowired
    private PaperRepository paperRepository;

    @Autowired
    private PaperChatSessionRepository sessionRepository;

    @Autowired
    private PaperChatMessageRepository messageRepository;

    @Autowired
    private PaperChatAttachmentRepository attachmentRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void 校验JSONB原样存储与按归属查询及软删除隔离() {
        Paper paper = new Paper();
        paper.setTitle("2026上海高二物理期末测试");
        paper.setSourceType(PaperSourceType.COMPOSED);
        Paper savedPaper = paperRepository.saveAndFlush(paper);

        PaperChatSession session = new PaperChatSession();
        session.setPaperId(savedPaper.getId());
        session.setOwnerUsername("teacher_zhang");
        session.setBaselineSnapshotText("# 试卷基线快照");
        session.setSyncedItemHashesJson("{\"item_1\":\"hash_a\"}");
        PaperChatSession savedSession = sessionRepository.saveAndFlush(session);

        // 验证 PostgreSQL jsonb 列内直接可按 key 取值（未被二次引号转义）
        String extractedHash = jdbcTemplate.queryForObject(
                "SELECT synced_item_hashes_json ->> 'item_1' FROM paper_chat_session WHERE id = ?",
                String.class,
                savedSession.getId()
        );
        assertThat(extractedHash).isEqualTo("hash_a");

        PaperChatMessage message = new PaperChatMessage();
        message.setSessionId(savedSession.getId());
        message.setSeqNo(1);
        message.setRole("assistant");
        message.setContent("建议优化第 3 题");
        message.setReasoningContent("分析难度分布...");
        message.setProposalsJson("[{\"proposalId\":\"p_1\",\"type\":\"UPDATE_QUESTION\",\"status\":\"PENDING\"}]");
        message.setUsageJson("{\"promptTokens\":1000,\"cacheHitTokens\":800}");
        PaperChatMessage savedMsg = messageRepository.saveAndFlush(message);

        assertThat(messageRepository.findBySessionIdOrderBySeqNoAsc(savedSession.getId()))
                .hasSize(1)
                .first()
                .satisfies(m -> {
                    assertThat(m.getId()).isEqualTo(savedMsg.getId());
                    assertThat(m.getProposalsJson()).contains("\"proposalId\":\"p_1\"");
                    assertThat(m.getUsageJson()).contains("\"cacheHitTokens\":800");
                });

        PaperChatAttachment attachment = new PaperChatAttachment();
        attachment.setPaperId(savedPaper.getId());
        attachment.setOwnerUsername("teacher_zhang");
        attachment.setOriginalFilename("真题参考.pdf");
        attachment.setContentType("application/pdf");
        attachment.setFileSize(2048L);
        attachment.setParsePurpose("rich_layout_recognition");
        attachment.setDeepseekFileId("file-api-xyz");
        PaperChatAttachment savedAttachment = attachmentRepository.saveAndFlush(attachment);

        assertThat(attachmentRepository.findByIdInAndPaperIdAndOwnerUsername(
                List.of(savedAttachment.getId()), savedPaper.getId(), "teacher_zhang")).hasSize(1);
        assertThat(attachmentRepository.findByIdInAndPaperIdAndOwnerUsername(
                List.of(savedAttachment.getId()), savedPaper.getId(), "other_teacher")).isEmpty();

        // 验证软删除：实体查询不可见，但底层表记录 deleted = 1
        sessionRepository.delete(savedSession);
        sessionRepository.flush();
        assertThat(sessionRepository.findByIdAndPaperIdAndOwnerUsername(
                savedSession.getId(), savedPaper.getId(), "teacher_zhang")).isEmpty();
        Integer deletedFlag = jdbcTemplate.queryForObject(
                "SELECT deleted FROM paper_chat_session WHERE id = ?",
                Integer.class,
                savedSession.getId()
        );
        assertThat(deletedFlag).isEqualTo(1);
    }

}
