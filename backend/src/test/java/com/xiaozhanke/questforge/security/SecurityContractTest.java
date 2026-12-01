package com.xiaozhanke.questforge.security;

import com.xiaozhanke.questforge.constant.PermissionCode;
import com.xiaozhanke.questforge.constant.enums.PaperSourceType;
import com.xiaozhanke.questforge.model.entity.Paper;
import com.xiaozhanke.questforge.repository.PaperRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 安全边界契约与软删除持久化集成测试
 *
 * @author xiaozhanke
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityContractTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PaperRepository paperRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void 未认证请求文件与导入和业务接口必须返回401() throws Exception {
        mockMvc.perform(get("/api/files/1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/import-jobs"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/papers/page"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/questions/page"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v2/questions"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "student", roles = {"STUDENT"})
    void 无对应权限的已认证用户访问受保护接口返回403() throws Exception {
        mockMvc.perform(get("/api/files/1"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/papers/page"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/questions")
                        .with(csrf())
                        .contentType("application/json")
                        .content("{\"questionType\":\"SINGLE_CHOICE\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "teacher", authorities = {PermissionCode.BANK_PUBLIC_ACCESS})
    void 拥有公共题库权限的用户可查询试卷与试题列表() throws Exception {
        mockMvc.perform(get("/api/papers/page"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/questions/page"))
                .andExpect(status().isOk());
    }

    @Test
    void 软删除触发逻辑删除标记且后续查询不可见() {
        Paper paper = new Paper();
        paper.setTitle("2026年上海市高二生物合格考模拟卷");
        paper.setSourceType(PaperSourceType.UPLOAD);
        Paper saved = paperRepository.saveAndFlush(paper);
        Long paperId = saved.getId();

        paperRepository.deleteById(paperId);
        paperRepository.flush();

        assertThat(paperRepository.findById(paperId)).isEmpty();
        Integer deletedFlag = jdbcTemplate.queryForObject(
                "SELECT deleted FROM paper WHERE id = ?",
                Integer.class,
                paperId
        );
        assertThat(deletedFlag).isEqualTo(1);
    }

}
