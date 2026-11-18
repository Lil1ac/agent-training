package com.agent.training.common.auth;

import com.agent.training.common.annotation.RequireAdmin;
import com.agent.training.common.annotation.RequireTeacher;
import com.agent.training.common.exception.GlobalExceptionHandler;
import com.agent.training.common.interceptor.AdminAuthInterceptor;
import com.agent.training.common.interceptor.RequestAuthenticationInterceptor;
import com.agent.training.common.utils.JwtUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class RequestAuthorizationTest {
    private final UUID student = UUID.randomUUID();
    private final JwtUtils jwt = new JwtUtils(UUID.randomUUID().toString(), 60_000, 120_000);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new Endpoints())
                .addInterceptors(new RequestAuthenticationInterceptor(jwt), new AdminAuthInterceptor())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void forgedGatewayHeadersAndInternalMarkerAreNotCredentials() throws Exception {
        mvc.perform(get("/api/me").header("X-User-Id", student).header("X-User-Role", "admin"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/internal/probe").header("X-Inner-Action", "true"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void onlyAccessTokensCanAccessPublicBusinessEndpoints() throws Exception {
        mvc.perform(get("/api/me").header("Authorization", "Bearer " + jwt.generateRefreshToken(student)))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").header("Authorization", "Bearer " + jwt.generateServiceToken("agent-service-lab")))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").header("Authorization", token("student")))
                .andExpect(status().isOk()).andExpect(content().string(student.toString()));
    }

    @Test
    void authenticatedStudentCannotReplaceIdentityOrElevateRole() throws Exception {
        mvc.perform(get("/api/me").header("Authorization", token("student"))
                        .header("X-User-Id", UUID.randomUUID()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin").header("Authorization", token("student"))
                        .header("X-User-Role", "admin"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/teacher").header("Authorization", token("student")))
                .andExpect(status().isForbidden());
    }

    @Test
    void teacherAndAdministratorRolesHaveDistinctCapabilities() throws Exception {
        mvc.perform(get("/api/teacher").header("Authorization", token("teacher")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/admin").header("Authorization", token("teacher")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin").header("Authorization", token("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void internalEndpointsRejectUserTokensAndAcceptSignedServiceIdentity() throws Exception {
        mvc.perform(get("/internal/probe").header("Authorization", token("admin")))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/internal/probe").header("Authorization", "Bearer " + jwt.generateServiceToken("agent-service-lab")))
                .andExpect(status().isOk()).andExpect(content().string("agent-service-lab"));
    }

    @Test
    void omittedUserFilterStillScopesStudentQueriesAndOthersAreForbidden() throws Exception {
        mvc.perform(get("/api/records").header("Authorization", token("student")))
                .andExpect(content().string(student.toString()));
        mvc.perform(get("/api/records").param("userId", UUID.randomUUID().toString())
                        .header("Authorization", token("student")))
                .andExpect(status().isForbidden());
    }

    private String token(String role) {
        return "Bearer " + jwt.generateAccessToken(student, "test", role);
    }

    @RestController
    static class Endpoints {
        @GetMapping("/api/me")
        public String me() { return RequestIdentity.current().self(null).toString(); }
        @GetMapping("/api/admin") @RequireAdmin
        public String admin() { return "ok"; }
        @GetMapping("/api/teacher") @RequireTeacher
        public String teacher() { return "ok"; }
        @GetMapping("/api/records")
        public String records(@RequestParam(required = false) UUID userId) {
            return RequestIdentity.current().readableUser(userId).toString();
        }
        @GetMapping("/internal/probe")
        public String internal() { return RequestIdentity.current().serviceName(); }
    }
}
