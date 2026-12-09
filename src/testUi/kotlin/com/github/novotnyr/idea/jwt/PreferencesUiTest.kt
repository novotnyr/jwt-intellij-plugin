package com.github.novotnyr.idea.jwt

import com.intellij.driver.client.Remote
import com.intellij.driver.model.OnDispatcher
import com.intellij.driver.sdk.invokeAction
import com.intellij.driver.sdk.ui.components.IdeaFrameUI
import com.intellij.driver.sdk.ui.components.UiComponent
import com.intellij.driver.sdk.ui.components.UiComponent.Companion.waitNotFound
import com.intellij.driver.sdk.ui.components.ideFrame
import com.intellij.driver.sdk.ui.components.settingsDialog
import com.intellij.driver.sdk.ui.ui
import com.intellij.driver.sdk.waitFor
import com.intellij.driver.sdk.waitForIndicators
import com.intellij.ide.starter.driver.engine.runIdeWithDriver
import com.intellij.ide.starter.ide.IdeProductProvider
import com.intellij.ide.starter.models.TestCase
import com.intellij.ide.starter.plugins.PluginConfigurator
import com.intellij.ide.starter.project.LocalProjectInfo
import com.intellij.ide.starter.runner.Starter
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyPairGenerator
import java.util.Base64
import kotlin.reflect.KClass
import kotlin.time.Duration.Companion.minutes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class PreferencesUiTest {
    @Test
    fun settingsStateAndRsaFileValidation(@TempDir tempProject: Path) {
        Files.writeString(tempProject.resolve("README.md"), "# Temporary JWT UI test project")
        val keys = writeRsaKeys(tempProject)
        val alternateKeys = writeRsaKeys(tempProject.resolve("alternate-keys"))

        Starter.newContext(
            testName = "settings-state-and-rsa-file-validation",
            testCase = TestCase(IdeProductProvider.IC, LocalProjectInfo(tempProject)).withVersion("2024.3")
        ).apply {
            PluginConfigurator(this).installPluginFromPath(Path.of(requireNotNull(System.getProperty("path.to.build.plugin"))))
        }.runIdeWithDriver(runTimeout = 3.minutes).useDriverAndCloseIde {
            waitForIndicators(1.minutes)
            ideFrame {
                fun dismissSettings(settings: UiComponent) {
                    settings.x { byAccessibleName("Cancel") }.click()
                    settings.waitNotFound()
                }

                fun keyField(settings: UiComponent, name: String) = settings.x { byAttribute("name", name) }
                fun applyButton(settings: UiComponent) = settings.x { byAccessibleName("Apply") }
                fun applyChanges(settings: UiComponent) {
                    val apply = applyButton(settings)
                    waitFor("Apply enabled for changed key paths") { apply.isEnabled() }
                    apply.click()
                }

                var settings = openJwtSettings()
                val publicKey = keyField(settings, "jwt.preferences.rs256.publicKeyFile")
                val privateKey = keyField(settings, "jwt.preferences.rs256.privateKeyFile")
                assertEquals("", publicKey.text())
                assertEquals("", privateKey.text())
                assertFalse(applyButton(settings).isEnabled())
                publicKey.replacePath(keys.first.toString())
                waitFor("Apply enabled for a changed path") { applyButton(settings).isEnabled() }
                dismissSettings(settings)

                settings = openJwtSettings()
                assertEquals("", keyField(settings, "jwt.preferences.rs256.publicKeyFile").text())
                assertEquals("", keyField(settings, "jwt.preferences.rs256.privateKeyFile").text())

                val missingPublicKey = tempProject.resolve("missing-public.pem").toString()
                keyField(settings, "jwt.preferences.rs256.publicKeyFile").replacePath(missingPublicKey)
                applyChanges(settings)
                settings.waitContainsText("Public key PEM file not found")
                dismissSettings(settings)

                settings = openJwtSettings()
                assertEquals("", keyField(settings, "jwt.preferences.rs256.publicKeyFile").text())
                assertEquals("", keyField(settings, "jwt.preferences.rs256.privateKeyFile").text())

                val missingPrivateKey = tempProject.resolve("missing-private.pem").toString()
                keyField(settings, "jwt.preferences.rs256.privateKeyFile").replacePath(missingPrivateKey)
                applyChanges(settings)
                settings.waitContainsText("Private key PEM file not found")
                dismissSettings(settings)

                settings = openJwtSettings()
                assertEquals("", keyField(settings, "jwt.preferences.rs256.publicKeyFile").text())
                assertEquals("", keyField(settings, "jwt.preferences.rs256.privateKeyFile").text())

                keyField(settings, "jwt.preferences.rs256.publicKeyFile").replacePath(keys.first.toString())
                keyField(settings, "jwt.preferences.rs256.privateKeyFile").replacePath(keys.second.toString())
                applyChanges(settings)
                waitFor("Apply disabled after saving") { !applyButton(settings).isEnabled() }
                settings.x { byAccessibleName("OK") }.click()
                settings.waitNotFound()

                settings = openJwtSettings()
                assertEquals(keys.first.toString(), keyField(settings, "jwt.preferences.rs256.publicKeyFile").text())
                assertEquals(keys.second.toString(), keyField(settings, "jwt.preferences.rs256.privateKeyFile").text())

                keyField(settings, "jwt.preferences.rs256.publicKeyFile").replacePath(alternateKeys.first.toString())
                keyField(settings, "jwt.preferences.rs256.privateKeyFile").replacePath(missingPrivateKey)
                applyChanges(settings)
                settings.waitContainsText("Private key PEM file not found")
                dismissSettings(settings)

                settings = openJwtSettings()
                assertEquals(keys.first.toString(), keyField(settings, "jwt.preferences.rs256.publicKeyFile").text())
                assertEquals(keys.second.toString(), keyField(settings, "jwt.preferences.rs256.privateKeyFile").text())
                dismissSettings(settings)
            }
        }
    }
}

internal fun IdeaFrameUI.openJwtSettings(): UiComponent {
    driver.invokeAction("ShowSettings", now = false, component = component)
    return driver.ui.settingsDialog().also { it.openTreeSettingsSection("Tools", "JWT") }
}

internal fun IdeaFrameUI.saveRsaKeyPaths(keys: Pair<Path, Path>) {
    val settings = openJwtSettings()
    settings.x { byAttribute("name", "jwt.preferences.rs256.publicKeyFile") }.replacePath(keys.first.toString())
    settings.x { byAttribute("name", "jwt.preferences.rs256.privateKeyFile") }.replacePath(keys.second.toString())
    val apply = settings.x { byAccessibleName("Apply") }
    waitFor("Apply enabled for new RSA key paths") { apply.isEnabled() }
    apply.click()
    waitFor("RSA key paths saved") { !apply.isEnabled() }
    settings.x { byAccessibleName("OK") }.click()
    settings.waitNotFound()
}

internal fun writeRsaKeys(directory: Path): Pair<Path, Path> {
    Files.createDirectories(directory)
    val generator = KeyPairGenerator.getInstance("RSA")
    generator.initialize(2048)
    val keyPair = generator.generateKeyPair()
    val publicKey = directory.resolve("public.pem")
    val privateKey = directory.resolve("private.pem")
    Files.writeString(publicKey, pem("PUBLIC KEY", keyPair.public.encoded))
    Files.writeString(privateKey, pem("PRIVATE KEY", keyPair.private.encoded))
    return publicKey to privateKey
}

private fun pem(label: String, encoded: ByteArray): String {
    val body = Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(encoded)
    return "-----BEGIN $label-----\n$body\n-----END $label-----\n"
}

private fun UiComponent.replacePath(path: String) = onEdt(SwingPathField::class) { setText(path) }

private fun UiComponent.text(): String = onEdt(SwingPathField::class) { getText() }

@Remote("com.intellij.openapi.ui.TextFieldWithBrowseButton")
private interface SwingPathField {
    fun getText(): String

    fun setText(text: String)
}

private fun <T : Any, R> UiComponent.onEdt(type: KClass<T>, action: T.() -> R): R {
    val target = component
    return driver.withContext(OnDispatcher.EDT) { cast(target, type).action() }
}