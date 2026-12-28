package de.demo.repairs;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(properties = {
    "DATABASE_URL=jdbc:h2:mem:repairs", "DB_USER=sa", "DB_PASSWORD=",
    "JWT_SECRET=unit-test-secret-with-32-characters!"
})
@AutoConfigureMockMvc
class RepairApiTest {

    @Autowired MockMvc mvc;
    @Autowired RepairRepository repairs;

    @BeforeEach
    void empty() {
        repairs.deleteAll();
    }

    ResultActions send(String user, String role, String path, String body) throws Exception {
        return mvc.perform(post("/api/repairs" + path).with(as(user, role))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    static org.springframework.test.web.servlet.request.RequestPostProcessor as(String user, String role) {
        return jwt().jwt(j -> j.subject(user)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    String reported() throws Exception {
        String json = send("lena", "tenant", "", "{\"unit\":\"WE 04\",\"description\":\"Heating is cold\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REPORTED"))
                .andReturn().getResponse().getContentAsString();
        return "/" + JsonPath.read(json, "$.id");
    }

    String quoted(String amount) throws Exception {
        String order = reported();
        send("max", "manager", order + "/quote", "{\"contractor\":\"Demo GmbH\",\"amount\":" + amount + "}")
                .andExpect(status().isOk());
        return order;
    }

    @Test
    void managerApprovesUpToTheLimitAndCompletes() throws Exception {
        String order = quoted("1000.00");
        send("max", "manager", order + "/approve", "").andExpect(status().isOk())
                .andExpect(jsonPath("$.approvedBy").value("max"));
        send("max", "manager", order + "/complete", "").andExpect(jsonPath("$.status").value("DONE"));
    }

    @Test
    void aboveTheLimitOnlyTheOwnerCanApprove() throws Exception {
        String order = quoted("1000.01");
        send("max", "manager", order + "/approve", "").andExpect(status().isForbidden());
        mvc.perform(get("/api/repairs" + order).with(as("max", "manager")))
                .andExpect(jsonPath("$.status").value("QUOTED"));
        send("olga", "owner", order + "/approve", "").andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void stepsCannotBeSkippedOrRepeated() throws Exception {
        String order = reported();
        send("max", "manager", order + "/complete", "").andExpect(status().isConflict());
        send("olga", "owner", order + "/approve", "").andExpect(status().isConflict());
        String approved = quoted("50");
        send("max", "manager", approved + "/approve", "").andExpect(status().isOk());
        send("max", "manager", approved + "/quote", "{\"contractor\":\"X\",\"amount\":9999}")
                .andExpect(status().isConflict()); // the price cannot change after approval
    }

    @ParameterizedTest
    @ValueSource(strings = {"/quote", "/approve", "/complete"})
    void tenantCannotManageOrders(String step) throws Exception {
        send("lena", "tenant", quoted("50") + step, "{\"contractor\":\"X\",\"amount\":1}")
                .andExpect(status().isForbidden());
    }

    @Test
    void tenantSeesOnlyOwnOrders() throws Exception {
        String order = reported();
        mvc.perform(get("/api/repairs" + order).with(as("tom", "tenant"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/repairs").with(as("tom", "tenant"))).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/repairs").with(as("max", "manager"))).andExpect(jsonPath("$", hasSize(1)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-5", "1.999", "null", "\"abc\""})
    void badAmountsAreRefused(String amount) throws Exception {
        send("max", "manager", reported() + "/quote", "{\"contractor\":\"X\",\"amount\":" + amount + "}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void emptyReportIsRefused() throws Exception {
        send("lena", "tenant", "", "{\"unit\":\" \",\"description\":\"\"}").andExpect(status().isBadRequest());
    }

    @Test
    void noTokenOrForgedTokenIsRefused() throws Exception {
        mvc.perform(get("/api/repairs")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/repairs").header("Authorization", "Bearer a.b.c")).andExpect(status().isUnauthorized());
    }

    @Test
    void healthIsPublicAndOtherActuatorPagesAreNot() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/actuator/env").with(as("olga", "owner"))).andExpect(status().isForbidden());
    }
}
