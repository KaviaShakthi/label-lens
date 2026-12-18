package com.labellens.label_lens_backend.profile;

import com.labellens.label_lens_backend.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Profile of the authenticated user only; there is no endpoint that accepts another user's id. */
@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping
    public ProfileDto get(@AuthenticationPrincipal AuthenticatedUser user) {
        return profileService.get(user.id());
    }

    @PutMapping
    public ProfileDto update(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody ProfileDto dto) {
        return profileService.update(user.id(), dto);
    }

    @DeleteMapping
    public ProfileDto clear(@AuthenticationPrincipal AuthenticatedUser user) {
        return profileService.clear(user.id());
    }
}
