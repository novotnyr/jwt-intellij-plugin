package com.github.novotnyr.idea.jwt.ui;

import com.github.novotnyr.idea.jwt.rs256.RsaKeyText;
import com.github.novotnyr.idea.jwt.ui.preferences.PluginPreferences;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public class IdePreferenceRsaKeyTextProvider {
    protected final Logger log = Logger.getInstance("#" + IdePreferenceRsaKeyTextProvider.class.getName());

    private final String publicKeyFile;

    private final String privateKeyFile;

    public IdePreferenceRsaKeyTextProvider(Project project) {
        PluginPreferences preferences = project == null ? null : PluginPreferences.getInstance(project);
        this.publicKeyFile = preferences == null ? null : preferences.getRs256PublicKeyFile();
        this.privateKeyFile = preferences == null ? null : preferences.getRs256PrivateKeyFile();
    }

    public RsaKeyText load() {
        return new RsaKeyText(loadPublicKey(), loadPrivateKey());
    }

    private String loadPrivateKey() {
        try {
            return load(this.privateKeyFile);
        } catch (IOException | IllegalArgumentException e) {
            this.log.warn("Cannot load private key: " + e.getMessage());
            return "";
        }
    }

    private String loadPublicKey() {
        try {
            return load(this.publicKeyFile);
        } catch (IOException | IllegalArgumentException e) {
            this.log.warn("Cannot load public key: " + e.getMessage());
            return "";
        }
    }

    private String load(String file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Empty file path");
        }
        Path path = Paths.get(file);
        return new String(Files.readAllBytes(path));
    }
}