package com.referralportal.controller;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** The skill limit end to end: HTTP, validation, and the profiles.skills JSON column (with its multi-valued index). */
@SpringBootTest(properties = {
        "spring.security.oauth2.client.registration.google.client-id=test-google-client",
        "spring.security.oauth2.client.registration.google.client-secret=test-google-secret",
        "spring.security.oauth2.client.registration.github.client-id=test-github-client",
        "spring.security.oauth2.client.registration.github.client-secret=test-github-secret",
        "spring.datasource.url=jdbc:mysql://localhost:3307/referral_portal?allowPublicKeyRetrieval=true&useSSL=false",
        "spring.datasource.username=referral",
        "spring.datasource.password=referral_local"
})
@Transactional
class ProfileSkillLimitHttpTests {

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private jakarta.persistence.EntityManager entityManager;
    @MockitoBean
    private JavaMailSender mailSender;

    private MockMvc mvc;
    private String email;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
        email = "skills-" + UUID.randomUUID().toString().replace("-", "") + "@example.test";
        jdbc.sql("INSERT INTO users (name, email, auth_provider) VALUES ('Skills Seeker', ?, 'test')").param(email).update();
    }

    @Test
    void twentyDistinctSkillsAreSavedAndReadBack() throws Exception {
        save(skills(20)).andExpect(status().isOk());
        entityManager.flush();

        mvc.perform(get("/api/me/profile").with(authentication(auth())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skills.length()").value(20))
                .andExpect(jsonPath("$.skills[0]").value("Skill 1"))
                .andExpect(jsonPath("$.skills[19]").value("Skill 20"));
    }

    @Test
    void twentyOneDistinctSkillsAreRejectedAndNothingIsSaved() throws Exception {
        save(skills(21))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Pick at most 20 skills."));

        mvc.perform(get("/api/me/profile").with(authentication(auth())))
                .andExpect(jsonPath("$.exists").value(false));
    }

    @Test
    void caseOnlyDuplicatesCountOnceAndKeepTheFirstSpelling() throws Exception {
        List<String> withDuplicates = new ArrayList<>(skills(20));
        withDuplicates.addAll(List.of("skill 1", "SKILL 2", " Skill 20 "));

        save(withDuplicates).andExpect(status().isOk());
        entityManager.flush();

        mvc.perform(get("/api/me/profile").with(authentication(auth())))
                .andExpect(jsonPath("$.skills.length()").value(20))
                .andExpect(jsonPath("$.skills[0]").value("Skill 1"))
                .andExpect(jsonPath("$.skills[1]").value("Skill 2"));
    }

    private org.springframework.test.web.servlet.ResultActions save(List<String> skills) throws Exception {
        String skillsJson = skills.stream().map(s -> "\"" + s + "\"").collect(Collectors.joining(",", "[", "]"));
        String body = "{\"pitch\":\"\",\"experienceLevel\":\"fresher\",\"skills\":" + skillsJson
                + ",\"rolesWanted\":[\"Backend\"],\"githubUrl\":\"\",\"linkedinUrl\":\"\",\"portfolioUrl\":\"\","
                + "\"phoneNumber\":\"\",\"hideFromMyCompany\":true}";
        return mvc.perform(put("/api/me/profile").with(csrf()).with(authentication(auth()))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static List<String> skills(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(i -> "Skill " + i).toList();
    }

    private OAuth2AuthenticationToken auth() {
        var authorities = List.of(new SimpleGrantedAuthority("ROLE_USER"));
        var principal = new DefaultOAuth2User(authorities, Map.of("email", email, "name", "Skills Seeker"), "email");
        return new OAuth2AuthenticationToken(principal, authorities, "google");
    }
}
