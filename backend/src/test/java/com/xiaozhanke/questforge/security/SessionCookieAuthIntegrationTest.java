package com.xiaozhanke.questforge.security;

import com.xiaozhanke.questforge.config.CacheConfig;
import com.xiaozhanke.questforge.constant.UserRole;
import com.xiaozhanke.questforge.constant.UserStatus;
import com.xiaozhanke.questforge.model.dto.PlatformUserDTO;
import com.xiaozhanke.questforge.model.vo.PlatformUserVO;
import com.xiaozhanke.questforge.service.PlatformUserService;
import com.xiaozhanke.questforge.service.SystemService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 有状态 Session + HttpOnly Cookie + Spring Session JDBC + csrf.spa() 端到端认证集成测试
 *
 * @author xiaozhanke
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SessionCookieAuthIntegrationTest {

    private static final String SESSION_COOKIE_NAME = "QUEST_FORGE_SESSION";
    private static final String CSRF_COOKIE_NAME = "XSRF-TOKEN";
    private static final String CSRF_HEADER_NAME = "X-XSRF-TOKEN";
    private static final String RAW_PASSWORD = "SessionAuth!2026";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PlatformUserService platformUserService;

    @Autowired
    private SystemService systemService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private FindByIndexNameSessionRepository<? extends Session> sessionRepository;

    @Autowired
    private CacheManager cacheManager;

    private String testUsername;
    private Long testUserId;

    @BeforeEach
    void setUp() {
        testUsername = "sess_e2e_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        PlatformUserDTO createDto = new PlatformUserDTO();
        createDto.setUsername(testUsername);
        createDto.setPassword(RAW_PASSWORD);
        createDto.setNickname("会话测试教师");
        createDto.setStatus(UserStatus.ENABLED);
        createDto.setRoles(Set.of(UserRole.TEACHER));
        PlatformUserVO created = platformUserService.createUser(createDto);
        testUserId = created.getId();
    }

    @AfterEach
    void tearDown() {
        if (testUserId != null) {
            jdbcTemplate.update("DELETE FROM SPRING_SESSION WHERE PRINCIPAL_NAME = ?", testUsername);
            jdbcTemplate.update("DELETE FROM platform_user_role WHERE user_id = ?", testUserId);
            jdbcTemplate.update("DELETE FROM platform_user WHERE id = ?", testUserId);
        }
    }

    @Test
    void 端到端验证Csrf下发与防护_错密锁定_Cookie会话固定防护_实时踢出与登出销毁() throws Exception {
        // 1. 未登录访问 /api/auth/me 返回 401；访问 /api/auth/session 返回 200（authenticated=false）并下发 CSRF Cookie
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());

        MvcResult anonymousSessionResult = mockMvc.perform(get("/api/auth/session"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(false))
                .andExpect(jsonPath("$.user").isEmpty())
                .andReturn();
        assertThat(anonymousSessionResult.getResponse().getCookie(CSRF_COOKIE_NAME)).isNotNull();

        // 2. 获取 CSRF 令牌并验证 XSRF-TOKEN Cookie 下发
        CsrfBundle csrf = fetchCsrfBundle();
        assertThat(csrf.headerName()).isEqualTo(CSRF_HEADER_NAME);
        assertThat(csrf.cookie().getValue()).isNotBlank();

        // 3. 不带 CSRF 调 POST /api/auth/login 必须返回 403
        String validLoginBody = buildLoginBody(testUsername, RAW_PASSWORD);
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validLoginBody))
                .andExpect(status().isForbidden());

        // 4. 连续 5 次错密返回 401（含中文提示），随后触发锁定
        for (int attempt = 1; attempt <= 5; attempt++) {
            String wrongBody = buildLoginBody(testUsername, "WrongPass#" + attempt);
            MvcResult wrongRes = mockMvc.perform(post("/api/auth/login")
                            .cookie(csrf.cookie())
                            .header(CSRF_HEADER_NAME, csrf.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(wrongBody))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.status").value("INVALID_CREDENTIALS"))
                    .andReturn();
            JsonNode wrongJson = objectMapper.readTree(wrongRes.getResponse().getContentAsString());
            assertThat(wrongJson.get("error").get("message").asString()).contains("用户名或密码错误");
        }

        // 锁定状态下即使输入正确密码也返回 401 + ACCOUNT_LOCKED
        mockMvc.perform(post("/api/auth/login")
                        .cookie(csrf.cookie())
                        .header(CSRF_HEADER_NAME, csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validLoginBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.status").value("ACCOUNT_LOCKED"))
                .andExpect(jsonPath("$.error.message").value("账号已被临时锁定，请 30 分钟后再试"));

        // 通过管理员重置密码解除锁定，继续验证正常登录与防会话固定
        platformUserService.resetPassword(testUserId, RAW_PASSWORD);

        // 5. 预置一个登录前的匿名 Session，验证登录成功触发防会话固定（轮换 Session ID）
        Session preLoginSession = createAndPersistSession();
        String preLoginCookieValue = Base64.getEncoder().encodeToString(
                preLoginSession.getId().getBytes(StandardCharsets.UTF_8)
        );
        Cookie preLoginSessionCookie = new Cookie(SESSION_COOKIE_NAME, preLoginCookieValue);

        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .cookie(csrf.cookie(), preLoginSessionCookie)
                        .header(CSRF_HEADER_NAME, csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validLoginBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(testUsername))
                .andExpect(jsonPath("$.nickname").value("会话测试教师"))
                .andReturn();

        Cookie sessionCookie = loginResult.getResponse().getCookie(SESSION_COOKIE_NAME);
        assertThat(sessionCookie).isNotNull();
        assertThat(sessionCookie.getValue()).isNotBlank();
        assertThat(sessionCookie.getValue()).isNotEqualTo(preLoginCookieValue);

        List<String> setCookies = loginResult.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
        assertThat(setCookies)
                .anySatisfy(header -> assertThat(header)
                        .contains(SESSION_COOKIE_NAME + "=")
                        .contains("HttpOnly")
                        .contains("SameSite=Lax"));

        // 旧会话应已失效（防会话固定），数据库仅存在新会话且携带 PRINCIPAL_NAME 与属性
        Integer oldSessionCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM SPRING_SESSION WHERE SESSION_ID = ?",
                Integer.class,
                preLoginSession.getId()
        );
        assertThat(oldSessionCount).isZero();

        Integer activeSessionCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM SPRING_SESSION WHERE PRINCIPAL_NAME = ?",
                Integer.class,
                testUsername
        );
        assertThat(activeSessionCount).isEqualTo(1);

        Integer attrCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM SPRING_SESSION_ATTRIBUTES a
                JOIN SPRING_SESSION s ON a.SESSION_PRIMARY_ID = s.PRIMARY_ID
                WHERE s.PRINCIPAL_NAME = ? AND a.ATTRIBUTE_NAME = 'SPRING_SECURITY_CONTEXT'
                """,
                Integer.class,
                testUsername
        );
        assertThat(attrCount).isEqualTo(1);

        // 6. 携带 Session Cookie 访问 GET /api/auth/session、/api/auth/me 及受细粒度权限保护接口返回 200，仅管理员接口仍返回 403
        mockMvc.perform(get("/api/auth/session")
                        .cookie(sessionCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.user.username").value(testUsername));

        mockMvc.perform(get("/api/auth/me")
                        .cookie(sessionCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(testUsername))
                .andExpect(jsonPath("$.status").value("ENABLED"));

        mockMvc.perform(get("/api/papers/page")
                        .cookie(sessionCookie))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/questions/page")
                        .cookie(sessionCookie))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/system/permissions")
                        .cookie(sessionCookie))
                .andExpect(status().isForbidden());

        Cache authoritiesCache = cacheManager.getCache(CacheConfig.USER_AUTHORITIES_CACHE);
        assertThat(authoritiesCache).isNotNull();
        assertThat(authoritiesCache.get(testUsername)).isNotNull();

        // 7. 管理员停用用户后，实时清理数据库 Session，原 Session Cookie 立即失效返回 401
        PlatformUserDTO disableDto = new PlatformUserDTO();
        disableDto.setUsername(testUsername);
        disableDto.setNickname("会话测试教师");
        disableDto.setStatus(UserStatus.DISABLED);
        disableDto.setRoles(Set.of(UserRole.TEACHER));
        platformUserService.updateUserById(testUserId, disableDto);

        Integer afterDisableCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM SPRING_SESSION WHERE PRINCIPAL_NAME = ?",
                Integer.class,
                testUsername
        );
        assertThat(afterDisableCount).isZero();

        mockMvc.perform(get("/api/auth/me")
                        .cookie(sessionCookie))
                .andExpect(status().isUnauthorized());

        // 8. 恢复启用并重新登录，验证带 CSRF 调 POST /api/auth/logout 销毁 DB Session
        PlatformUserDTO enableDto = new PlatformUserDTO();
        enableDto.setUsername(testUsername);
        enableDto.setNickname("会话测试教师");
        enableDto.setStatus(UserStatus.ENABLED);
        enableDto.setRoles(Set.of(UserRole.TEACHER));
        platformUserService.updateUserById(testUserId, enableDto);

        CsrfBundle freshCsrf = fetchCsrfBundle();
        MvcResult reLoginResult = mockMvc.perform(post("/api/auth/login")
                        .cookie(freshCsrf.cookie())
                        .header(CSRF_HEADER_NAME, freshCsrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validLoginBody))
                .andExpect(status().isOk())
                .andReturn();
        Cookie activeCookie = reLoginResult.getResponse().getCookie(SESSION_COOKIE_NAME);
        assertThat(activeCookie).isNotNull();

        mockMvc.perform(get("/api/auth/me").cookie(activeCookie))
                .andExpect(status().isOk());

        // 登出后返回 204 并清空 SPRING_SESSION，再携原 Cookie 访 /api/auth/me 返回 401
        mockMvc.perform(post("/api/auth/logout")
                        .cookie(freshCsrf.cookie(), activeCookie)
                        .header(CSRF_HEADER_NAME, freshCsrf.token()))
                .andExpect(status().isNoContent());

        Integer afterLogoutCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM SPRING_SESSION WHERE PRINCIPAL_NAME = ?",
                Integer.class,
                testUsername
        );
        assertThat(afterLogoutCount).isZero();

        mockMvc.perform(get("/api/auth/me")
                        .cookie(activeCookie))
                .andExpect(status().isUnauthorized());

        // 9. 验证 Caffeine 缓存实时权限：角色权限变更与用户角色调整均在不踢用户下线的前提下无缝生效
        CsrfBundle roleChangeCsrf = fetchCsrfBundle();
        MvcResult roleTestLogin = mockMvc.perform(post("/api/auth/login")
                        .cookie(roleChangeCsrf.cookie())
                        .header(CSRF_HEADER_NAME, roleChangeCsrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validLoginBody))
                .andExpect(status().isOk())
                .andReturn();
        Cookie roleSessionCookie = roleTestLogin.getResponse().getCookie(SESSION_COOKIE_NAME);
        assertThat(roleSessionCookie).isNotNull();

        List<String> originalTeacherPerms = List.copyOf(
                systemService.getPermissionsForRoles(List.of(UserRole.TEACHER))
        );
        List<String> expandedTeacherPerms = new ArrayList<>(originalTeacherPerms);
        expandedTeacherPerms.add("user:manage");
        try {
            // 9.1 角色新增权限：不重新登录，使用原 Cookie 立刻访问受限接口成功（200）
            systemService.updateRolePermissions(UserRole.TEACHER, expandedTeacherPerms);
            mockMvc.perform(get("/api/auth/me")
                            .cookie(roleSessionCookie))
                    .andExpect(status().isOk());
            mockMvc.perform(get("/api/system/permissions")
                            .cookie(roleSessionCookie))
                    .andExpect(status().isOk());

            // 9.2 角色收回权限：不重新登录，原 Cookie 立刻恢复拦截（403）
            systemService.updateRolePermissions(UserRole.TEACHER, originalTeacherPerms);
            mockMvc.perform(get("/api/system/permissions")
                            .cookie(roleSessionCookie))
                    .andExpect(status().isForbidden());
        } finally {
            systemService.updateRolePermissions(UserRole.TEACHER, originalTeacherPerms);
            jdbcTemplate.update("DELETE FROM platform_role_permission WHERE role = 'TEACHER' AND deleted = 1");
        }

        // 9.3 仅调整用户角色为 ADMIN：会话不被踢出，且实时获得管理员权限
        PlatformUserDTO upgradeToAdminDto = new PlatformUserDTO();
        upgradeToAdminDto.setUsername(testUsername);
        upgradeToAdminDto.setNickname("会话测试教师");
        upgradeToAdminDto.setStatus(UserStatus.ENABLED);
        upgradeToAdminDto.setRoles(Set.of(UserRole.ADMIN));
        platformUserService.updateUserById(testUserId, upgradeToAdminDto);

        mockMvc.perform(get("/api/system/permissions")
                        .cookie(roleSessionCookie))
                .andExpect(status().isOk());
    }

    private CsrfBundle fetchCsrfBundle() throws Exception {
        MvcResult csrfResult = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk())
                .andReturn();
        Cookie csrfCookie = csrfResult.getResponse().getCookie(CSRF_COOKIE_NAME);
        assertThat(csrfCookie).isNotNull();
        JsonNode json = objectMapper.readTree(csrfResult.getResponse().getContentAsString());
        assertThat(json.get("token").asString()).isNotBlank();
        return new CsrfBundle(
                json.get("headerName").asString(),
                csrfCookie.getValue(),
                csrfCookie
        );
    }

    @SuppressWarnings("unchecked")
    private <S extends Session> S createAndPersistSession() {
        FindByIndexNameSessionRepository<S> repo = (FindByIndexNameSessionRepository<S>) sessionRepository;
        S session = repo.createSession();
        session.setAttribute("PRE_LOGIN_MARK", "anonymous");
        repo.save(session);
        return session;
    }

    private String buildLoginBody(String username, String password) {
        return """
                {
                  "username": "%s",
                  "password": "%s"
                }
                """.formatted(username, password);
    }

    private record CsrfBundle(String headerName, String token, Cookie cookie) {
    }

}
