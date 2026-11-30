package com.github.novotnyr.idea.jwt.core;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.SignatureVerificationException;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.github.novotnyr.idea.jwt.hs256.HS256SignatureVerificationContext;
import com.github.novotnyr.idea.jwt.hs384.HS384SignatureVerificationContext;
import com.github.novotnyr.idea.jwt.validation.UnknownAlgorithmException;
import org.junit.Test;

import static org.junit.Assert.assertThrows;

public class AlgorithmResolverTest {
    @Test(expected = UnknownAlgorithmException.class)
    public void testUnsupportedAlgorithm() {
        AlgorithmResolver algorithmResolver = new AlgorithmResolver();
        algorithmResolver.resolveForSigning("ABC123_IS_UNSUPPORTED", null);
    }

    @Test
    public void verificationUsesSeparateHS256Context() {
        String secret = "shared secret";
        DecodedJWT jwt = JWT.decode(JWT.create().sign(Algorithm.HMAC256(secret)));

        new AlgorithmResolver().resolveForVerification(jwt.getAlgorithm(),
                new HS256SignatureVerificationContext(secret)).verify(jwt);
    }

    @Test
    public void verificationUsesSeparateHS384Context() {
        String secret = "shared secret";
        DecodedJWT jwt = JWT.decode(JWT.create().sign(Algorithm.HMAC384(secret)));

        new AlgorithmResolver().resolveForVerification(jwt.getAlgorithm(),
                new HS384SignatureVerificationContext(secret)).verify(jwt);
    }

    @Test
    public void verificationRejectsWrongHS256Credential() {
        DecodedJWT jwt = JWT.decode(JWT.create().sign(Algorithm.HMAC256("shared secret")));

        assertThrows(SignatureVerificationException.class, () -> new AlgorithmResolver()
                .resolveForVerification(jwt.getAlgorithm(), new HS256SignatureVerificationContext("wrong secret"))
                .verify(jwt));
    }

    @Test(expected = UnknownAlgorithmException.class)
    public void verificationRejectsMismatchedHmacContext() {
        new AlgorithmResolver().resolveForVerification("HS256", new HS384SignatureVerificationContext("shared secret"));
    }
}