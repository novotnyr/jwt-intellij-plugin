package com.github.novotnyr.idea.jwt;

public interface SignatureVerificationContext {
    SignatureVerificationContext EMPTY = () -> true;

    boolean isEmpty();
}