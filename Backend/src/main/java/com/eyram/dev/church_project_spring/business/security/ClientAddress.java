package com.eyram.dev.church_project_spring.business.security;

import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Adresse du visiteur. Le début de X-Forwarded-For est écrit par le visiteur lui-même : en ligne, on lit
 * donc l'en-tête que le proxy de l'hébergeur remplace à chaque requête ({@code app.client-ip-header}).
 */
@Component
public class ClientAddress {
    private final String trustedHeader;

    public ClientAddress(@Value("${app.client-ip-header:}") String trustedHeader) {
        this.trustedHeader = trustedHeader == null ? "" : trustedHeader.trim();
    }

    public String of(HttpServletRequest request) {
        String fromProxy = trustedHeader.isEmpty() ? null : address(request.getHeader(trustedHeader));
        if (fromProxy != null) return fromProxy;
        return request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
    }

    /** N'accepte qu'une adresse IP écrite en chiffres : aucune recherche DNS. */
    private static String address(String value) {
        if (value == null || !value.trim().matches("[0-9a-fA-F:.]{3,45}")) return null;
        String text = value.trim();
        if (!text.contains(":") && !text.matches("\\d{1,3}(\\.\\d{1,3}){3}")) return null;
        try {
            return InetAddress.getByName(text).getHostAddress();
        } catch (UnknownHostException notAnAddress) {
            return null;
        }
    }
}
