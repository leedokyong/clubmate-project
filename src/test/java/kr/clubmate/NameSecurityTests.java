package kr.clubmate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.TestInstance;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class NameSecurityTests {
    private static TestDatabases database;
    @Autowired WebApplicationContext context;

    @DynamicPropertySource
    static void isolatedDatabase(DynamicPropertyRegistry properties) {
        database = TestDatabases.open();
        properties.add("spring.datasource.url", () -> database.dataSource().getJdbcUrl());
        properties.add("spring.datasource.username", () -> database.dataSource().getUsername());
        properties.add("spring.datasource.password", () -> database.dataSource().getPassword());
    }

    @AfterAll
    void closeIsolatedDatabase() {
        // Close the application's pool before dropping the fixture's randomly named MySQL DB.
        if (context != null && context.getBean(javax.sql.DataSource.class) instanceof HikariDataSource source) source.close();
        if (database != null) database.close();
    }

    @Test
    void anonymousVisitorsCanCheckAvailabilityButCannotExcludeAnAccountOrSkipCsrf() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        String unused = "unused-" + UUID.randomUUID().toString().substring(0, 8);
        mvc.perform(get("/api/availability").param("type", "nickname").param("value", unused))
                .andExpect(status().isOk()).andExpect(jsonPath("$.available").value(true));
        mvc.perform(get("/api/availability").param("type", "nickname").param("value", unused).param("excludeId", "1"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/register").contentType("application/json")
                        .content("{\"name\":\"" + unused + "\",\"email\":\"" + unused + "@test.local\",\"password\":\"UniquePass123!\"}"))
                .andExpect(status().isForbidden());
    }
}
