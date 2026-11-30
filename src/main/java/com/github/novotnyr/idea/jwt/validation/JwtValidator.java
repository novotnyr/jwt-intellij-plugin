package com.github.novotnyr.idea.jwt.validation;

import com.auth0.jwt.JWT;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.github.novotnyr.idea.jwt.SignatureVerificationContext;
import com.github.novotnyr.idea.jwt.core.Jwt;
import com.github.novotnyr.idea.jwt.core.JwtDecoder;

import java.time.Clock;
import java.util.List;

public class JwtValidator {
    private final JwtSignatureValidator signatureValidator = new JwtSignatureValidator();

    private final JwtClaimsValidator claimsValidator;

    public JwtValidator() {
        this(Clock.systemUTC());
    }

    public JwtValidator(Clock clock) {
        this.claimsValidator = new JwtClaimsValidator(clock);
    }

    public JwtErrors validateClaims(Jwt jwt) {
        return new JwtErrors(this.claimsValidator.validate(jwt.getDecodedJwt()), null);
    }

    public JwtErrors validate(Jwt jwt, SignatureVerificationContext verificationContext) {
        return validate(jwt.getDecodedJwt(), verificationContext);
    }

    /**
     * Validates the signature and the claim values exposed by the decoded token.
     * <p>
     * Timestamp comparisons use the precision retained by the decoder that produced the token.
     * {@link JWT#decode(String) Auth0's decoder} can round fractional seconds.
     * Use {@link Jwt#Jwt(String)} or {@link JwtDecoder#decode(String)} to retain
     * the precision of the original JSON numbers.
     */
    public JwtErrors validate(DecodedJWT jwt, SignatureVerificationContext verificationContext) {
        List<ClaimError> claimErrors = this.claimsValidator.validate(jwt);
        SignatureError signatureError = this.signatureValidator.validate(jwt, verificationContext).orElse(null);
        return new JwtErrors(claimErrors, signatureError);
    }
}
