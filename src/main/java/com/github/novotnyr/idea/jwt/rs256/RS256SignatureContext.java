package com.github.novotnyr.idea.jwt.rs256;

import com.github.novotnyr.idea.jwt.SignatureContext;

import java.security.interfaces.RSAPrivateKey;
import java.util.Objects;

public record RS256SignatureContext(RSAPrivateKey privateKey) implements SignatureContext {
    public RS256SignatureContext {
        Objects.requireNonNull(privateKey);
    }

    @Override
    public boolean isEmpty() {
        return false;
    }
}
