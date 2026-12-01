package com.eyram.dev.church_project_spring.business.service.impl;

import com.eyram.dev.church_project_spring.business.DTO.request.ParoisseAccessRequest;
import com.eyram.dev.church_project_spring.business.entities.*;
import com.eyram.dev.church_project_spring.business.enums.RoleParoisse;
import com.eyram.dev.church_project_spring.business.mappers.ParoisseAccessMapper;
import com.eyram.dev.church_project_spring.business.repositories.*;
import com.eyram.dev.church_project_spring.audit.AdministrativeAuditService;
import com.eyram.dev.church_project_spring.business.utils.exception.AlreadyExistException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ParoisseAccessAuditTest {
    @Mock AdministrativeAuditService auditService;
    @Mock ParoisseAccessRepository paroisseAccessRepository;
    @Mock UserRepository userRepository;
    @Mock ParoisseRepository paroisseRepository;
    @Mock ParoisseAccessMapper paroisseAccessMapper;
    @InjectMocks ParoisseAccessServiceImpl service;

    private ParoisseAccessRequest request() {
        var user = new User();
        user.setPublicId(UUID.randomUUID());
        user.setIsGlobal(false);
        user.setIsActive(true);
        var parish = new Paroisse();
        parish.setPublicId(UUID.randomUUID());
        parish.setIsActive(true);
        when(userRepository.findByPublicIdAndStatusDelFalse(user.getPublicId())).thenReturn(Optional.of(user));
        when(paroisseRepository.findByPublicIdAndStatusDelFalse(parish.getPublicId())).thenReturn(Optional.of(parish));
        return new ParoisseAccessRequest(user.getPublicId(), parish.getPublicId(), RoleParoisse.SECRETAIRE, true);
    }

    @Test
    void successfulGrantRecordsTargetParishUserAndRole() {
        var request = request();
        var access = new ParoisseAccess();
        access.setPublicId(UUID.randomUUID());
        when(paroisseAccessMapper.dtoToModel(request)).thenReturn(access);
        when(paroisseAccessRepository.save(access)).thenReturn(access);

        service.create(request);

        verify(auditService).record(AdministrativeAuditService.PARISH_ACCESS_GRANTED, "PARISH_ACCESS",
                access.getPublicId(), request.paroissePublicId(),
                "user=" + request.userPublicId() + "; role=SECRETAIRE; active=true");
    }

    @Test
    void rejectedGrantDoesNotEmitSuccessEvent() {
        var request = request();
        when(paroisseAccessRepository.existsByUserAndParoisseAndStatusDelFalse(any(), any())).thenReturn(true);

        assertThrows(AlreadyExistException.class, () -> service.create(request));

        verifyNoInteractions(auditService);
        verify(paroisseAccessRepository, never()).save(any());
    }

    @Test
    void auditFailureIsNotSilentlyIgnored() {
        var request = request();
        var access = new ParoisseAccess();
        access.setPublicId(UUID.randomUUID());
        when(paroisseAccessMapper.dtoToModel(request)).thenReturn(access);
        when(paroisseAccessRepository.save(access)).thenReturn(access);
        doThrow(new IllegalStateException("audit unavailable"))
                .when(auditService).record(anyString(), anyString(), any(), any(), anyString());

        assertThrows(IllegalStateException.class, () -> service.create(request));
    }
}
