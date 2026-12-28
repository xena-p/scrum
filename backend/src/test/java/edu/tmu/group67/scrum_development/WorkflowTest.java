package edu.tmu.group67.scrum_development;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.tmu.group67.scrum_development.auth.repository.UserRepository;
import edu.tmu.group67.scrum_development.auth.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

// Runs against an in-memory database, so no Postgres credentials are needed
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:workflow;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureMockMvc
class WorkflowTest {

    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;
    @Autowired UserRepository users;
    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings;

    private final ObjectMapper json = new ObjectMapper();

    private JsonNode call(String email, MockHttpServletRequestBuilder request, int expected) throws Exception {
        String token = jwt.generateAccessToken(users.findByEmail(email).orElseThrow());
        var response = mvc.perform(request.header("Authorization", "Bearer " + token))
                .andReturn().getResponse();
        assertEquals(expected, response.getStatus(), response.getContentAsString());
        String body = response.getContentAsString();
        return body.startsWith("{") || body.startsWith("[") ? json.readTree(body) : null;
    }

    private MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder request, String content) {
        return request.contentType(MediaType.APPLICATION_JSON).content(content);
    }

    private long item(String title, int effort, String priority) throws Exception {
        return call("client@example.com", body(post("/backlog"),
                """
                {"title":"%s","requirements":"%s requirements","effort":%d,"priority":"%s","status":"PLANNED"}
                """.formatted(title, title, effort, priority)), 200).get("id").asLong();
    }

    @Test
    void resumeClaimsHold() throws Exception {
        String dev = "dev@example.com", rep = "rep@example.com", client = "client@example.com";

        long endpoints = mappings.getHandlerMethods().values().stream()
                .filter(m -> m.getBeanType().getPackageName().startsWith("edu.tmu"))
                .count();
        assertEquals(24, endpoints);

        long high = item("high", 6, "HIGH");
        long big = item("big", 8, "MEDIUM");
        long low = item("low", 4, "LOW");

        // Only developers plan sprints
        String sprintJson = "{\"name\":\"S1\",\"capacity\":10}";
        call(client, body(post("/sprint"), sprintJson), 403);
        call(rep, body(post("/sprint"), sprintJson), 403);
        long sprint = call(dev, body(post("/sprint"), sprintJson), 200).get("id").asLong();

        // Greedy proposal: priority order, skipping what doesn't fit
        JsonNode proposal = call(dev, post("/sprint/" + sprint + "/generate"), 200);
        assertEquals(2, proposal.size());

        // Manual add respects capacity
        call(dev, post("/sprint-backlog/" + sprint + "/" + big), 409);

        // Raising an estimate after proposing must not slip past the capacity at approval
        String edit = """
                {"title":"low","requirements":"low requirements","effort":%d,"priority":"LOW","status":"PLANNED"}
                """;
        call(client, body(put("/backlog/" + low), edit.formatted(9)), 403);
        call(dev, body(put("/backlog/" + low), edit.formatted(9)), 200);

        // Only the representative approves
        String process = "/sprint/" + sprint + "/process?approved=";
        call(dev, put(process + true), 403);
        call(client, put(process + true), 403);
        call(rep, put(process + true), 409);
        call(dev, body(put("/backlog/" + low), edit.formatted(4)), 200);
        call(rep, put(process + true), 200);

        // Approved sprint is locked
        call(rep, put(process + false), 409);
        call(dev, body(put("/backlog/" + low), edit.formatted(1)), 409);
        call(dev, delete("/backlog/" + high), 409);
        call(dev, post("/sprint-backlog/" + sprint + "/" + big), 409);
        long first = proposal.get(0).get("id").asLong();
        call(dev, delete("/sprint-backlog/" + first), 409);

        // Actual hours
        call(rep, put("/sprint-backlog/" + first + "/actual-hours?hours=7"), 403);
        call(dev, put("/sprint-backlog/" + first + "/actual-hours?hours=-1"), 409);
        call(dev, put("/sprint-backlog/" + first + "/actual-hours?hours=7"), 200);
        call(dev, put("/sprint-backlog/" + first + "/done"), 200);

        JsonNode report = call(client, get("/report/" + sprint), 200);
        assertEquals(10, report.get("totalPlannedEffort").asInt());
        assertEquals(7, report.get("totalActualEffort").asInt());
        assertEquals(4, report.get("remainingEffort").asInt());
        assertEquals(4, report.get("burndownData").get(1).get("actual").asInt());

        // Completing: finished work stays closed, unfinished work can be planned again
        call(dev, put("/sprint/" + sprint + "/complete"), 200);
        call(dev, put("/sprint-backlog/" + first + "/actual-hours?hours=1"), 409);
        call(dev, delete("/backlog/" + low), 409);
        long next = call(dev, body(post("/sprint"), "{\"name\":\"S2\",\"capacity\":50}"), 200).get("id").asLong();
        assertEquals(2, call(dev, post("/sprint/" + next + "/generate"), 200).size());
    }
}
