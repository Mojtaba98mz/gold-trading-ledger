package io.github.mojtaba98mz.ledger.trade;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.stream.Collectors;

final class RequestFingerprint {

    private RequestFingerprint() {
    }

    static String of(Object... fields) {
        String canonical = Arrays.stream(fields)
                .map(f -> f instanceof BigDecimal d ? d.stripTrailingZeros().toPlainString() : String.valueOf(f))
                .collect(Collectors.joining("|"));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
