package com.github.novotnyr.idea.jwt.rs256;

public record RsaKeyText(String publicKey, String privateKey) {
    public static final RsaKeyText EMPTY = new RsaKeyText("", "");

    public RsaKeyText {
        publicKey = publicKey == null ? "" : publicKey;
        privateKey = privateKey == null ? "" : privateKey;
    }
}