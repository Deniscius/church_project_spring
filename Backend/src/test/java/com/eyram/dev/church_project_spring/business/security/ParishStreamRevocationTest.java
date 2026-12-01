package com.eyram.dev.church_project_spring.business.security;

import com.eyram.dev.church_project_spring.business.service.desktop.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

class ParishStreamRevocationTest {
    @AfterEach void clear(){SecurityContextHolder.clearContext();}
    @Test void revokedStreamIsRemovedBeforeAnyFurtherRevisionRead() throws Exception {
        var revisions=mock(DesktopRevisionService.class);
        var stamps=mock(AuthenticationStampService.class);
        var user=mock(UserDetailsImpl.class);
        var id=UUID.randomUUID(); var parish=UUID.randomUUID();
        when(user.getPublicId()).thenReturn(id);
        when(user.getTokenVersion()).thenReturn(1L);
        when(stamps.currentVersion(id)).thenReturn(2L);
        when(revisions.revision(parish)).thenReturn("initial");
        var streams=new ParishChangeStreams(revisions,stamps);
        streams.start();
        streams.open(parish,new UsernamePasswordAuthenticationToken(user,null,List.of()));
        var previous=SecurityContextHolder.getContext();
        streams.publish(); streams.publish();
        verify(stamps,times(1)).currentVersion(id);
        verify(revisions,times(1)).revision(parish);
        assertThat(SecurityContextHolder.getContext()).isSameAs(previous);
    }
    @Test void validStreamStillPublishesAndRestoresThreadAuthentication() throws Exception {
        var revisions=mock(DesktopRevisionService.class);
        var stamps=mock(AuthenticationStampService.class);
        var user=mock(UserDetailsImpl.class);
        var id=UUID.randomUUID(); var parish=UUID.randomUUID();
        when(user.getPublicId()).thenReturn(id);
        when(user.getTokenVersion()).thenReturn(1L);
        when(stamps.currentVersion(id)).thenReturn(1L);
        when(revisions.revision(parish)).thenReturn("initial","updated");
        var streams=new ParishChangeStreams(revisions,stamps);
        streams.start();
        streams.open(parish,new UsernamePasswordAuthenticationToken(user,null,List.of()));
        streams.publish(); streams.publish();
        verify(stamps,times(2)).currentVersion(id);
        verify(revisions,times(3)).revision(parish);
    }
}
