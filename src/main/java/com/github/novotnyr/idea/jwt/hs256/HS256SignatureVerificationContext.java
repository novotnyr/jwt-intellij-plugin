package com.github.novotnyr.idea.jwt.hs256;

import com.github.novotnyr.idea.jwt.SignatureVerificationContext;

public record HS256SignatureVerificationContext(String secret) implements SignatureVerificationContext {
    @Override
    public boolean isEmpty() {
        return this.secret == null || this.secret.isEmpty();
    }
}