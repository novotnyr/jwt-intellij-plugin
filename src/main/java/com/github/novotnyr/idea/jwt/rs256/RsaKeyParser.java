package com.github.novotnyr.idea.jwt.rs256;

import com.github.novotnyr.idea.jwt.SignatureContextException;
import com.github.novotnyr.idea.jwt.SignatureContext;
import com.github.novotnyr.idea.jwt.SignatureVerificationContext;

import static com.github.novotnyr.idea.jwt.rs256.RsaKeyValidationException.Field.PRIVATE;
import static com.github.novotnyr.idea.jwt.rs256.RsaKeyValidationException.Field.PUBLIC;

public final class RsaKeyParser {
    private RsaKeyParser() {
    }

    /**
     * Parses only the public key field, including literal newline escapes from pasted keys.
     *
     * @throws RsaKeyValidationException if the field contains an invalid key
     */
    public static SignatureVerificationContext parseForVerification(String publicKeyText) {
        if (publicKeyText == null || publicKeyText.isEmpty()) {
            return SignatureVerificationContext.EMPTY;
        }
        try {
            return new RS256SignatureVerificationContext(
                    RsaUtils.getPublicKey(RsaUtils.sanitizeWhitespace(publicKeyText)));
        } catch (SignatureContextException e) {
            throw new RsaKeyValidationException(PUBLIC, e);
        }
    }

    /**
     * Parses only the private key field, including literal newline escapes from pasted keys.
     *
     * @throws RsaKeyValidationException if the field contains an invalid key
     */
    public static SignatureContext parseForSigning(String privateKeyText) {
        if (privateKeyText == null || privateKeyText.isEmpty()) {
            return SignatureContext.EMPTY;
        }
        try {
            return new RS256SignatureContext(RsaUtils.getPrivateKey(RsaUtils.sanitizeWhitespace(privateKeyText)));
        } catch (SignatureContextException e) {
            throw new RsaKeyValidationException(PRIVATE, e);
        }
    }
}
