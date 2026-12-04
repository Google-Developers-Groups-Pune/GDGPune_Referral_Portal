package com.referralportal.service;

import com.referralportal.common.ChipLists;
import com.referralportal.repository.ProfileRepository;
import com.referralportal.user.CurrentUser;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import static com.referralportal.dto.ProfileDtos.ProfileInput;
import static com.referralportal.dto.ProfileDtos.ProfileView;

@Service
public class ProfileService {

    private static final Set<String> LEVELS = Set.of("student", "fresher", "1-3", "3-6", "6+");
    /** Distinct skills (case-insensitive) a profile may list. Keep in step with MAX_SKILLS in Profile.tsx. */
    static final int MAX_SKILLS = 20;

    @Autowired
    private UserService users;
    @Autowired
    private ProfileRepository profiles;

    public ProfileView get(Authentication auth) {
        CurrentUser user = users.current(auth);
        return profiles.findByUserId(user.id());
    }

    public Map<String, Boolean> save(Authentication auth, ProfileInput input) {
        CurrentUser user = users.current(auth);
        if (!LEVELS.contains(input.experienceLevel())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Pick an experience level.");
        }
        List<String> skills = ChipLists.clean(input.skills(), MAX_SKILLS, "skills");
        List<String> roles = ChipLists.clean(input.rolesWanted(), 6, "roles");
        profiles.save(user.id(), input, skills, roles);
        return Map.of("saved", true);
    }
}
