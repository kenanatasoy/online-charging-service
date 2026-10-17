package com.kenanatasoy.charging.adapter;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** End-to-end through REST, PostgreSQL and Kafka using Testcontainers (requires Docker). */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class CreditControlApiIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.1"));

    @Autowired
    MockMvc mvc;

    @Test
    void fullSessionLifecycle() throws Exception {
        mvc.perform(post("/api/v1/sessions").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sessionId":"it-1","accountId":"905551112233","requestedUnits":100}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.grantedUnits").value(100))
                .andExpect(jsonPath("$.remainingBalance").value(900));

        mvc.perform(put("/api/v1/sessions/it-1").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"usedUnits":60,"requestedUnits":100}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grantedUnits").value(100));

        mvc.perform(post("/api/v1/sessions/it-1/terminate").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"usedUnits":40}"""))
                .andExpect(status().isNoContent());

        mvc.perform(put("/api/v1/sessions/it-1").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"usedUnits":0,"requestedUnits":10}"""))
                .andExpect(status().isConflict());
    }

    @Test
    void unknownAccountReturns404() throws Exception {
        mvc.perform(post("/api/v1/sessions").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sessionId":"it-2","accountId":"unknown","requestedUnits":10}"""))
                .andExpect(status().isNotFound());
    }
}
