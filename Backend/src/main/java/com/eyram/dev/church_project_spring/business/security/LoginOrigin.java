package com.eyram.dev.church_project_spring.business.security;

import com.eyram.dev.church_project_spring.business.config.JwtProperties;
import com.eyram.dev.church_project_spring.business.security.jwt.AuthCookieService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

/**
 * D'où vient un essai de connexion : un appareil où cette personne s'est déjà connectée, reconnu par un cookie
 * signé, sinon une simple adresse. Le cookie ne donne aucun accès.
 */
@Component
public class LoginOrigin {
    record Origin(String id, boolean known) {}

    private final ClientAddress addresses;
    private final AuthCookieService cookies;
    private final SecretKeySpec key;

    public LoginOrigin(ClientAddress addresses, AuthCookieService cookies, JwtProperties properties) {
        this.addresses = addresses;
        this.cookies = cookies;
        this.key = new SecretKeySpec(("appareil:" + properties.secret()).getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    Origin current(String username) {
        ServletRequestAttributes web = web();
        if (web == null) return new Origin("local", false);
        String device = device(web.getRequest(), username);
        return device != null ? new Origin("appareil:" + device, true)
                : new Origin("adresse:" + addresses.of(web.getRequest()), false);
    }

    void remember(String username) {
        ServletRequestAttributes web = web();
        if (web == null || web.getResponse() == null || device(web.getRequest(), username) != null) return;
        String device = UUID.randomUUID().toString();
        cookies.writeDeviceCookie(web.getResponse(), cookieName(username), device + "." + sign(device, username));
    }

    private String device(HttpServletRequest request, String username) {
        if (request.getCookies() == null) return null;
        String name = cookieName(username);
        for (Cookie cookie : request.getCookies()) {
            if (!name.equals(cookie.getName()) || cookie.getValue() == null) continue;
            int dot = cookie.getValue().indexOf('.');
            if (dot != 36) continue;
            String device = cookie.getValue().substring(0, dot);
            if (MessageDigest.isEqual(sign(device, username).getBytes(StandardCharsets.US_ASCII),
                    cookie.getValue().substring(dot + 1).getBytes(StandardCharsets.UTF_8))) return device;
        }
        return null;
    }

    /** Un nom par compte : plusieurs secrétaires se partagent souvent le même ordinateur. */
    private String cookieName(String username) {
        return "MS_AP_" + sign("nom", username).substring(0, 12);
    }

    private String sign(String device, String username) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal((device + "|" + username).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ServletRequestAttributes web() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes web ? web : null;
    }
}
