package com.github.novotnyr.idea.jwt.core;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTDecodeException;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.github.novotnyr.idea.jwt.validation.ClaimError;
import org.junit.Test;

import java.math.BigInteger;
import java.nio.charset.Charset;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class JwtDecoderTest {
    private static final String HEADER = "{\"alg\":\"HS256\"}";

    private final JwtDecoder decoder = new JwtDecoder();

    @Test
    public void invalidTimestampsKeepTheirOriginalValuesAlongsideClaimErrors() {
        String encoded = token("{\"iat\":\"yes\",\"exp\":{\"value\":1},\"nbf\":false}");
        JsonWebToken result = this.decoder.decode(encoded);
        DecodedJWT jwt = result.decodedJwt();

        assertEquals(encoded, jwt.getToken());
        assertEquals(encoded.split("\\.")[1], jwt.getPayload());
        assertFalse(jwt.getClaim("iat").isNull());
        assertEquals("yes", jwt.getClaim("iat").asString());
        assertEquals("yes", jwt.getClaims().get("iat").asString());
        assertNull(jwt.getIssuedAt());
        assertEquals(Map.of("value", BigInteger.ONE), jwt.getClaim("exp").asMap());
        assertEquals(Boolean.FALSE, jwt.getClaim("nbf").asBoolean());
        assertEquals(List.of("exp", "nbf", "iat"),
                result.errors().claimErrors().stream().map(ClaimError::getClaim).toList());
        assertFalse(result.errors().hasSignatureError());
    }

    @Test
    public void explicitNullIsReportedAndMissingTimestampIsAllowed() {
        JsonWebToken result = this.decoder.decode(token("{\"iat\":null}"));

        assertTrue(result.decodedJwt().getClaim("iat").isNull());
        assertFalse(result.decodedJwt().getClaim("iat").isMissing());
        assertTrue(result.decodedJwt().getClaim("nbf").isMissing());
        assertEquals(List.of("iat"), result.errors().claimErrors().stream().map(ClaimError::getClaim).toList());
    }

    @Test
    public void validTokenKeepsTypedHeaderAndPayloadClaims() {
        String encoded = JWT.create()
                .withKeyId("key")
                .withIssuer("issuer")
                .withAudience("one", "two")
                .withIssuedAt(Instant.EPOCH)
                .sign(Algorithm.HMAC256("secret"));
        JsonWebToken result = this.decoder.decode(encoded);
        DecodedJWT jwt = result.decodedJwt();

        assertEquals("HS256", jwt.getAlgorithm());
        assertEquals("key", jwt.getKeyId());
        assertEquals("key", jwt.getHeaderClaim("kid").asString());
        assertEquals("issuer", jwt.getIssuer());
        assertEquals(List.of("one", "two"), jwt.getAudience());
        assertEquals(Instant.EPOCH, jwt.getIssuedAtAsInstant());
        assertTrue(result.errors().claimErrors().isEmpty());
    }

    @Test
    public void invalidPayloadSyntaxStillFailsDecoding() {
        assertThrows(JWTDecodeException.class, () -> this.decoder.decode(token("[]")));
        assertThrows(JWTDecodeException.class, () -> this.decoder.decode(token("{")));
    }

    @Test
    public void rejectsNullAndNonObjectHeaders() {
        assertHeaderError("", "Header is not a single JSON object.");
        assertHeaderError(encode("null"), "Header is not a single JSON object.");
        assertHeaderError(encode("[]"), "Header is not a single JSON object.");
    }

    @Test
    public void rejectsMalformedAndTrailingHeaderContent() {
        assertHeaderError(encode("{"), "Header is not valid JSON.");
        assertHeaderError(encode("{} {}"), "Header is not valid JSON.");
        assertHeaderError(encode("{} trailing"), "Header is not valid JSON.");
    }

    @Test
    public void rejectsInvalidBase64UrlHeader() {
        assertHeaderError("%%", "Header is not valid unpadded Base64URL.");
    }

    @Test
    public void decodesUnicodeInHeaderAndPayload() {
        String header = encode("{\"alg\":\"HS256\",\"kid\":\"kľúč\"}");
        String payload = encode("{\"sub\":\"Žofia 🌍\"}");
        DecodedJWT jwt = this.decoder.decode(header + "." + payload + ".c2ln").decodedJwt();

        assertEquals("kľúč", jwt.getKeyId());
        assertEquals("Žofia 🌍", jwt.getSubject());
    }

    @Test
    public void rejectsUtf16AndUtf32Segments() {
        String header = encode(HEADER);
        String payload = encode("{}");
        for (Charset charset : List.of(StandardCharsets.UTF_16LE, Charset.forName("UTF-32BE"))) {
            String nonUtf8Header = encode(HEADER.getBytes(charset));
            String nonUtf8Payload = encode("{}".getBytes(charset));
            assertThrows("Header encoded as " + charset, JWTDecodeException.class,
                    () -> this.decoder.decode(nonUtf8Header + "." + payload + ".c2ln"));
            assertThrows("Payload encoded as " + charset, JWTDecodeException.class,
                    () -> this.decoder.decode(header + "." + nonUtf8Payload + ".c2ln"));
        }
    }

    @Test
    public void rejectsMalformedUtf8InsideAStringClaim() {
        byte[] payload = "{\"sub\":\"?\"}".getBytes(StandardCharsets.UTF_8);
        payload[payload.length - 3] = (byte) 0x80; // Continuation byte without a leading byte.
        String encoded = encode(HEADER) + "." + encode(payload) + ".c2ln";

        JwtFormatException error = assertThrows(JwtFormatException.class, () -> this.decoder.decode(encoded));
        assertEquals(JwtProblem.Segment.PAYLOAD, error.problem().segment());
        assertEquals(JwtProblem.Reason.INVALID_UTF8, error.problem().reason());
        assertTrue(error.getCause() instanceof CharacterCodingException);
    }

    @Test
    public void reportsWrongPartCountBeforeAttemptingSegmentDecoding() {
        for (String token : List.of("%%.%%", "%%.%%.%%.%%")) {
            JwtFormatException error = assertThrows(JwtFormatException.class, () -> this.decoder.decode(token));
            assertEquals(JwtProblem.Segment.STRUCTURE, error.problem().segment());
            assertEquals(JwtProblem.Reason.WRONG_PART_COUNT, error.problem().reason());
            assertEquals("Expected three dot-separated JWT parts.", error.getMessage());
        }
    }

    @Test
    public void rejectsPaddingInHeaderAndPayloadAndClassifiesSignaturePadding() {
        String header = encode(HEADER);
        String payload = encode("{}");

        assertFormatError(header + "=." + payload + "." + encode(new byte[32]),
                JwtProblem.Segment.HEADER, JwtProblem.Reason.INVALID_BASE64URL);
        assertFormatError(header + "." + payload + "=." + encode(new byte[32]),
                JwtProblem.Segment.PAYLOAD, JwtProblem.Reason.INVALID_BASE64URL);

        JwtProblem signatureProblem = this.decoder.parse(header + "." + payload + "." + encode(new byte[32]) + "=")
                .signatureProblem();
        assertEquals(JwtProblem.Segment.SIGNATURE, signatureProblem.segment());
        assertEquals(JwtProblem.Reason.INVALID_BASE64URL, signatureProblem.reason());
    }

    @Test
    public void classifiesInvalidBase64UrlAndJsonFailuresBySegment() {
        assertFormatError("%%." + encode("{}") + "." + encode(new byte[32]),
                JwtProblem.Segment.HEADER, JwtProblem.Reason.INVALID_BASE64URL);
        assertFormatError(encode(HEADER) + ".A." + encode(new byte[32]),
                JwtProblem.Segment.PAYLOAD, JwtProblem.Reason.INVALID_BASE64URL);

        assertFormatError(encode(HEADER) + "." + encode(new byte[]{(byte) 0x80}) + "." + encode(new byte[32]),
                JwtProblem.Segment.PAYLOAD, JwtProblem.Reason.INVALID_UTF8);
        assertFormatError(encode(HEADER) + "." + encode("{") + "." + encode(new byte[32]),
                JwtProblem.Segment.PAYLOAD, JwtProblem.Reason.INVALID_JSON);
        assertFormatError(encode(HEADER) + "." + encode("[]") + "." + encode(new byte[32]),
                JwtProblem.Segment.PAYLOAD, JwtProblem.Reason.NOT_JSON_OBJECT);
        assertFormatError(encode(HEADER) + "." + encode("{} {}") + "." + encode(new byte[32]),
                JwtProblem.Segment.PAYLOAD, JwtProblem.Reason.INVALID_JSON);
    }

    @Test
    public void classifiesMissingAndWrongLengthHmacSignaturesWithoutVerifyingThem() {
        String header256 = encode("{\"alg\":\"HS256\"}");
        String header384 = encode("{\"alg\":\"HS384\"}");
        String payload = encode("{}");

        JwtProblem missing = this.decoder.parse(header256 + "." + payload + ".").signatureProblem();
        assertEquals(JwtProblem.Reason.MISSING_SIGNATURE, missing.reason());
        JwtProblem short256 = this.decoder.parse(header256 + "." + payload + "." + encode(new byte[31]))
                .signatureProblem();
        assertEquals(JwtProblem.Reason.INVALID_SIGNATURE_LENGTH, short256.reason());
        assertEquals(32, short256.expectedSignatureLength());
        JwtProblem short384 = this.decoder.parse(header384 + "." + payload + "." + encode(new byte[47]))
                .signatureProblem();
        assertEquals(48, short384.expectedSignatureLength());

        assertNull(this.decoder.parse(header256 + "." + payload + "." + encode(new byte[32]))
                .signatureProblem());
        assertNull(this.decoder.parse(header384 + "." + payload + "." + encode(new byte[48]))
                .signatureProblem());
    }

    @Test
    public void keepsReadableUnsupportedAlgorithmsAndEmptyNoneSignature() {
        String payload = encode("{}");
        ParsedJwt none = this.decoder.parse(encode("{\"alg\":\"none\"}") + "." + payload + ".");
        assertEquals("none", none.getAlgorithm());
        assertNull(none.signatureProblem());

        ParsedJwt unsupported = this.decoder.parse(encode("{\"alg\":\"PS256\"}") + "." + payload + "." + encode(new byte[]{1, 2}));
        assertEquals("PS256", unsupported.getAlgorithm());
        assertNull(unsupported.signatureProblem());
    }

    @Test
    public void preservesOriginalSegmentsAndReadableNumericPrecisionWithMalformedSignature() {
        String encodedHeader = encode(HEADER);
        String encodedPayload = encode("{\"large\":9007199254740993}");
        String token = encodedHeader + "." + encodedPayload + ".%";

        ParsedJwt parsed = this.decoder.parse(token);

        assertEquals(token, parsed.getToken());
        assertEquals(encodedHeader, parsed.getHeader());
        assertEquals(encodedPayload, parsed.getPayload());
        assertEquals(new BigInteger("9007199254740993"), parsed.payload().get("large").bigIntegerValue());
        assertEquals(JwtProblem.Reason.INVALID_BASE64URL, parsed.signatureProblem().reason());
    }

    private void assertFormatError(String token, JwtProblem.Segment segment, JwtProblem.Reason reason) {
        JwtFormatException error = assertThrows(JwtFormatException.class, () -> this.decoder.decode(token));
        assertEquals(segment, error.problem().segment());
        assertEquals(reason, error.problem().reason());
        assertEquals(error.problem().message(), error.getMessage());
    }

    private static String token(String payload) {
        return encode(HEADER) + "." + encode(payload) + ".c2ln";
    }

    private void assertHeaderError(String header, String message) {
        JWTDecodeException error = assertThrows(JWTDecodeException.class,
                () -> this.decoder.decode(header + "." + encode("{}") + ".c2ln"));
        assertEquals(message, error.getMessage());
    }

    private static String encode(String json) {
        return encode(json.getBytes(StandardCharsets.UTF_8));
    }

    private static String encode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
