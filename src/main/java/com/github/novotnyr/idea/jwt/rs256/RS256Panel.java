package com.github.novotnyr.idea.jwt.rs256;

import com.github.novotnyr.idea.jwt.SignatureContext;
import com.github.novotnyr.idea.jwt.SignatureVerificationContext;
import com.github.novotnyr.idea.jwt.core.UnsupportedSignatureContext;
import com.github.novotnyr.idea.jwt.ui.DelegatingDocumentListener;
import com.github.novotnyr.idea.jwt.ui.secretpanel.SecretPanel;
import com.github.novotnyr.idea.jwt.ui.secretpanel.SignatureContextChangedListener;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.editor.ex.util.EditorUtil;
import com.intellij.openapi.editor.event.DocumentListener;
import com.intellij.openapi.fileTypes.FileTypes;
import com.intellij.openapi.project.Project;
import com.intellij.ui.EditorTextField;
import com.intellij.ui.IdeBorderFactory;
import com.intellij.ui.JBSplitter;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.util.ui.components.BorderLayoutPanel;
import org.jspecify.annotations.NonNull;

import javax.swing.JComponent;

public class RS256Panel extends SecretPanel {
    public record KeyTextSnapshot(String publicKey, String privateKey, long publicStamp, long privateStamp) {
    }

    private final BorderLayoutPanel root;
    private final EditorTextField publicKeyEditorTextField;
    private final EditorTextField privateKeyEditorTextField;

    private DelegatingDocumentListener<SignatureContextChangedListener> documentListener;

    public RS256Panel(Project project) {
        // These EditorTextField constructors create PSI documents for paste preprocessing.
        this.publicKeyEditorTextField = new EditorTextField(project, FileTypes.PLAIN_TEXT);
        this.publicKeyEditorTextField.setName("jwt.rs256.publicKey");
        this.publicKeyEditorTextField.setOneLineMode(false);
        this.publicKeyEditorTextField.setDisposedWith(this);
        RsaKeyPastePreProcessor.mark(this.publicKeyEditorTextField.getDocument());

        this.privateKeyEditorTextField = new EditorTextField(project, FileTypes.PLAIN_TEXT);
        this.privateKeyEditorTextField.setName("jwt.rs256.privateKey");
        this.privateKeyEditorTextField.setOneLineMode(false);
        this.privateKeyEditorTextField.setDisposedWith(this);
        RsaKeyPastePreProcessor.mark(this.privateKeyEditorTextField.getDocument());

        this.root = createUI();

        this.publicKeyEditorTextField.setFont(EditorUtil.getEditorFont());
        this.privateKeyEditorTextField.setFont(EditorUtil.getEditorFont());
    }

    private BorderLayoutPanel createUI() {
        JBScrollPane publicKeyScrollPane = new JBScrollPane(this.publicKeyEditorTextField);
        publicKeyScrollPane.setBorder(IdeBorderFactory.createTitledBorder("Public Key", false));

        JBScrollPane privateKeyScrollPane = new JBScrollPane(this.privateKeyEditorTextField);
        privateKeyScrollPane.setBorder(IdeBorderFactory.createTitledBorder("RSA Private Key", false));

        JBSplitter splitter = new JBSplitter(false, 0.5f);
        splitter.setFirstComponent(publicKeyScrollPane);
        splitter.setSecondComponent(privateKeyScrollPane);

        return new BorderLayoutPanel().addToCenter(splitter);
    }

    @Override
    public JComponent getRoot() {
        return this.root;
    }

    public KeyTextSnapshot snapshotKeyText() {
        return new KeyTextSnapshot(this.publicKeyEditorTextField.getText(),
                this.privateKeyEditorTextField.getText(),
                this.publicKeyEditorTextField.getDocument().getModificationStamp(),
                this.privateKeyEditorTextField.getDocument().getModificationStamp());
    }

    public RsaKeyText getRsaKeyText() {
        return new RsaKeyText(this.publicKeyEditorTextField.getText(), this.privateKeyEditorTextField.getText());
    }

    public void setRsaKeyText(RsaKeyText keyText) {
        this.publicKeyEditorTextField.setText(keyText.publicKey());
        this.privateKeyEditorTextField.setText(keyText.privateKey());
    }

    public JComponent getPublicKeyInput() {
        return this.publicKeyEditorTextField;
    }

    public JComponent getPrivateKeyInput() {
        return this.privateKeyEditorTextField;
    }

    public void addKeyTextChangeListener(DocumentListener listener, Disposable parent) {
        this.publicKeyEditorTextField.getDocument().addDocumentListener(listener, parent);
        this.privateKeyEditorTextField.getDocument().addDocumentListener(listener, parent);
    }

    @Override
    public boolean canSign() {
        return !this.privateKeyEditorTextField.getText().isBlank();
    }

    @Override
    public boolean canVerify() {
        return !this.publicKeyEditorTextField.getText().isBlank();
    }

    @Override
    public SignatureContext getSignatureContext() {
        return RsaKeyParser.parseForSigning(this.privateKeyEditorTextField.getText());
    }

    @Override
    public SignatureVerificationContext getSignatureVerificationContext() {
        return RsaKeyParser.parseForVerification(this.publicKeyEditorTextField.getText());
    }

    @Override
    public void setSignatureContext(SignatureContext signatureContext) {
        if (!(signatureContext instanceof RS256SignatureContext)) {
            throw new UnsupportedSignatureContext(signatureContext);
        }
        RS256SignatureContext ctx = (RS256SignatureContext) signatureContext;
        this.privateKeyEditorTextField.setText(RsaUtils.toString(ctx.privateKey()));
    }

    @Override
    public void setSignatureContextChangedListener(@NonNull SignatureContextChangedListener listener) {
        super.setSignatureContextChangedListener(listener);

        this.documentListener = new DelegatingDocumentListener<>(listener) {
            @Override
            protected void onDocumentChanged() {
                listener.onSignatureContextChanged();
            }
        };
        this.publicKeyEditorTextField.getDocument().addDocumentListener(this.documentListener);
        this.privateKeyEditorTextField.getDocument().addDocumentListener(this.documentListener);
    }

    @Override
    public void removeSignatureContextChangedListener() {
        super.removeSignatureContextChangedListener();
        if (this.documentListener != null) {
            this.publicKeyEditorTextField.getDocument().removeDocumentListener(this.documentListener);
            this.privateKeyEditorTextField.getDocument().removeDocumentListener(this.documentListener);
            this.documentListener = null;
        }
    }
}
