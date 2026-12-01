package com.github.novotnyr.idea.jwt.core;

import com.auth0.jwt.exceptions.JWTDecodeException;

import java.util.Objects;

public class JwtFormatException extends JWTDecodeException {
    private final JwtProblem problem;

    public JwtFormatException(JwtProblem.Segment segment, JwtProblem.Reason reason) {
        this(new JwtProblem(segment, reason));
    }

    public JwtFormatException(JwtProblem.Segment segment, JwtProblem.Reason reason, Throwable cause) {
        this(new JwtProblem(segment, reason), cause);
    }

    public JwtFormatException(JwtProblem problem) {
        super(Objects.requireNonNull(problem).message());
        this.problem = problem;
    }

    public JwtFormatException(JwtProblem problem, Throwable cause) {
        super(Objects.requireNonNull(problem).message(), cause);
        this.problem = problem;
    }

    public JwtProblem problem() {
        return this.problem;
    }
}