package com.eyram.dev.church_project_spring.business.controller;

import com.eyram.dev.church_project_spring.business.DTO.request.ChangePasswordRequest;
import com.eyram.dev.church_project_spring.business.DTO.request.EmailChangeRequest;
import com.eyram.dev.church_project_spring.business.DTO.request.EmailCodeRequest;
import com.eyram.dev.church_project_spring.business.DTO.request.ProfileUpdateRequest;
import com.eyram.dev.church_project_spring.business.DTO.response.UserResponse;
import com.eyram.dev.church_project_spring.business.service.EnhancedUserService;
import com.eyram.dev.church_project_spring.business.service.email.EmailConfirmationService;
import com.eyram.dev.church_project_spring.business.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Libre-service du compte connecté. L'identifiant cible n'est jamais reçu du
 * client : il provient du contexte de sécurité, ce qui garantit qu'un
 * utilisateur ne peut modifier que ses propres informations.
 */
@Slf4j
@RestController
@RequestMapping("/admin/profile")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class ProfileController {

    private final EnhancedUserService userService;
    private final EmailConfirmationService emailConfirmationService;

    @GetMapping
    public ResponseEntity<UserResponse> me() {
        return ResponseEntity.ok(
                userService.getUserByPublicId(SecurityUtils.getCurrentUserPublicId())
        );
    }

    @PutMapping
    public ResponseEntity<UserResponse> updateMe(@Valid @RequestBody ProfileUpdateRequest request) {
        return ResponseEntity.ok(
                userService.updateOwnProfile(SecurityUtils.getCurrentUserPublicId(), request)
        );
    }

    /** Envoie un code à la nouvelle adresse ; rien ne change avant sa confirmation. */
    @PostMapping("/email")
    public ResponseEntity<EmailConfirmationService.Sent> changeMyEmail(@Valid @RequestBody EmailChangeRequest request) {
        return ResponseEntity.ok(
                emailConfirmationService.sendToUser(SecurityUtils.getCurrentUserPublicId(), request.email())
        );
    }

    @PostMapping("/email/confirm")
    public ResponseEntity<UserResponse> confirmMyEmail(@Valid @RequestBody EmailCodeRequest request) {
        return ResponseEntity.ok(
                emailConfirmationService.confirmUser(SecurityUtils.getCurrentUserPublicId(), request.code())
        );
    }

    @PutMapping("/password")
    public ResponseEntity<Void> changeMyPassword(@Valid @RequestBody ChangePasswordRequest request) {
        userService.changeOwnPassword(SecurityUtils.getCurrentUserPublicId(), request);
        return ResponseEntity.noContent().build();
    }
}
