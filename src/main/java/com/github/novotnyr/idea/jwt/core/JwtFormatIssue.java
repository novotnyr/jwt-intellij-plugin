package com.github.novotnyr.idea.jwt.core;

import java.util.Objects;

public record JwtFormatIssue(Segment segment, Reason reason, String algorithm, int expectedSignatureLength) {
    public JwtFormatIssue {
        Objects.requireNonNull(segment);
        Objects.requireNonNull(reason);
    }

    public JwtFormatIssue(Segment segment, Reason reason) {
        this(segment, reason, null, 0);
    }

    public static JwtFormatIssue invalidSignatureLength(String algorithm, int expectedLength) {
        return new JwtFormatIssue(Segment.SIGNATURE, Reason.INVALID_SIGNATURE_LENGTH, algorithm, expectedLength);
    }

    public String message() {
        return switch (this.reason) {
            case WRONG_PART_COUNT -> "Expected three dot-separated JWT parts.";
            case INVALID_BASE64URL -> this.segmentName() + " is not valid unpadded Base64URL.";
            case INVALID_UTF8 -> this.segmentName() + " is not valid UTF-8.";
            case INVALID_JSON -> this.segmentName() + " is not valid JSON.";
            case NOT_JSON_OBJECT -> this.segmentName() + " is not a single JSON object.";
            case MISSING_SIGNATURE -> "Signature is missing.";
            case INVALID_SIGNATURE_LENGTH -> this.algorithm + " signature must decode to " +
                    this.expectedSignatureLength + " bytes.";
        };
    }

    private String segmentName() {
        return switch (this.segment) {
            case HEADER -> "Header";
            case PAYLOAD -> "Payload";
            case SIGNATURE -> "Signature";
            case STRUCTURE -> "JWT";
        };
    }

    public enum Segment {
        STRUCTURE,
        HEADER,
        PAYLOAD,
        SIGNATURE
    }

    public enum Reason {
        WRONG_PART_COUNT,
        INVALID_BASE64URL,
        INVALID_UTF8,
        INVALID_JSON,
        NOT_JSON_OBJECT,
        MISSING_SIGNATURE,
        INVALID_SIGNATURE_LENGTH
    }
}