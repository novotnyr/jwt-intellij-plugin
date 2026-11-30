package com.github.novotnyr.idea.jwt.core;

import com.auth0.jwt.exceptions.JWTDecodeException;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.novotnyr.idea.jwt.SignatureAlgorithm;
import com.github.novotnyr.idea.jwt.SignatureContext;
import com.github.novotnyr.idea.jwt.validation.JwtClaimsValidator;
import com.github.novotnyr.idea.jwt.validation.JwtErrors;
import com.github.novotnyr.idea.jwt.validation.JwtValidator;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Base64;
import java.util.Optional;

import static com.github.novotnyr.idea.jwt.core.JwtJson.MAPPER;

/** Decodes the original JWT claims and reports validation errors alongside them. */
public final class JwtDecoder {
    private static final ObjectReader JSON_READER = MAPPER.reader()
            .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private final JwtClaimsValidator claimsValidator;

    public JwtDecoder() {
        this(Clock.systemUTC());
    }

    public JwtDecoder(Clock clock) {
        this.claimsValidator = new JwtClaimsValidator(clock);
    }

    /**
     * Decodes the JWT and checks its timestamp claims using this decoder's clock.
     * Pass {@link JsonWebToken#decodedJwt()} and a signature context to
     * {@link JwtValidator#validate(DecodedJWT, SignatureContext)} to verify the signature
     * and reevaluate timestamp claims using the validator's clock.
     *
     * @param token the compact JWT
     * @return the decoded token and its timestamp claim errors
     * @throws JWTDecodeException if the token structure is invalid or its header or payload cannot be decoded
     */
    public JsonWebToken decode(String token) {
        ParsedJwt decoded = parse(token);
        return new JsonWebToken(decoded, new JwtErrors(this.claimsValidator.validate(decoded), null));
    }

    ParsedJwt parse(String token) {
        if (token == null) {
            throw new JwtFormatException(new JwtFormatIssue(
                    JwtFormatIssue.Segment.STRUCTURE, JwtFormatIssue.Reason.WRONG_PART_COUNT));
        }
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3) {
            throw new JwtFormatException(new JwtFormatIssue(
                    JwtFormatIssue.Segment.STRUCTURE, JwtFormatIssue.Reason.WRONG_PART_COUNT));
        }

        ObjectNode header = parseObject(parts[0], JwtFormatIssue.Segment.HEADER);
        ObjectNode payload = parsePayload(parts[1]);
        JwtFormatIssue signatureFormatIssue = parseSignatureIssue(parts[2], header.path("alg").asText(null));
        return new ParsedJwt(token, parts[0], parts[1], parts[2], header, payload,
                Optional.ofNullable(signatureFormatIssue));
    }

    /** Parses a Base64URL payload segment as JSON with full numeric precision. */
    public ObjectNode parsePayload(String encodedPayload) {
        return parseObject(encodedPayload, JwtFormatIssue.Segment.PAYLOAD);
    }

    private ObjectNode parseObject(String encoded, JwtFormatIssue.Segment segment) {
        if (!isUnpaddedBase64Url(encoded)) {
            throw new JwtFormatException(new JwtFormatIssue(segment, JwtFormatIssue.Reason.INVALID_BASE64URL));
        }
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(encoded);
            String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            if (JSON_READER.readTree(json) instanceof ObjectNode claims) {
                return claims;
            }
            throw new JwtFormatException(new JwtFormatIssue(segment, JwtFormatIssue.Reason.NOT_JSON_OBJECT));
        } catch (CharacterCodingException e) {
            throw new JwtFormatException(new JwtFormatIssue(segment, JwtFormatIssue.Reason.INVALID_UTF8), e);
        } catch (IOException e) {
            throw new JwtFormatException(new JwtFormatIssue(segment, JwtFormatIssue.Reason.INVALID_JSON), e);
        } catch (IllegalArgumentException e) {
            throw new JwtFormatException(new JwtFormatIssue(segment, JwtFormatIssue.Reason.INVALID_BASE64URL), e);
        }
    }

    private JwtFormatIssue parseSignatureIssue(String signature, String algorithm) {
        if (signature.isEmpty()) {
            return algorithm != null && !"none".equals(algorithm)
                    ? new JwtFormatIssue(JwtFormatIssue.Segment.SIGNATURE, JwtFormatIssue.Reason.MISSING_SIGNATURE)
                    : null;
        }
        if (!isUnpaddedBase64Url(signature)) {
            return new JwtFormatIssue(JwtFormatIssue.Segment.SIGNATURE, JwtFormatIssue.Reason.INVALID_BASE64URL);
        }

        byte[] decodedSignature;
        try {
            decodedSignature = Base64.getUrlDecoder().decode(signature);
        } catch (IllegalArgumentException e) {
            return new JwtFormatIssue(JwtFormatIssue.Segment.SIGNATURE, JwtFormatIssue.Reason.INVALID_BASE64URL);
        }
        int expectedLength = switch (algorithm == null ? "" : algorithm) {
            case SignatureAlgorithm.HS256 -> 32;
            case SignatureAlgorithm.HS384 -> 48;
            default -> 0;
        };
        return expectedLength > 0 && decodedSignature.length != expectedLength
                ? JwtFormatIssue.invalidSignatureLength(algorithm, expectedLength)
                : null;
    }

    private boolean isUnpaddedBase64Url(String encoded) {
        return encoded != null && encoded.chars().allMatch(character ->
                character >= 'A' && character <= 'Z' ||
                        character >= 'a' && character <= 'z' ||
                        character >= '0' && character <= '9' ||
                        character == '-' || character == '_');
    }
}
