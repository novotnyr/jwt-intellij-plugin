package com.github.novotnyr.idea.jwt;

/** Credentials used to sign a JWT. */
public interface SignatureContext {
    SignatureContext EMPTY = () -> true;

    boolean isEmpty();
}
