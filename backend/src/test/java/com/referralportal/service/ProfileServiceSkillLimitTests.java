package com.referralportal.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.referralportal.dto.ProfileDtos.ProfileInput;
import com.referralportal.repository.ProfileRepository;
import com.referralportal.user.CurrentUser;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

/** A profile may list up to 20 distinct skills; case-only duplicates count once and are dropped. */
class ProfileServiceSkillLimitTests {

    private final Authentication auth = mock(Authentication.class);
    private ProfileRepository profiles;
    private ProfileService service;

    @BeforeEach
    void setUp() {
        UserService users = mock(UserService.class);
        when(users.current(auth)).thenReturn(new CurrentUser(7L, "Seeker", "seeker@example.test", "password"));
        profiles = mock(ProfileRepository.class);
        service = new ProfileService();
        ReflectionTestUtils.setField(service, "users", users);
        ReflectionTestUtils.setField(service, "profiles", profiles);
    }

    @Test
    void limitIsTwenty() {
        assertThat(ProfileService.MAX_SKILLS).isEqualTo(20);
    }

    @Test
    void acceptsTwentyDistinctSkills() {
        List<String> twenty = skills(20);

        service.save(auth, input(twenty));

        assertThat(savedSkills()).containsExactlyElementsOf(twenty);
    }

    @Test
    void rejectsTwentyOneDistinctSkills() {
        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.save(auth, input(skills(21))));

        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(exception.getReason()).isEqualTo("Pick at most 20 skills.");
        verify(profiles, never()).save(anyLong(), any(), anyList(), anyList());
    }

    @Test
    void caseOnlyDuplicatesDoNotCountTowardsTheLimitAndKeepFirstSpelling() {
        List<String> withDuplicates = new ArrayList<>(skills(20));
        withDuplicates.add("skill 1");
        withDuplicates.add(" SKILL 20 ");
        withDuplicates.add("Skill 5");

        service.save(auth, input(withDuplicates));

        assertThat(savedSkills()).hasSize(20).containsExactlyElementsOf(skills(20));
    }

    @Test
    void sqlAndLowercaseSqlAreOneSkill() {
        service.save(auth, input(List.of("SQL", "sql", "Java")));

        assertThat(savedSkills()).containsExactly("SQL", "Java");
    }

    private List<String> savedSkills() {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> skills = ArgumentCaptor.forClass(List.class);
        verify(profiles).save(eq(7L), any(), skills.capture(), anyList());
        return skills.getValue();
    }

    private static List<String> skills(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(i -> "Skill " + i).toList();
    }

    private static ProfileInput input(List<String> skills) {
        return new ProfileInput("", "fresher", skills, List.of("Backend"), "", "", "", "", true);
    }
}
