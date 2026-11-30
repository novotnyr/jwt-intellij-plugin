package com.github.novotnyr.idea.jwt.core;

import com.auth0.jwt.algorithms.Algorithm;
import com.github.novotnyr.idea.jwt.SecretNotSpecifiedException;
import com.github.novotnyr.idea.jwt.SignatureAlgorithm;
import com.github.novotnyr.idea.jwt.SignatureContext;
import com.github.novotnyr.idea.jwt.SignatureVerificationContext;
import com.github.novotnyr.idea.jwt.hs256.HS256SignatureContext;
import com.github.novotnyr.idea.jwt.hs256.HS256SignatureVerificationContext;
import com.github.novotnyr.idea.jwt.hs384.HS384SignatureContext;
import com.github.novotnyr.idea.jwt.hs384.HS384SignatureVerificationContext;
import com.github.novotnyr.idea.jwt.rs256.RS256SignatureContext;
import com.github.novotnyr.idea.jwt.rs256.RS256SignatureVerificationContext;
import com.github.novotnyr.idea.jwt.validation.UnknownAlgorithmException;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class AlgorithmResolver {
    public static final Logger logger = LoggerFactory.getLogger(Algorithm.class);

    @NotNull
    public Algorithm resolveForSigning(String algorithmName, SignatureContext signatureContext) {
        if (!SignatureAlgorithm.isSupported(algorithmName)) {
            throw new UnknownAlgorithmException(algorithmName);
        }
        if (signatureContext == null || signatureContext.isEmpty()) {
            throw new SecretNotSpecifiedException();
        }
        switch (algorithmName) {
            case SignatureAlgorithm.HS256: {
                if (signatureContext instanceof HS256SignatureContext) {
                    String secret = ((HS256SignatureContext) signatureContext).secret();
                    return Algorithm.HMAC256(secret);
                }
                throw new UnknownAlgorithmException(algorithmName);
            }
            case SignatureAlgorithm.HS384: {
                if (signatureContext instanceof HS384SignatureContext) {
                    String secret = ((HS384SignatureContext) signatureContext).secret();
                    return Algorithm.HMAC384(secret);
                }
                throw new UnknownAlgorithmException(algorithmName);
            }
            case SignatureAlgorithm.RS256: {
                if (signatureContext instanceof RS256SignatureContext) {
                    RS256SignatureContext signingContext = (RS256SignatureContext) signatureContext;
                    return Algorithm.RSA256(null, signingContext.privateKey());
                }
                throw new UnknownAlgorithmException(algorithmName);
            }
            default:
                throw new UnknownAlgorithmException(algorithmName);
        }
    }

    @NotNull
    public Algorithm resolveForVerification(String algorithmName, SignatureVerificationContext verificationContext) {
        if (!SignatureAlgorithm.isSupported(algorithmName)) {
            throw new UnknownAlgorithmException(algorithmName);
        }
        if (verificationContext == null || verificationContext.isEmpty()) {
            throw new SecretNotSpecifiedException();
        }
        switch (algorithmName) {
            case SignatureAlgorithm.HS256: {
                if (verificationContext instanceof HS256SignatureVerificationContext) {
                    String secret = ((HS256SignatureVerificationContext) verificationContext).secret();
                    return Algorithm.HMAC256(secret);
                }
                throw new UnknownAlgorithmException(algorithmName);
            }
            case SignatureAlgorithm.HS384: {
                if (verificationContext instanceof HS384SignatureVerificationContext) {
                    String secret = ((HS384SignatureVerificationContext) verificationContext).secret();
                    return Algorithm.HMAC384(secret);
                }
                throw new UnknownAlgorithmException(algorithmName);
            }
            case SignatureAlgorithm.RS256: {
                if (verificationContext instanceof RS256SignatureVerificationContext) {
                    RS256SignatureVerificationContext keyContext = (RS256SignatureVerificationContext) verificationContext;
                    return Algorithm.RSA256(keyContext.publicKey(), null);
                }
                throw new UnknownAlgorithmException(algorithmName);
            }
            default:
                throw new UnknownAlgorithmException(algorithmName);
        }
    }
}
