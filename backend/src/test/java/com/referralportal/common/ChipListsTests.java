package com.referralportal.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class ChipListsTests {

    @Test
    void dropsDuplicateThatDiffersOnlyByCase() {
        assertThat(ChipLists.clean(List.of("SQL", "sql"), 12, "skills")).containsExactly("SQL");
    }

    @Test
    void keepsFirstSpellingEntered() {
        assertThat(ChipLists.clean(List.of("sql", "SQL"), 12, "skills")).containsExactly("sql");
    }

    @Test
    void dropsMixedCaseDuplicatesWithExtraSpaces() {
        List<String> cleaned = ChipLists.clean(List.of("  React ", "react", " REACT  ", "Spring Boot", "spring boot "), 12, "skills");

        assertThat(cleaned).containsExactly("React", "Spring Boot");
    }

    @Test
    void preservesOrderOfDistinctValues() {
        assertThat(ChipLists.clean(List.of("Java", "go", "JAVA", "Python", "GO"), 12, "skills"))
                .containsExactly("Java", "go", "Python");
    }

    @Test
    void caseOnlyDuplicatesDoNotCountTowardsLimit() {
        List<String> input = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            input.add("Skill " + i);
        }
        input.add("skill 1");
        input.add("SKILL 12");

        List<String> cleaned = ChipLists.clean(input, 12, "skills");

        assertThat(cleaned).hasSize(12).contains("Skill 1", "Skill 12").doesNotContain("skill 1", "SKILL 12");
    }

    @Test
    void stillRejectsMoreThanLimitDistinctValues() {
        List<String> input = new ArrayList<>();
        for (int i = 1; i <= 13; i++) {
            input.add("Skill " + i);
        }

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> ChipLists.clean(input, 12, "skills"));

        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
