package com.github.novotnyr.idea.jwt;

import com.github.novotnyr.idea.jwt.core.Jwt;
import com.github.novotnyr.idea.jwt.core.JwtFactory;
import com.github.novotnyr.idea.jwt.core.StringClaim;
import com.github.novotnyr.idea.jwt.hs256.HS256Panel;
import com.github.novotnyr.idea.jwt.hs256.HS256SignatureContext;
import com.github.novotnyr.idea.jwt.hs384.HS384SignatureContext;
import com.github.novotnyr.idea.jwt.rs256.RS256Panel;
import com.github.novotnyr.idea.jwt.rs256.RS256SignatureContext;
import com.github.novotnyr.idea.jwt.rs256.RsaUtils;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.util.Disposer;
import com.intellij.testFramework.LightPlatformTestCase;
import com.intellij.testFramework.TestActionEvent;
import com.intellij.ui.AnActionButton;
import com.intellij.ui.EditorTextField;
import com.intellij.ui.EditorNotificationPanel;
import com.intellij.ui.ToolbarDecorator;
import com.intellij.util.ui.UIUtil;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import java.awt.Component;
import java.awt.Container;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;

public class JwtPanelActionStateTest extends LightPlatformTestCase {
    public void testClaimActionsFollowCurrentTokenSecretAndSelection() {
        JwtPanel panel = new JwtPanel(getProject());
        panel.getRootPanel().addNotify();
        try {
            AnActionButton add = ToolbarDecorator.findAddButton(panel.getRootPanel());
            AnActionButton edit = ToolbarDecorator.findEditButton(panel.getRootPanel());
            AnActionButton remove = ToolbarDecorator.findRemoveButton(panel.getRootPanel());
            JButton verifySignature = findVerifySignatureButton(panel.getVerificationToolbarComponent());
            JTable claims = findClaimsTable(panel.getRootPanel());
            assertNotNull(add);
            assertNotNull(edit);
            assertNotNull(remove);
            assertNotNull(verifySignature);
            assertNotNull(claims);
            assertTrue(claims.isShowing());
            assertEquals(ActionUpdateThread.EDT, add.getActionUpdateThread());
            assertEquals(ActionUpdateThread.EDT, edit.getActionUpdateThread());
            assertEquals(ActionUpdateThread.EDT, remove.getActionUpdateThread());
            assertFalse(isEnabled(add));
            assertFalse(isEnabled(edit));
            assertFalse(isEnabled(remove));
            assertFalse(verifySignature.isEnabled());

            Jwt signed = JwtFactory.getInstance().newJwt(SignatureAlgorithm.HS256,
                    new HS256SignatureContext("secret"), false);
            signed.setPayloadClaim(new StringClaim("subject", "alice"));
            panel.setJwt(new Jwt(signed.toString()));
            JTabbedPane tabs = UIUtil.findComponentOfType(panel.getRootPanel(), JTabbedPane.class);
            assertEquals("HS256", tabs.getTitleAt(2));
            HS256Panel secretPanel = (HS256Panel) panel.getSecretPanel();
            assertFalse(isEnabled(add));
            assertFalse(verifySignature.isEnabled());

            secretPanel.setSecret("secret");
            assertTrue(isEnabled(add));
            assertFalse(isEnabled(edit));
            assertFalse(isEnabled(remove));
            assertTrue(verifySignature.isEnabled());

            claims.setRowSelectionInterval(0, 0);
            UIUtil.dispatchAllInvocationEvents();
            assertTrue(isEnabled(edit));
            assertTrue(isEnabled(remove));

            secretPanel.setSecret("");
            assertFalse(isEnabled(add));
            assertFalse(isEnabled(edit));
            assertFalse(isEnabled(remove));
            assertFalse(verifySignature.isEnabled());

            secretPanel.setSecret("secret");
            assertTrue(isEnabled(add));
            assertTrue(isEnabled(edit));
            assertTrue(isEnabled(remove));
            assertTrue(verifySignature.isEnabled());

            claims.clearSelection();
            UIUtil.dispatchAllInvocationEvents();
            assertTrue(isEnabled(add));
            assertFalse(isEnabled(edit));
            assertFalse(isEnabled(remove));

            Jwt hs384 = JwtFactory.getInstance().newJwt(SignatureAlgorithm.HS384,
                    new HS384SignatureContext("other secret"), false);
            panel.setJwt(new Jwt(hs384.toString()));
            assertEquals("HS384", tabs.getTitleAt(2));
            assertFalse(isEnabled(add));
            assertFalse(verifySignature.isEnabled());

            panel.reset();
            assertFalse(isEnabled(add));
            assertFalse(isEnabled(edit));
            assertFalse(isEnabled(remove));
            assertFalse(verifySignature.isEnabled());
        } finally {
            panel.getRootPanel().removeNotify();
            Disposer.dispose(panel);
        }
    }

    public void testRs256VerificationIgnoresMalformedPrivateKeyDraft() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(1024);
        var pair = generator.generateKeyPair();
        String publicKey = RsaUtils.toString((RSAPublicKey) pair.getPublic());
        RS256SignatureContext signingContext = new RS256SignatureContext((RSAPrivateKey) pair.getPrivate());
        Jwt signed = JwtFactory.getInstance().newJwt(SignatureAlgorithm.RS256, signingContext, false);

        JwtPanel panel = new JwtPanel(getProject());
        try {
            panel.setJwt(new Jwt(signed.toString()));
            RS256Panel rsaPanel = (RS256Panel) panel.getSecretPanel();
            ((EditorTextField) rsaPanel.getPublicKeyInput()).setText(publicKey);
            ((EditorTextField) rsaPanel.getPrivateKeyInput()).setText("malformed private key draft");

            JButton verifySignature = findVerifySignatureButton(panel.getVerificationToolbarComponent());
            JLabel signatureMessage = findComponentNamed(panel.getRootPanel(),
                    "jwt.signature.message", JLabel.class);
            assertNotNull(verifySignature);
            assertNotNull(signatureMessage);
            assertTrue(verifySignature.isEnabled());

            verifySignature.doClick();

            assertEquals("Signature verified", signatureMessage.getText());
        } finally {
            Disposer.dispose(panel);
        }
    }

    public void testRs256SigningAndVerificationToolbarStatesAreIndependent() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(1024);
        var pair = generator.generateKeyPair();
        String publicKey = RsaUtils.toString((RSAPublicKey) pair.getPublic());
        String privateKey = RsaUtils.toString((RSAPrivateKey) pair.getPrivate());
        Jwt signed = JwtFactory.getInstance().newJwt(SignatureAlgorithm.RS256,
                new RS256SignatureContext((RSAPrivateKey) pair.getPrivate()), false);

        JwtPanel panel = new JwtPanel(getProject());
        panel.getRootPanel().addNotify();
        try {
            panel.setJwt(new Jwt(signed.toString()));
            RS256Panel rsaPanel = (RS256Panel) panel.getSecretPanel();
            AnActionButton addClaim = ToolbarDecorator.findAddButton(panel.getRootPanel());
            JButton verifySignature = findVerifySignatureButton(panel.getVerificationToolbarComponent());
            assertNotNull(addClaim);
            assertNotNull(verifySignature);
            assertFalse(isEnabled(addClaim));
            assertFalse(verifySignature.isEnabled());

            ((EditorTextField) rsaPanel.getPrivateKeyInput()).setText(privateKey);
            assertTrue(isEnabled(addClaim));
            assertFalse(verifySignature.isEnabled());

            ((EditorTextField) rsaPanel.getPrivateKeyInput()).setText("");
            ((EditorTextField) rsaPanel.getPublicKeyInput()).setText(publicKey);
            assertFalse(isEnabled(addClaim));
            assertTrue(verifySignature.isEnabled());
        } finally {
            panel.getRootPanel().removeNotify();
            Disposer.dispose(panel);
        }
    }

    public void testReadOnlyClaimDialogExplainsWhyClaimCannotBeEdited() {
        JwtPanel panel = new JwtPanel(getProject());
        try {
            Jwt hs256 = JwtFactory.getInstance().newJwt(SignatureAlgorithm.HS256,
                    new HS256SignatureContext("secret"), false);
            StringClaim claim = new StringClaim("subject", "alice");
            hs256.setPayloadClaim(claim);
            panel.setJwt(new Jwt(hs256.toString()));
            JTabbedPane tabs = UIUtil.findComponentOfType(panel.getRootPanel(), JTabbedPane.class);
            assertEquals("HS256", tabs.getTitleAt(2));

            String sharedSecretReason = panel.getClaimViewOnlyReason();
            assertEquals("Read-only: Enter a shared secret in the HS256 tab to edit claims.", sharedSecretReason);
            ClaimDialog dialog = new ClaimDialog(claim, ClaimDialog.Mode.VIEW, sharedSecretReason);
            Container dialogContent = (Container) dialog.createCenterPanel();
            EditorNotificationPanel warningBanner = findComponentNamed(dialogContent,
                    "jwt.claim.readOnly.banner", EditorNotificationPanel.class);
            assertNotNull(warningBanner);
            assertSame(warningBanner, dialogContent.getComponent(0));
            assertNotNull(findLabelWithText(warningBanner, sharedSecretReason));

            ClaimDialog viewWithoutReason = new ClaimDialog(claim, ClaimDialog.Mode.VIEW, null);
            assertNull(findComponentNamed((Component) viewWithoutReason.createCenterPanel(),
                    "jwt.claim.readOnly.banner", EditorNotificationPanel.class));
            ClaimDialog editDialog = new ClaimDialog(claim, ClaimDialog.Mode.EDIT, sharedSecretReason);
            assertNull(findComponentNamed((Component) editDialog.createCenterPanel(),
                    "jwt.claim.readOnly.banner", EditorNotificationPanel.class));
            ClaimDialog newDialog = new ClaimDialog(claim, ClaimDialog.Mode.NEW, sharedSecretReason);
            assertNull(findComponentNamed((Component) newDialog.createCenterPanel(),
                    "jwt.claim.readOnly.banner", EditorNotificationPanel.class));

            panel.setJwt(new Jwt("eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiJhbGljZSJ9.c2ln"));
            assertEquals("RS256", tabs.getTitleAt(2));
            assertEquals("Read-only: Enter the RSA private key in the RS256 tab to edit claims.",
                    panel.getClaimViewOnlyReason());

            panel.setJwt(new Jwt("eyJhbGciOiJ1bmtub3duIn0.eyJzdWIiOiJhbGljZSJ9.c2ln"));
            assertEquals("Signature", tabs.getTitleAt(2));
            assertEquals("Read-only: The token's algorithm is not supported.", panel.getClaimViewOnlyReason());
        } finally {
            Disposer.dispose(panel);
        }
    }

    public void testClaimDialogTitlesAndExistingClaimNameEditability() {
        StringClaim claim = new StringClaim("subject", "alice");
        ClaimDialog newDialog = new ClaimDialog(claim, ClaimDialog.Mode.NEW, null);
        ClaimDialog editDialog = new ClaimDialog(claim, ClaimDialog.Mode.EDIT, null);
        ClaimDialog viewDialog = new ClaimDialog(claim, ClaimDialog.Mode.VIEW, null);

        assertEquals("Add JWT Claim", newDialog.getTitle());
        assertEquals("Edit JWT Claim", editDialog.getTitle());
        assertEquals("View JWT Claim", viewDialog.getTitle());

        JTextField newName = findClaimNameTextField((Component) newDialog.createCenterPanel());
        JTextField editName = findClaimNameTextField((Component) editDialog.createCenterPanel());
        JTextField viewName = findClaimNameTextField((Component) viewDialog.createCenterPanel());
        assertTrue(newName.isEnabled());
        assertTrue(newName.isEditable());
        assertTrue(editName.isEnabled());
        assertFalse(editName.isEditable());
        assertTrue(viewName.isEnabled());
        assertFalse(viewName.isEditable());
        assertEquals("subject", editName.getText());
        assertEquals("subject", viewName.getText());
    }

    private static boolean isEnabled(AnActionButton button) {
        AnActionEvent event = TestActionEvent.createTestEvent(button);
        button.update(event);
        return event.getPresentation().isEnabled();
    }

    private static JButton findVerifySignatureButton(Component root) {
        if (root instanceof JButton button && "Verify Signature".equals(button.getText())) {
            return button;
        }
        if (root instanceof Container container) {
            for (Component child : container.getComponents()) {
                JButton result = findVerifySignatureButton(child);
                if (result != null) {
                    return result;
                }
            }
        }
        return null;
    }

    private static JTable findClaimsTable(Component root) {
        if (root instanceof JTable table && Constants.CLAIMS_TABLE_NAME.equals(table.getName())) {
            return table;
        }
        if (root instanceof Container container) {
            for (Component child : container.getComponents()) {
                JTable result = findClaimsTable(child);
                if (result != null) {
                    return result;
                }
            }
        }
        return null;
    }

    private static <T extends Component> T findComponentNamed(Component root, String name, Class<T> type) {
        if (type.isInstance(root) && name.equals(root.getName())) {
            return type.cast(root);
        }
        if (root instanceof Container container) {
            for (Component child : container.getComponents()) {
                T result = findComponentNamed(child, name, type);
                if (result != null) {
                    return result;
                }
            }
        }
        return null;
    }

    private static JLabel findLabelWithText(Component root, String text) {
        if (root instanceof JLabel label && text.equals(label.getText())) {
            return label;
        }
        if (root instanceof Container container) {
            for (Component child : container.getComponents()) {
                JLabel result = findLabelWithText(child, text);
                if (result != null) {
                    return result;
                }
            }
        }
        return null;
    }

    private static JTextField findClaimNameTextField(Component root) {
        if (root instanceof JTextField textField) {
            return textField;
        }
        if (root instanceof Container container) {
            for (Component child : container.getComponents()) {
                JTextField result = findClaimNameTextField(child);
                if (result != null) {
                    return result;
                }
            }
        }
        return null;
    }
}
