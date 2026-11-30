package com.github.novotnyr.idea.jwt.hs384;

import com.github.novotnyr.idea.jwt.SignatureContext;
import com.github.novotnyr.idea.jwt.SignatureVerificationContext;
import com.github.novotnyr.idea.jwt.core.UnsupportedSignatureContext;
import com.github.novotnyr.idea.jwt.ui.SecretPanelDelegatingDocumentAdapter;
import com.github.novotnyr.idea.jwt.ui.secretpanel.SecretPanel;
import com.github.novotnyr.idea.jwt.ui.secretpanel.SignatureContextChangedListener;
import org.jspecify.annotations.NonNull;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTextField;

public class HS384Panel extends SecretPanel {
    private JPanel root;
    private JTextField secretTextField;

    private SecretPanelDelegatingDocumentAdapter secretTextFieldDocumentListener;

    private String getSecret() {
        return this.secretTextField.getText();
    }

    public void setSecret(String secret) {
        this.secretTextField.setText(secret);
    }

    public JPanel getRoot() {
        return this.root;
    }

    @Override
    public SignatureContext getSignatureContext() {
        return new HS384SignatureContext(getSecret());
    }

    @Override
    public SignatureVerificationContext getSignatureVerificationContext() {
        return new HS384SignatureVerificationContext(getSecret());
    }

    @Override
    public void setSignatureContext(@NonNull SignatureContext signatureContext) {
        if (!(signatureContext instanceof HS384SignatureContext)) {
            throw new UnsupportedSignatureContext(signatureContext);
        }
        HS384SignatureContext ctx = (HS384SignatureContext) signatureContext;
        setSecret(ctx.secret());
    }

    @Override
    public boolean canSign() {
        return getSecret() != null && !getSecret().isEmpty();
    }

    @Override
    public boolean canVerify() {
        return canSign();
    }

    @Override
    public JComponent getBaloonableComponent() {
        return this.secretTextField;
    }

    @Override
    public void setSignatureContextChangedListener(@NonNull SignatureContextChangedListener listener) {
        super.setSignatureContextChangedListener(listener);
        this.secretTextFieldDocumentListener = new SecretPanelDelegatingDocumentAdapter(listener);
        this.secretTextField.getDocument().addDocumentListener(this.secretTextFieldDocumentListener);
    }

    @Override
    public void removeSignatureContextChangedListener() {
        super.removeSignatureContextChangedListener();
        if (this.secretTextFieldDocumentListener != null) {
            this.secretTextField.getDocument().removeDocumentListener(this.secretTextFieldDocumentListener);
            this.secretTextFieldDocumentListener = null;
        }
    }
}
