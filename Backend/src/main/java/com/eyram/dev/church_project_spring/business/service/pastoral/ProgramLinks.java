package com.eyram.dev.church_project_spring.business.service.pastoral;

import com.eyram.dev.church_project_spring.business.config.JwtProperties;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import java.util.function.ToIntFunction;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Lien personnel d'un responsable de groupe. Il se recalcule : la paroisse peut le redonner sans le conserver.
 * Le numéro de lien entre dans la signature ; l'augmenter ferme le lien précédent.
 */
@Component
class ProgramLinks {
    private static final int SIGNATURE = 20;
    private final SecretKeySpec key;

    ProgramLinks(JwtProperties jwt) {
        try {
            var secret = MessageDigest.getInstance("SHA-256").digest(("programme-groupe:" + jwt.secret()).getBytes(StandardCharsets.UTF_8));
            this.key = new SecretKeySpec(secret, "HmacSHA256");
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private byte[] sign(UUID program, int number) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return Arrays.copyOf(mac.doFinal((program + ":" + number).getBytes(StandardCharsets.UTF_8)), SIGNATURE);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }

    String token(UUID program, int number) {
        var bytes = ByteBuffer.allocate(16 + SIGNATURE).putLong(program.getMostSignificantBits()).putLong(program.getLeastSignificantBits()).put(sign(program, number)).array();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** number : numéro du lien en cours pour ce programme, 0 s'il n'y en a pas. */
    Optional<UUID> read(String token, ToIntFunction<UUID> number) {
        byte[] bytes;
        try {
            bytes = Base64.getUrlDecoder().decode(token == null ? "" : token.strip());
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
        if (bytes.length != 16 + SIGNATURE) return Optional.empty();
        var buffer = ByteBuffer.wrap(bytes);
        var program = new UUID(buffer.getLong(), buffer.getLong());
        int current = number.applyAsInt(program);
        boolean valid = MessageDigest.isEqual(sign(program, current), Arrays.copyOfRange(bytes, 16, bytes.length));
        return valid && current > 0 ? Optional.of(program) : Optional.empty();
    }
}
