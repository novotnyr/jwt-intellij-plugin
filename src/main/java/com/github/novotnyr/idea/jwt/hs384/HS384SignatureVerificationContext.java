package com.github.novotnyr.idea.jwt.hs384;

import com.github.novotnyr.idea.jwt.SignatureVerificationContext;

public record HS384SignatureVerificationContext(String secret) implements SignatureVerificationContext {
    @Override
    public boolean isEmpty() {
        return this.secret == null || this.secret.isEmpty();
    }
}