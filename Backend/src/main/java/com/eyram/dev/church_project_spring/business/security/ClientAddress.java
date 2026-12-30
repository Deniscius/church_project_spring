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

    /** Un abonné IPv6 reçoit des milliards d'adresses commençant par les mêmes 64 bits : elles comptent pour une. */
    private static String group(InetAddress address) throws UnknownHostException {
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) return address.getHostAddress();
        java.util.Arrays.fill(bytes, 8, 16, (byte) 0);
        return InetAddress.getByAddress(bytes).getHostAddress() + "/64";
    }

    /** N'accepte qu'une adresse IP écrite en chiffres : aucune recherche DNS. */
    private static String address(String value) {
        if (value == null || !value.trim().matches("[0-9a-fA-F:.]{3,45}")) return null;
        String text = value.trim();
        if (!text.contains(":") && !text.matches("\\d{1,3}(\\.\\d{1,3}){3}")) return null;
        try {
            return group(InetAddress.getByName(text));
        } catch (UnknownHostException notAnAddress) {
            return null;
        }
    }
}
