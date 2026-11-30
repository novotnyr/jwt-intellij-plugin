package com.github.novotnyr.idea.jwt;

import com.auth0.jwt.exceptions.JWTDecodeException;
import com.auth0.jwt.exceptions.SignatureVerificationException;
import com.github.novotnyr.idea.jwt.action.CreateScratchFileAction;
import com.github.novotnyr.idea.jwt.core.Jwt;
import com.github.novotnyr.idea.jwt.ui.ClipboardUtils;
import com.github.novotnyr.idea.jwt.ui.NewJwtDialog;
import com.intellij.icons.AllIcons;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.actionSystem.ActionManager;
import com.intellij.openapi.actionSystem.ActionToolbar;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.DefaultActionGroup;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.ui.MessageType;
import com.intellij.openapi.ui.SimpleToolWindowPanel;
import com.intellij.openapi.ui.popup.Balloon;
import com.intellij.openapi.ui.popup.JBPopupFactory;
import com.intellij.ui.JBSplitter;
import com.intellij.ui.awt.RelativePoint;
import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.NonNull;

import javax.swing.JPanel;
import java.awt.BorderLayout;

public class JwtExplorer extends SimpleToolWindowPanel implements Disposable {

    private final EncodedJwtPanel encodedJwtPanel;
    private final JwtPanel jwtPanel;
    private final Project project;

    private Jwt jwt = Jwt.EMPTY;
    private boolean updatingEncodedJwt;

    public JwtExplorer(Project project) {
        super(true);
        this.project = project;

        this.encodedJwtPanel = new EncodedJwtPanel();
        this.jwtPanel = new JwtPanel(project);
        Disposer.register(this, this.jwtPanel);
        configureToolbar();

        this.encodedJwtPanel.addPropertyChangeListener("jwt", event -> {
            if (this.updatingEncodedJwt) {
                return;
            }
            try {
                String jwtString = (String) event.getNewValue();
                if (StringUtils.isEmpty(jwtString)) {
                    clearParsedJwt();
                    return;
                }
                Jwt jwt = new Jwt(jwtString);
                JwtExplorer.this.jwtPanel.setJwt(jwt);
                JwtExplorer.this.jwt = jwt;
            } catch (SignatureVerificationException e) {
                clearParsedJwt();
                JBPopupFactory.getInstance()
                        .createHtmlTextBalloonBuilder(e.getMessage(), MessageType.ERROR, null)
                        .setFadeoutTime(7500)
                        .createBalloon()
                        .show(RelativePoint.getNorthWestOf(JwtExplorer.this.encodedJwtPanel),
                                Balloon.Position.atRight);
            } catch (JWTDecodeException e) {
                clearParsedJwt();
                JBPopupFactory.getInstance()
                        .createHtmlTextBalloonBuilder("JWT has a wrong syntax:" + e.getMessage(), MessageType.ERROR, null)
                        .setFadeoutTime(7500)
                        .createBalloon()
                        .show(RelativePoint.getNorthWestOf(JwtExplorer.this.encodedJwtPanel),
                                Balloon.Position.atRight);
            } catch (SecretNotSpecifiedException e) {
                JBPopupFactory.getInstance()
                        .createHtmlTextBalloonBuilder(e.getMessage(), MessageType.ERROR, null)
                        .setFadeoutTime(7500)
                        .createBalloon()
                        .show(RelativePoint.getNorthWestOf(JwtExplorer.this.encodedJwtPanel),
                                Balloon.Position.atRight);
            }
        });
        this.jwtPanel.addJwtListener(evt -> {
            Jwt jwt = (Jwt) evt.getNewValue();
            JwtExplorer.this.jwt = jwt;
            setEncodedJwtSilently(jwt);
        });

        JBSplitter splitter = new JBSplitter(true, 0.2f);
        splitter.setFirstComponent(this.encodedJwtPanel);
        splitter.setSecondComponent(this.jwtPanel.getRootPanel());

        setContent(splitter);
    }

    private void configureToolbar() {
        DefaultActionGroup group = new DefaultActionGroup();
        group.add(new AnAction("New JWT", "Create a new JWT", AllIcons.FileTypes.Any_type) {
            @Override
            public void actionPerformed(@NonNull AnActionEvent anActionEvent) {
                NewJwtDialog dialog = new NewJwtDialog(JwtExplorer.this.project);
                if (dialog.showAndGet()) {
                    Jwt jwt = dialog.getJwt();
                    JwtExplorer.this.jwt = jwt;
                    JwtExplorer.this.jwtPanel.setJwt(jwt);
                    if (SignatureAlgorithm.RS256.equals(jwt.getAlgorithm())) {
                        JwtExplorer.this.jwtPanel.setRsaKeyText(dialog.getRsaKeyText());
                    } else {
                        JwtExplorer.this.jwtPanel.setSignatureContext(dialog.getSignatureContext());
                    }
                    setEncodedJwtSilently(jwt);
                }
            }
        });

        group.add(new AnAction("Copy payload as JSON", "Copy JWT payload to clipboard as JSON", AllIcons.FileTypes.Json) {
            @Override
            public void actionPerformed(@NonNull AnActionEvent anActionEvent) {
                Jwt jwt = JwtExplorer.this.jwt;
                if (jwt != null) {
                    ClipboardUtils.copyPayload(JwtExplorer.this.jwt);
                }
            }

            @Override
            public void update(@NonNull AnActionEvent e) {
                e.getPresentation().setEnabled(!JwtExplorer.this.jwt.isEmpty());
            }

            @Override
            public @NotNull ActionUpdateThread getActionUpdateThread() {
                return ActionUpdateThread.EDT;
            }
        });
        group.add(new CreateScratchFileAction() {
            @Override
            protected Jwt getJwt() {
                return JwtExplorer.this.jwt;
            }
        });

        group.add(new AnAction("Reset", "Reset All Fields", AllIcons.General.Reset) {
            @Override
            public void actionPerformed(@NonNull AnActionEvent anActionEvent) {
                JwtExplorer.this.jwt = Jwt.EMPTY;
                JwtExplorer.this.jwtPanel.reset();
                runWithoutEncodedJwtEvent(JwtExplorer.this.encodedJwtPanel::reset);
            }
        });

        ActionToolbar actionToolBar = ActionManager.getInstance().createActionToolbar("jwtToolbar", group, true);
        actionToolBar.setTargetComponent(this.encodedJwtPanel);

        JPanel toolbarPanel = new JPanel(new BorderLayout());
        toolbarPanel.setName("jwt.toolbar");
        toolbarPanel.setOpaque(false);
        toolbarPanel.add(actionToolBar.getComponent(), BorderLayout.CENTER);
        toolbarPanel.add(this.jwtPanel.getVerificationToolbarComponent(), BorderLayout.EAST);
        setToolbar(toolbarPanel);
    }


    @Override
    public void dispose() {
    }

    private void setEncodedJwtSilently(Jwt jwt) {
        runWithoutEncodedJwtEvent(() -> this.encodedJwtPanel.setJwt(jwt));
    }

    private void clearParsedJwt() {
        this.jwt = Jwt.EMPTY;
        this.jwtPanel.clearParsedJwtKeepingSigningInput();
    }

    private void runWithoutEncodedJwtEvent(Runnable update) {
        boolean previousValue = this.updatingEncodedJwt;
        this.updatingEncodedJwt = true;
        try {
            update.run();
        } finally {
            this.updatingEncodedJwt = previousValue;
        }
    }
}
