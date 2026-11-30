package com.github.novotnyr.idea.jwt.rs256;

import com.github.novotnyr.idea.jwt.SignatureVerificationContext;

import java.security.interfaces.RSAPublicKey;
import java.util.Objects;

public record RS256SignatureVerificationContext(RSAPublicKey publicKey) implements SignatureVerificationContext {
    public RS256SignatureVerificationContext {
        Objects.requireNonNull(publicKey);
    }

    @Override
    public boolean isEmpty() {
        return false;
    }
}