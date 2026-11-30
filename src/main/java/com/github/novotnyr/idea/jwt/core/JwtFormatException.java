package com.github.novotnyr.idea.jwt.core;

import com.auth0.jwt.exceptions.JWTDecodeException;

import java.util.Objects;

public class JwtFormatException extends JWTDecodeException {
    private final JwtFormatIssue issue;

    public JwtFormatException(JwtFormatIssue issue) {
        super(Objects.requireNonNull(issue).message());
        this.issue = issue;
    }

    public JwtFormatException(JwtFormatIssue issue, Throwable cause) {
        super(Objects.requireNonNull(issue).message(), cause);
        this.issue = issue;
    }

    public JwtFormatIssue issue() {
        return this.issue;
    }
}