package com.github.novotnyr.idea.jwt

import com.intellij.driver.client.Driver
import com.intellij.driver.client.Remote
import com.intellij.driver.client.utility
import com.intellij.driver.model.OnDispatcher
import com.intellij.driver.sdk.Project
import com.intellij.driver.sdk.ToolWindowManager
import com.intellij.driver.sdk.getOpenProjects
import com.intellij.driver.sdk.getPlugin
import com.intellij.driver.sdk.invokeAction
import com.intellij.driver.sdk.ui.components.IdeaFrameUI
import com.intellij.driver.sdk.ui.components.JTableUiComponent
import com.intellij.driver.sdk.ui.components.UiComponent
import com.intellij.driver.sdk.ui.components.UiComponent.Companion.waitFound
import com.intellij.driver.sdk.ui.components.UiComponent.Companion.waitIsFocusOwner
import com.intellij.driver.sdk.ui.components.UiComponent.Companion.waitNotFound
import com.intellij.driver.sdk.ui.components.codeEditor
import com.intellij.driver.sdk.ui.components.dialog
import com.intellij.driver.sdk.ui.components.editor
import com.intellij.driver.sdk.ui.components.ideFrame
import com.intellij.driver.sdk.ui.components.list
import com.intellij.driver.sdk.ui.components.openProjectViewToolWindow
import com.intellij.driver.sdk.ui.components.projectIdeFrame
import com.intellij.driver.sdk.ui.components.settingsDialog
import com.intellij.driver.sdk.ui.components.table
import com.intellij.driver.sdk.ui.components.tree
import com.intellij.driver.sdk.ui.remote.Component
import com.intellij.driver.sdk.ui.ui
import com.intellij.driver.sdk.waitFor
import com.intellij.driver.sdk.waitForIndicators
import com.intellij.ide.starter.driver.engine.runIdeWithDriver
import com.intellij.ide.starter.ide.IdeProductProvider
import com.intellij.ide.starter.models.TestCase
import com.intellij.ide.starter.plugins.PluginConfigurator
import com.intellij.ide.starter.project.LocalProjectInfo
import com.intellij.ide.starter.runner.Starter
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.event.KeyEvent
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Instant
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs
import kotlin.reflect.KClass
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class JwtUiTest {
    @Test
    fun projectCloseAndDynamicPluginReload(@TempDir tempProject: Path) {
        val projectA = Files.createDirectory(tempProject.resolve("jwt-close-project-a"))
        val projectB = Files.createDirectory(tempProject.resolve("jwt-close-project-b"))
        Files.writeString(projectB.resolve("README.md"), "# Surviving JWT UI test project")
        val (publicKeyFile, privateKeyFile) = writeRsaKeys(tempProject.resolve("keys"))
        val publicPem = Files.readString(publicKeyFile)
        val privatePem = Files.readString(privateKeyFile)
        val rsaToken = rs256Token("{\"sub\":\"before close\"}", privatePem)

        withJwtIde("project-close-and-dynamic-plugin-reload", projectA) {
            val frameA = this
            val explorerA = frameA.openJwtExplorer()
            explorerA.createHs256Token("closed-project-secret")
            explorerA.verifySignature("Signature verified")
            val explorerADisposal = driver.attachDisposalProbe(explorerA, "project A JWT explorer")

            driver.openInNewFrame(projectB)
            driver.projectIdeFrame(projectB.fileName.toString()) {
                val frameB = this
                val survivingProject = requireNotNull(frameB.project)
                val explorerB = frameB.openJwtExplorer()
                val explorerBDisposal = driver.attachDisposalProbe(explorerB, "project B JWT explorer")
                assertFalse(driver.isDisposed(explorerADisposal))
                assertFalse(driver.isDisposed(explorerBDisposal))
                explorerB.encodedInput().replaceText(rsaToken)
                explorerB.x { byVisibleText("RS256") }.click()
                explorerB.rsaPublicKey().replaceRsaText(publicPem)
                explorerB.rsaPrivateKey().replaceRsaText(privatePem)
                explorerB.verifySignature("Signature verified")

                frameA.toFront()
                driver.invokeAction("CloseProject", now = false, component = frameA.component)
                waitFor("Only the RSA project remains open") {
                    driver.getOpenProjects().singleOrNull()?.getName() == projectB.fileName.toString()
                }
                waitFor("Closed project A disposed its JWT explorer") { driver.isDisposed(explorerADisposal) }
                assertFalse(driver.isDisposed(explorerBDisposal))
                frameB.toFront()
                assertEquals(rsaToken, explorerB.encodedInput().text())
                explorerB.x { byVisibleText("Payload") }.click()
                val claims = explorerB.table { byAttribute("name", "claimsTable") }
                claims.doubleClickCell(claims.rowForClaim("sub"), 0)
                val dialog = driver.ui.dialog(title = "Edit JWT Claim")
                dialog.x { byAttribute("name", "jwt.claim.value") }.replaceFieldText("after close")
                dialog.x { byAccessibleName("OK") }.click()
                dialog.waitNotFound()
                waitFor("Surviving project re-signed the claim") { explorerB.encodedInput().text() != rsaToken }
                assertEquals("after close", claims.claimValue("sub"))
                explorerB.verifySignature("Signature verified")

                val pluginId = "com.github.novotnyr.jwt-intellij-plugin"
                assertTrue(driver.getPlugin(pluginId)?.isEnabled() == true)
                frameB.setJwtPluginEnabled(false)
                waitFor("JWT unloaded and its tool window unregistered without a restart", 30.seconds) {
                    driver.getPlugin(pluginId)?.isEnabled() != true && !driver.hasJwtToolWindow(survivingProject)
                }
                waitFor("Disabling JWT disposed project B's original explorer", 30.seconds) {
                    driver.isDisposed(explorerBDisposal)
                }
                frameB.setJwtPluginEnabled(true)
                waitFor("JWT reloaded and its tool window registered without a restart", 30.seconds) {
                    driver.getPlugin(pluginId)?.isEnabled() == true && driver.hasJwtToolWindow(survivingProject)
                }
                val reloadedExplorer = frameB.openJwtExplorer()
                assertEquals("", reloadedExplorer.encodedInput().text())
                reloadedExplorer.createHs256Token("reloaded-plugin-secret")
                reloadedExplorer.verifySignature("Signature verified")
            }
        }
    }
    @Test
    fun signingTabsVerificationGuidanceAndReadOnlyClaims(@TempDir tempProject: Path) {
        val (publicKeyFile, privateKeyFile) = writeRsaKeys(tempProject)
        val publicPem = Files.readString(publicKeyFile)
        val privatePem = Files.readString(privateKeyFile)
        val secret = "narrow-dock-shared-secret"
        val longClaims = (1..40).joinToString(",") { "\"claim$it\":\"${"value".repeat(12)}\"" }
        val hsToken = hs256Token("{\"sub\":\"subject\",\"exp\":1,$longClaims}", secret)
        val rsaToken = rs256Token("{\"sub\":\"subject\"}", privatePem)

        withJwtIde("signing-tabs-and-verification-guidance", tempProject) {
            resize(1120, 620)
            val explorer = openJwtExplorer()
            waitFor("A short, narrow JWT dock") { explorer.component.width in 1..480 && explorer.component.height in 1..620 }
            val input = explorer.encodedInput()
            val tabs = explorer.x { byAttribute("name", "jwt.parsed.tabs") }
            val toolbar = explorer.x { byAttribute("name", "jwt.toolbar") }
            val verify = toolbar.x { byAttribute("name", "jwt.verifySignature.button") }
            val hint = explorer.x { byAttribute("name", "jwt.verification.input.hint") }
            val status = explorer.x { byAttribute("name", "jwt.signature.message") }
            val expiry = explorer.x { byAttribute("name", "jwt.expiration.message") }
            val claims = explorer.table { byAttribute("name", "claimsTable") }

            fun selectTab(name: String) {
                tabs.x { byVisibleText(name) }.click()
                assertEquals(name, tabs.selectedTabTitle())
            }

            fun checkHint(message: String) {
                hint.waitContainsText(message)
                assertFalse(verify.isEnabled())
                assertTrue(hint.component.getLocationOnScreen().y < tabs.component.getLocationOnScreen().y)
            }

            fun checkReadOnlyClaim(reason: String) {
                val before = input.text()
                selectTab("Payload")
                claims.doubleClickCell(claims.rowForClaim("sub"), 0)
                val dialog = driver.ui.dialog(title = "View JWT Claim")
                val banner = dialog.x { byAttribute("name", "jwt.claim.readOnly.banner") }
                val name = dialog.x { byAttribute("name", "jwt.claim.name") }
                val value = dialog.x { byAttribute("name", "jwt.claim.value") }
                banner.waitContainsText(reason)
                assertTrue(banner.component.getLocationOnScreen().y < name.component.getLocationOnScreen().y)
                assertFalse(name.onEdt(SwingTextField::class) { isEditable() })
                assertFalse(value.onEdt(SwingTextField::class) { isEditable() })
                dialog.x { byAccessibleName("OK") }.click()
                dialog.waitNotFound()
                assertEquals(before, input.text())
            }

            input.replaceText(hsToken)
            explorer.hs256Secret().replaceFieldText("")
            for (name in listOf("Payload", "Header", "HS256")) {
                selectTab(name)
                val content = tabs.onEdt(SwingTabbedPane::class) { getSelectedComponent() }
                val contentBottom = content.getLocationOnScreen().y + content.height
                val tabBottom = tabs.component.getLocationOnScreen().y + tabs.component.height
                assertTrue(content.height >= 100 && tabBottom - contentBottom in 0..12, "$name should fill the tab area")
                checkHint("Enter a shared secret in the HS256 tab")
            }
            checkReadOnlyClaim("Enter a shared secret in the HS256 tab to edit claims.")

            for ((draft, result) in listOf(secret to "Signature verified", "wrong-$secret" to "Signature doesn’t match this token and key")) {
                explorer.hs256Secret().replaceFieldText(draft)
                selectTab("Payload")
                assertFalse(explorer.hasVisibleComponent(hint))
                explorer.verifySignature(result)
                assertEquals("Payload", tabs.selectedTabTitle())
                assertTrue(status.component.getLocationOnScreen().y < tabs.component.getLocationOnScreen().y)
                assertFalse(status.allTextAsString().contains(secret))
                expiry.waitContainsText("Token expired")
            }

            for (invalidInput in listOf("header.payload", "")) {
                selectTab("Header")
                input.replaceText(invalidInput)
                assertEquals("Header", tabs.selectedTabTitle())
                assertEquals("HS256", tabs.tabTitleAt(2))
                assertFalse(verify.isEnabled())
                assertFalse(explorer.hasVisibleComponent(hint))
                assertEquals("wrong-$secret", explorer.hs256Secret().fieldText())
                input.replaceText(hsToken)
                assertEquals("Payload", tabs.selectedTabTitle())
            }
            selectTab("Header")
            toolbar.x { byAccessibleName("Reset") }.click()
            assertEquals("Payload", tabs.selectedTabTitle())
            assertEquals("Signature", tabs.tabTitleAt(2))
            input.replaceText(hsToken)
            assertEquals("", explorer.hs256Secret().fieldText())

            input.replaceText(jwtToken("{\"sub\":\"subject\"}", "HS512"))
            assertEquals("Signature", tabs.tabTitleAt(2))
            assertFalse(explorer.hasVisibleComponent(hint))
            checkReadOnlyClaim("The token's algorithm is not supported.")

            input.replaceText(rsaToken)
            selectTab("RS256")
            val publicKey = explorer.rsaPublicKey()
            val privateKey = explorer.rsaPrivateKey()
            publicKey.replaceRsaText("")
            privateKey.replaceRsaText("")
            checkHint("Enter the RSA public key in the RS256 tab")
            publicKey.replaceRsaText(publicPem)
            checkReadOnlyClaim("Enter the RSA private key in the RS256 tab to edit claims.")
            explorer.verifySignature("Signature verified")
            assertEquals("Payload", tabs.selectedTabTitle())

            selectTab("RS256")
            privateKey.replaceRsaText("not a PEM")
            selectTab("Payload")
            claims.doubleClickCell(claims.rowForClaim("sub"), 0)
            val editDialog = driver.ui.dialog(title = "Edit JWT Claim")
            editDialog.x { byAttribute("name", "jwt.claim.value") }.replaceFieldText("failed edit")
            editDialog.x { byAccessibleName("OK") }.click()
            editDialog.waitNotFound()
            val balloons = driver.ui.xx { byType("javax.swing.JEditorPane") }
            val balloon = checkNotNull(waitFor("Signing failure balloon",
                getter = {
                    balloons.list().firstOrNull {
                        it.component.isShowing() && it.onEdt(SwingEditorPane::class) { getText() }.contains("JWT signing failed:")
                    }
                },
                checker = { it != null }))
            val anchor = tabs.component.getLocationOnScreen()
            val balloonLocation = balloon.component.getLocationOnScreen()
            val balloonRight = balloonLocation.x + balloon.component.width
            assertTrue(anchor.x in (balloonLocation.x - 32)..(balloonRight + 32) && abs(balloonLocation.y - anchor.y) <= 50,
                "The signing balloon should point at the tab strip")
            if (explorer.hasVisibleComponent(status)) {
                assertFalse(status.allTextAsString().contains("JWT signing failed"))
            }
            assertEquals("Payload", tabs.selectedTabTitle())
            assertEquals("subject", claims.claimValue("sub"))
            assertEquals(rsaToken, input.text())
            explorer.verifySignature("Signature verified")

            selectTab("RS256")
            privateKey.replaceRsaText(privatePem)
            for ((field, pem) in listOf(publicKey to publicPem, privateKey to privatePem)) {
                assertEquals(pem.trim(), field.rsaText().trim())
                val editor = field.editor()
                editor.click()
                editor.keyboard {
                    hotKey(shortcutModifier, KeyEvent.VK_A)
                    enterText("draft")
                }
                assertEquals("draft", field.rsaText())
            }
            selectTab("Payload")
            assertEquals("subject", claims.claimValue("sub"))
        }
    }

    @Test
    fun claimControlsAndTimestampRefresh(@TempDir tempProject: Path) {
        withJwtIde("claim-controls-and-timestamp-refresh", tempProject) {
            val explorer = openJwtExplorer()
            val toolbar = explorer.x { byAttribute("name", "jwt.toolbar") }
            val copy = toolbar.x { byAccessibleName("Copy payload as JSON") }
            val scratch = toolbar.x { byAccessibleName("Create scratch file from payload") }
            val add = explorer.x { byAccessibleName("Add") }
            val edit = explorer.x { byAccessibleName("Edit") }
            val remove = explorer.x { byAccessibleName("Remove") }
            val claims = explorer.table { byAttribute("name", "claimsTable") }

            explorer.x { byAccessibleName("Reset") }.click()
            waitFor("Empty token disables payload and claim actions") {
                listOf(copy, scratch, add, edit, remove).none { it.isEnabled() }
            }

            val secret = "time-claim-test-secret"
            explorer.encodedInput().replaceText(hs256Token("{\"sub\":\"time-claim-test\"}", secret))
            explorer.hs256Secret().replaceFieldText(secret)
            explorer.x { byVisibleText("Payload") }.click()
            waitFor("Loaded token with signing input enables payload and add actions") {
                listOf(copy, scratch, add).all { it.isEnabled() } && !edit.isEnabled() && !remove.isEnabled()
            }
            val subjectRow = claims.rowForClaim("sub")
            claims.clickCell(subjectRow, 0)
            waitFor("Selecting a claim enables Edit and Remove") {
                claims.onEdt(SwingClaimsTable::class) { getSelectedRow() } >= 0 && edit.isEnabled() && remove.isEnabled()
            }
            claims.keyboard { pressing(shortcutModifier) { claims.clickCell(subjectRow, 0) } }
            assertEquals(-1, claims.onEdt(SwingClaimsTable::class) { getSelectedRow() })
            waitFor("Deselecting a claim disables Edit and Remove") { !edit.isEnabled() && !remove.isEnabled() }

            val future = 4_102_444_800L
            add.addTimestampClaim("nbf") { future }
            explorer.verifySignature("Signature verified")
            assertTrue(claims.hasErrorMarker("nbf"))
            add.addTimestampClaim("iat") { future }
            explorer.verifySignature("Signature verified")
            assertTrue(claims.hasErrorMarker("nbf"))
            assertFalse(claims.hasErrorMarker("iat"))

            val expiresAt = add.addTimestampClaim("exp") { Instant.now().epochSecond + 60 }
            val expirationMessage = explorer.x { byAttribute("name", "jwt.expiration.message") }
            assertFalse(explorer.hasVisibleComponent(expirationMessage))
            assertFalse(claims.hasErrorMarker("exp"))

            explorer.hs256Secret().replaceFieldText("")
            explorer.x { byVisibleText("Payload") }.click()
            val expirationRow = claims.rowForClaim("exp")
            claims.clickCell(expirationRow, 1)
            waitFor("Missing signing input disables claim mutations") { listOf(add, edit, remove).none { it.isEnabled() } }
            val verify = explorer.x { byAttribute("name", "jwt.verifySignature.button") }
            assertFalse(verify.isEnabled())
            assertTrue(Instant.now().epochSecond < expiresAt, "Expiration setup must finish before the token expires")
            assertFalse(explorer.hasVisibleComponent(expirationMessage))
            assertFalse(claims.hasErrorMarker("exp"))
            expirationMessage.waitFound(90.seconds).waitContainsText("Token expired")
            assertTrue(claims.hasErrorMarker("exp"))
            assertEquals(expirationRow, claims.onEdt(SwingClaimsTable::class) { getSelectedRow() })

            explorer.hs256Secret().replaceFieldText(secret)
            explorer.x { byVisibleText("Payload") }.click()
            explorer.verifySignature("Signature verified")
            expirationMessage.waitContainsText("Token expired")
            val token = explorer.encodedInput().text()

            selectTimestampFormat("Unix timestamp")
            expirationMessage.waitContainsText("Token expired at $expiresAt")
            assertEquals(expiresAt.toString(), claims.claimValue("exp"))
            selectTimestampFormat("ISO (UTC)")
            val isoExpiry = Instant.ofEpochSecond(expiresAt).toString()
            expirationMessage.waitContainsText("Token expired at $isoExpiry")
            assertEquals(isoExpiry, claims.claimValue("exp"))
            selectTimestampFormat("Relative")
            val relativeDate = Regex("(?:just now|.+ ago)")
            waitFor("Expiration warning uses relative time") {
                relativeDate.matches(expirationMessage.allTextAsString().substringAfter("Token expired ", "").trim())
            }
            assertTrue(relativeDate.matches(claims.claimValue("exp")))
            assertTrue(claims.hasErrorMarker("exp"))
            assertEquals(token, explorer.encodedInput().text())
        }
    }
    @Test
    fun rsaPasteNormalizesOnlyKeyEditorsAndSupportsUndo(@TempDir tempProject: Path) {
        val literal = "line1\\nline2"
        val normalized = "line1\nline2"
        Files.writeString(tempProject.resolve("source.txt"), literal)
        Files.writeString(tempProject.resolve("other.txt"), "unrelated editor")

        withJwtIde("rsa-paste-scope-and-undo", tempProject) {
            val clipboard = Toolkit.getDefaultToolkit().systemClipboard
            val previous = clipboard.getContents(null)
            try {
                openProjectViewToolWindow().tree().doubleClickPath("source.txt", fullMatch = false)
                val sourceEditor = codeEditor()
                assertEquals(literal, sourceEditor.text)
                sourceEditor.click()
                sourceEditor.keyboard {
                    hotKey(shortcutModifier, KeyEvent.VK_A)
                    hotKey(shortcutModifier, KeyEvent.VK_C)
                }
                waitFor("Source editor copied the literal escape") {
                    clipboard.isDataFlavorAvailable(DataFlavor.stringFlavor) && clipboard.getData(DataFlavor.stringFlavor) == literal
                }

                val explorer = openJwtExplorer()
                explorer.encodedInput().replaceText(jwtToken("{\"sub\":\"paste test\"}", "RS256"))
                explorer.x { byVisibleText("RS256") }.click()
                val publicKey = explorer.rsaPublicKey()
                val privateKey = explorer.rsaPrivateKey()
                for (key in listOf(publicKey, privateKey)) {
                    assertEquals("", key.rsaText())
                    key.editor().click()
                    key.editor().keyboard { hotKey(shortcutModifier, KeyEvent.VK_V) }
                    key.checkPasteUndoRedo(normalized)
                }

                val publicEditor = publicKey.editor()
                publicEditor.click()
                publicEditor.keyboard {
                    hotKey(shortcutModifier, KeyEvent.VK_A)
                    backspace()
                }
                waitFor("Public key cleared before Paste from History") { publicKey.rsaText().isEmpty() }
                driver.invokeAction("PasteMultiple", now = false, component = publicEditor.component)
                val history = driver.ui.dialog(title = "Choose Content to Paste")
                history.x { byAccessibleName("Paste") }.click()
                history.waitNotFound()
                publicKey.checkPasteUndoRedo(normalized)

                for (name in listOf("source.txt", "other.txt")) {
                    openProjectViewToolWindow().tree().doubleClickPath(name, fullMatch = false)
                    val editor = codeEditor()
                    assertEquals(name, editor.editor.getVirtualFile().getName())
                    editor.click()
                    editor.keyboard {
                        hotKey(shortcutModifier, KeyEvent.VK_A)
                        backspace()
                        hotKey(shortcutModifier, KeyEvent.VK_V)
                    }
                    waitFor("Pasting into $name keeps the literal escape") { editor.text == literal }
                }
            } finally {
                if (clipboard.isDataFlavorAvailable(DataFlavor.stringFlavor) && clipboard.getData(DataFlavor.stringFlavor) == literal) {
                    clipboard.setContents(previous ?: StringSelection(""), null)
                }
            }
        }
    }
    @Test
    fun hmacInputsStayWithTheirProject(@TempDir tempProject: Path) {
        val projectA = Files.createDirectory(tempProject.resolve("jwt-test-project-a"))
        val projectB = Files.createDirectory(tempProject.resolve("jwt-test-project-b"))
        Files.writeString(projectB.resolve("README.md"), "# Second JWT UI test project")
        val secretA = "project-A-secret"
        val secretB = "project-B-secret"

        withJwtIde("project-local-hmac-inputs", projectA) {
            val frameA = this
            val explorerA = frameA.openJwtExplorer()
            val tokenA = explorerA.createHs256Token(secretA)
            explorerA.verifySignature("Signature verified")

            driver.openInNewFrame(projectB)
            driver.projectIdeFrame(projectB.fileName.toString()) {
                val frameB = this
                val explorerB = frameB.openJwtExplorer()
                val tokenB = explorerB.createHs256Token(secretB)
                assertNotEquals(tokenA, tokenB)
                explorerB.verifySignature("Signature verified")

                explorerB.encodedInput().replaceText(tokenA)
                assertEquals(secretB, explorerB.hs256Secret().fieldText())
                explorerB.verifySignature("Signature doesn’t match this token and key")
                explorerB.encodedInput().replaceText(tokenB)
                explorerB.verifySignature("Signature verified")

                frameA.toFront()
                assertEquals(tokenA, explorerA.encodedInput().text())
                assertEquals(secretA, explorerA.hs256Secret().fieldText())
                explorerA.x { byAccessibleName("Reset") }.click()
                assertEquals("", explorerA.encodedInput().text())
                explorerA.encodedInput().replaceText(tokenA)
                assertEquals("", explorerA.hs256Secret().fieldText())
                explorerA.x { byAccessibleName("Reset") }.click()

                frameB.toFront()
                assertEquals(tokenB, explorerB.encodedInput().text())
                assertEquals(secretB, explorerB.hs256Secret().fieldText())
                explorerB.encodedInput().replaceText(tokenA)
                explorerB.verifySignature("Signature doesn’t match this token and key")
                explorerB.encodedInput().replaceText(tokenB)
                explorerB.verifySignature("Signature verified")
            }
        }
    }
    @Test
    fun rsaDefaultsRefreshPreservesLocalEdits(@TempDir tempProject: Path) {
        val pairA = writeRsaKeys(tempProject.resolve("pair-a"))
        val pairB = writeRsaKeys(tempProject.resolve("pair-b"))
        val publicA = Files.readString(pairA.first).trim()
        val privateA = Files.readString(pairA.second).trim()
        val publicB = Files.readString(pairB.first).trim()
        val privateB = Files.readString(pairB.second).trim()

        withJwtIde("rsa-defaults-refresh", tempProject) {
            saveRsaKeyPaths(pairA)
            val explorer = openJwtExplorer()
            val input = explorer.x { byAttribute("name", "jwt.encoded.input") }
            val newJwt = explorer.openNewJwt("RS256")
            newJwt.waitForRsaKeyText(publicA, privateA)
            newJwt.x { byAccessibleName("OK") }.click()
            newJwt.waitNotFound()
            val token = input.text()
            assertEquals("RS256", tokenAlgorithm(token))

            explorer.x { byAccessibleName("Reset") }.click()
            input.replaceText(token)
            explorer.x { byVisibleText("RS256") }.click()
            explorer.waitForRsaKeyText(publicA, privateA)

            saveRsaKeyPaths(pairB)
            explorer.waitForRsaKeyText(publicB, privateB)
            val localDraft = "local public key draft"
            explorer.rsaPublicKey().replaceRsaText(localDraft)
            saveRsaKeyPaths(pairA)

            val freshDialog = explorer.openNewJwt("RS256")
            freshDialog.waitForRsaKeyText(publicA, privateA)
            freshDialog.x { byAccessibleName("Cancel") }.click()
            freshDialog.waitNotFound()
            assertEquals(localDraft, explorer.rsaPublicKey().rsaText())
            assertEquals(privateB, explorer.rsaPrivateKey().rsaText().trim())
            assertEquals(token, input.text())
        }
    }

    @Test
    fun rsaDefaultsAndMalformedKeys(@TempDir tempProject: Path) {
        val keys = writeRsaKeys(tempProject)
        val publicPem = Files.readString(keys.first).trim()
        val privatePem = Files.readString(keys.second).trim()

        withJwtIde("rsa-defaults-and-malformed-keys", tempProject) {
            saveRsaKeyPaths(keys)
            val explorer = openJwtExplorer()
            val encodedInput = explorer.x { byAttribute("name", "jwt.encoded.input") }
            val dialog = explorer.openNewJwt("RS256")
            waitFor("Configured RSA keys loaded in New JWT") {
                dialog.rsaPublicKey().rsaText().trim() == publicPem && dialog.rsaPrivateKey().rsaText().trim() == privatePem
            }

            val ok = dialog.x { byAccessibleName("OK") }
            val dialogPrivateKey = dialog.rsaPrivateKey()
            dialogPrivateKey.replaceRsaText("not a PEM")
            ok.click()
            waitFor("Malformed private key marked on its field") { dialogPrivateKey.rsaOutline() == "error" }
            assertNotEquals("error", dialog.rsaPublicKey().rsaOutline())
            assertEquals("", encodedInput.text())

            dialogPrivateKey.replaceRsaText(privatePem)
            waitFor("New JWT ready to retry signing") { ok.isEnabled() }
            ok.click()
            dialog.waitNotFound()
            val token = encodedInput.text()
            assertEquals("RS256", tokenAlgorithm(token))
            explorer.x { byVisibleText("RS256") }.click()
            val publicKey = explorer.rsaPublicKey()
            val privateKey = explorer.rsaPrivateKey()
            val acceptedPublicText = publicKey.rsaText()
            val acceptedPrivateText = privateKey.rsaText()
            val verify = explorer.x { byAttribute("name", "jwt.verifySignature.button") }
            val status = explorer.x { byAttribute("name", "jwt.signature.message") }
            publicKey.replaceRsaText("not a PEM")
            verify.click()
            status.waitContainsText("Signature verification failed: Unable to parse RSA public key")
            publicKey.replaceRsaText(acceptedPublicText)
            verify.click()
            status.waitContainsText("Signature verified")

            val canceled = explorer.openNewJwt("RS256")
            waitFor("Configured keys loaded in the new dialog") { canceled.rsaPrivateKey().rsaText().trim() == privatePem }
            canceled.rsaPrivateKey().replaceRsaText("canceled draft")
            canceled.x { byAccessibleName("Cancel") }.click()
            canceled.waitNotFound()
            assertEquals(token, encodedInput.text())
            assertEquals(acceptedPublicText, publicKey.rsaText())
            assertEquals(acceptedPrivateText, privateKey.rsaText())
        }
    }
    @Test
    fun m3NewTokenDraftsAndAcceptance(@TempDir tempProject: Path) {
        Files.writeString(tempProject.resolve("README.md"), "# Temporary JWT UI test project")

        Starter.newContext(
            testName = "m3-new-token-drafts-and-acceptance",
            testCase = TestCase(IdeProductProvider.IC, LocalProjectInfo(tempProject)).withVersion("2024.3")
        ).apply {
            PluginConfigurator(this).installPluginFromPath(Path.of(requireNotNull(System.getProperty("path.to.build.plugin"))))
        }.runIdeWithDriver(runTimeout = 3.minutes).useDriverAndCloseIde {
            waitForIndicators(1.minutes)
            ideFrame {
                invokeAction("ActivateJWTToolWindow")

                val jwtExplorer = x { byType("com.github.novotnyr.idea.jwt.JwtExplorer") }
                val encodedInput = jwtExplorer.x { byAttribute("name", "jwt.encoded.input") }
                val originalToken = jwtToken("{\"sub\":\"original\"}")
                encodedInput.replaceText(originalToken)
                jwtExplorer.x { byVisibleText("HS256") }.click()
                jwtExplorer.x { byType("javax.swing.JTextField") }.replaceFieldText("window-secret")

                jwtExplorer.x { byAccessibleName("New JWT") }.click()
                val canceledDialog = driver.ui.dialog(title = "New JWT")
                val canceledAlgorithm = canceledDialog.x { byType("javax.swing.JComboBox") }
                val canceledSecret = canceledDialog.x { byType("javax.swing.JTextField") }
                assertEquals("HS256", canceledAlgorithm.selectedItem())
                assertEquals("", canceledSecret.fieldText())
                canceledSecret.replaceFieldText("draft-256")
                canceledAlgorithm.selectItem("HS384")
                val hs384DraftSecret = canceledDialog.x { byType("javax.swing.JTextField") }
                assertEquals("", hs384DraftSecret.fieldText())
                hs384DraftSecret.replaceFieldText("draft-384")
                canceledAlgorithm.selectItem("HS256")
                assertEquals("draft-256", canceledDialog.x { byType("javax.swing.JTextField") }.fieldText())
                canceledDialog.x { byAccessibleName("Cancel") }.click()
                canceledDialog.waitNotFound()

                assertEquals(originalToken, encodedInput.text())
                jwtExplorer.x { byVisibleText("HS256") }.click()
                assertEquals("window-secret", jwtExplorer.x { byType("javax.swing.JTextField") }.fieldText())

                jwtExplorer.x { byAccessibleName("New JWT") }.click()
                val acceptedDialog = driver.ui.dialog(title = "New JWT")
                val acceptedAlgorithm = acceptedDialog.x { byType("javax.swing.JComboBox") }
                assertEquals("HS256", acceptedAlgorithm.selectedItem())
                val acceptedSecret = acceptedDialog.x { byType("javax.swing.JTextField") }
                assertEquals("", acceptedSecret.fieldText())
                acceptedSecret.replaceFieldText("accepted-256")
                acceptedDialog.x { byAccessibleName("OK") }.click()
                acceptedDialog.waitNotFound()

                val acceptedHs256Token = encodedInput.text()
                assertNotEquals(originalToken, acceptedHs256Token)
                jwtExplorer.x { byVisibleText("HS256") }.click()
                assertEquals("accepted-256", jwtExplorer.x { byType("javax.swing.JTextField") }.fieldText())
                jwtExplorer.x { byAttribute("name", "jwt.verifySignature.button") }.click()
                jwtExplorer.x { byAttribute("name", "jwt.signature.message") }.waitContainsText("Signature verified")

                jwtExplorer.x { byAccessibleName("New JWT") }.click()
                val hs384Dialog = driver.ui.dialog(title = "New JWT")
                hs384Dialog.x { byType("javax.swing.JComboBox") }.selectItem("HS384")
                hs384Dialog.x { byType("javax.swing.JTextField") }.replaceFieldText("accepted-384")
                hs384Dialog.x { byAccessibleName("OK") }.click()
                hs384Dialog.waitNotFound()
                val acceptedHs384Token = encodedInput.text()
                assertNotEquals(acceptedHs256Token, acceptedHs384Token)

                encodedInput.replaceText(acceptedHs256Token)
                jwtExplorer.x { byVisibleText("HS256") }.click()
                assertEquals("accepted-256", jwtExplorer.x { byType("javax.swing.JTextField") }.fieldText())
                encodedInput.replaceText(acceptedHs384Token)
                jwtExplorer.x { byVisibleText("HS384") }.click()
                assertEquals("accepted-384", jwtExplorer.x { byType("javax.swing.JTextField") }.fieldText())
            }
        }
    }

    @Test
    fun m8EncodedJwtHighlightAndUnsupportedAlgorithm(@TempDir tempProject: Path) {
        Files.writeString(tempProject.resolve("README.md"), "# Temporary JWT UI test project")

        Starter.newContext(
            testName = "m8-unsupported-algorithm",
            testCase = TestCase(IdeProductProvider.IC, LocalProjectInfo(tempProject)).withVersion("2024.3")
        ).apply {
            PluginConfigurator(this).installPluginFromPath(Path.of(requireNotNull(System.getProperty("path.to.build.plugin"))))
        }.runIdeWithDriver(runTimeout = 3.minutes).useDriverAndCloseIde {
            waitForIndicators(1.minutes)
            ideFrame {
                invokeAction("ActivateJWTToolWindow")

                val jwtExplorer = x { byType("com.github.novotnyr.idea.jwt.JwtExplorer") }
                val encodedInput = jwtExplorer.x { byAttribute("name", "jwt.encoded.input") }
                val parsedTabs = jwtExplorer.x { byAttribute("name", "jwt.parsed.tabs") }

                val firstToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJ1c2VyIn0.c2ln"
                encodedInput.replaceText(firstToken)
                assertEquals(firstToken, encodedInput.text())
                encodedInput.assertPayloadHighlight(firstToken)

                val replacementToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJ1c2VyMiJ9.c2ln"
                encodedInput.replaceText(replacementToken)
                assertEquals(replacementToken, encodedInput.text())
                encodedInput.assertPayloadHighlight(replacementToken)

                encodedInput.replaceText("header.payload")
                assertEquals("header.payload", encodedInput.text())
                assertTrue(encodedInput.highlightOffsets().isEmpty())
                encodedInput.replaceText(replacementToken)
                encodedInput.assertPayloadHighlight(replacementToken)
                encodedInput.replaceText("$replacementToken.")
                assertEquals("$replacementToken.", encodedInput.text())
                assertTrue(encodedInput.highlightOffsets().isEmpty())

                jwtExplorer.x { byVisibleText("Header") }.click()
                assertEquals("Header", parsedTabs.selectedTabTitle())
                jwtExplorer.x { byAccessibleName("Reset") }.click()
                assertEquals("", encodedInput.text())
                assertTrue(encodedInput.highlightOffsets().isEmpty())
                assertEquals("Paste or type JWT here", encodedInput.placeholderText())
                assertEquals("Payload", parsedTabs.selectedTabTitle())
                assertEquals("Signature", parsedTabs.tabTitleAt(2))

                val unsupportedToken = "eyJhbGciOiJIUzUxMiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJtYW51YWwifQ.c2ln"
                encodedInput.replaceText(unsupportedToken)
                encodedInput.assertPayloadHighlight(unsupportedToken)
                assertEquals("Signature", parsedTabs.tabTitleAt(2))
                jwtExplorer.x { byVisibleText("Signature") }.click()
                assertEquals("Signature", parsedTabs.selectedTabTitle())
                parsedTabs.waitContainsText("Unsupported algorithm: HS512")

                val verifyButton = jwtExplorer.x { byAttribute("name", "jwt.verifySignature.button") }
                val verificationInputHint = jwtExplorer.x { byAttribute("name", "jwt.verification.input.hint") }
                assertFalse(verifyButton.isEnabled())
                assertFalse(jwtExplorer.hasVisibleComponent(verificationInputHint))

                jwtExplorer.x { byVisibleText("Payload") }.click()
                val claimsTable = jwtExplorer.table { byAttribute("name", "claimsTable") }
                val subjectRows = claimsTable.content().filterValues { it[0] == "sub" }.keys
                assertEquals(1, subjectRows.size, "Expected exactly one sub claim in the Payload table")
                claimsTable.doubleClickCell(subjectRows.single(), 0)

                val claimDialog = driver.ui.dialog(title = "View JWT Claim")
                claimDialog.x { byAttribute("name", "jwt.claim.readOnly.banner") }
                    .waitContainsText("The token's algorithm is not supported.")
                claimDialog.x { byAccessibleName("Cancel") }.click()
                claimDialog.waitNotFound()
                assertEquals(unsupportedToken, encodedInput.text())
            }
        }
    }

    @Test
    fun m9ScratchFileFocusAndFormatting(@TempDir tempProject: Path) {
        Files.writeString(tempProject.resolve("README.md"), "# Temporary JWT UI test project")
        val unrelatedText = "{\"untouched\":true}"
        Files.writeString(tempProject.resolve("unrelated.json"), unrelatedText)
        val codeStyles = tempProject.resolve(".idea/codeStyles")
        Files.createDirectories(codeStyles)
        Files.writeString(
            codeStyles.resolve("codeStyleConfig.xml"),
            """
                <component name="ProjectCodeStyleConfiguration">
                  <state><option name="USE_PER_PROJECT_SETTINGS" value="true" /></state>
                </component>
            """.trimIndent()
        )
        Files.writeString(
            codeStyles.resolve("Project.xml"),
            """
                <component name="ProjectCodeStyleConfiguration">
                  <code_scheme name="Project" version="173">
                    <codeStyleSettings language="JSON">
                      <indentOptions>
                        <option name="INDENT_SIZE" value="4" />
                        <option name="CONTINUATION_INDENT_SIZE" value="4" />
                        <option name="TAB_SIZE" value="4" />
                      </indentOptions>
                    </codeStyleSettings>
                  </code_scheme>
                </component>
            """.trimIndent()
        )

        Starter.newContext(
            testName = "m9-scratch-file-focus-and-formatting",
            testCase = TestCase(IdeProductProvider.IC, LocalProjectInfo(tempProject)).withVersion("2024.3")
        ).apply {
            PluginConfigurator(this).installPluginFromPath(Path.of(requireNotNull(System.getProperty("path.to.build.plugin"))))
        }.runIdeWithDriver(runTimeout = 3.minutes).useDriverAndCloseIde {
            waitForIndicators(1.minutes)
            ideFrame {
                openProjectViewToolWindow().tree().doubleClickPath("unrelated.json", fullMatch = false)
                val editorTabs = x("//div[@class='EditorTabs']")
                assertEquals("unrelated.json", codeEditor().editor.getVirtualFile().getName())
                assertEquals(unrelatedText, codeEditor().text)

                invokeAction("ActivateJWTToolWindow")
                val jwtExplorer = x { byType("com.github.novotnyr.idea.jwt.JwtExplorer") }
                val encodedInput = jwtExplorer.x { byAttribute("name", "jwt.encoded.input") }
                val scratchAction = jwtExplorer.x { byAccessibleName("Create scratch file from payload") }

                val firstPayload = "{\"outer\":{\"value\":1}}"
                encodedInput.replaceText(jwtToken(firstPayload))
                scratchAction.click()
                val firstScratchEditor = codeEditor()
                firstScratchEditor.waitIsFocusOwner()
                val firstScratchName = firstScratchEditor.editor.getVirtualFile().getName()
                assertTrue(firstScratchName.startsWith("jwt-") && firstScratchName.endsWith(".json"))
                assertEquals("{\n    \"outer\": {\n        \"value\": 1\n    }\n}", firstScratchEditor.text.trimEnd())

                editorTabs.x { byVisibleText("unrelated.json") }.click()
                assertEquals("unrelated.json", codeEditor().editor.getVirtualFile().getName())
                assertEquals(unrelatedText, codeEditor().text)

                val secondPayload = "{\"other\":\"second\"}"
                encodedInput.replaceText(jwtToken(secondPayload))
                scratchAction.click()
                val secondScratchEditor = codeEditor()
                secondScratchEditor.waitIsFocusOwner()
                val secondScratchName = secondScratchEditor.editor.getVirtualFile().getName()
                assertTrue(secondScratchName.startsWith("jwt-") && secondScratchName.endsWith(".json"))
                assertTrue(firstScratchName != secondScratchName, "A different payload should select a different scratch file")
                assertEquals("{\n    \"other\": \"second\"\n}", secondScratchEditor.text.trimEnd())
                editorTabs.x { byVisibleText("unrelated.json") }.click()
                assertEquals("unrelated.json", codeEditor().editor.getVirtualFile().getName())
                assertEquals(unrelatedText, codeEditor().text)
            }
        }
    }
}

private fun withJwtIde(testName: String, project: Path, test: IdeaFrameUI.() -> Unit) {
    Files.writeString(project.resolve("README.md"), "# Temporary JWT UI test project")
    Starter.newContext(
        testName = testName,
        testCase = TestCase(IdeProductProvider.IC, LocalProjectInfo(project)).withVersion("2024.3")
    ).apply {
        PluginConfigurator(this).installPluginFromPath(Path.of(requireNotNull(System.getProperty("path.to.build.plugin"))))
    }.runIdeWithDriver(runTimeout = 3.minutes).useDriverAndCloseIde {
        waitForIndicators(1.minutes)
        ideFrame(test)
    }
}

private fun IdeaFrameUI.openJwtExplorer(): UiComponent {
    driver.invokeAction("ActivateJWTToolWindow", component = component)
    return x { byType("com.github.novotnyr.idea.jwt.JwtExplorer") }
}

private fun IdeaFrameUI.setJwtPluginEnabled(enabled: Boolean) {
    driver.invokeAction("ShowSettings", now = false, component = component)
    val settings = driver.ui.settingsDialog()
    settings.openTreeSettingsSection("Plugins", fullMatch = false)
    settings.installedTab.click()
    settings.searchPluginTextField.replaceFieldText("JWT")
    val plugin = settings.x("//div[@class='ListPluginComponent'][./div[@text='JWT (JSON Web Token) Analyzer']]")
    val checkbox = plugin.x { byType("com.intellij.ide.plugins.newui.ListPluginComponent\$2") }
    waitFor("Installed JWT plugin checkbox is ready") {
        checkbox.onEdt(SwingCheckBox::class) { isShowing() && isEnabled() }
    }
    checkbox.onEdt(SwingCheckBox::class) {
        assertEquals(!enabled, isSelected())
        doClick(0)
    }
    waitFor("Installed JWT plugin checkbox changed") {
        checkbox.onEdt(SwingCheckBox::class) { isSelected() } == enabled
    }
    settings.x { byAccessibleName("OK") }.click()
    settings.waitNotFound()
}

private fun Driver.hasJwtToolWindow(project: Project): Boolean = withContext(OnDispatcher.EDT) {
    utility<ToolWindowManager>().getInstance(project).getToolWindow("JWT") != null
}

private fun Driver.attachDisposalProbe(explorer: UiComponent, debugName: String): PlatformDisposable {
    val probe = utility<PlatformDisposer>().newCheckedDisposable(debugName)
    explorer.onEdt(RemoteJwtExplorer::class) {
        this@attachDisposalProbe.utility<PlatformDisposer>().register(this, probe)
    }
    return probe
}

private fun Driver.isDisposed(disposable: PlatformDisposable): Boolean =
    utility<PlatformDisposer>().isDisposed(disposable)

@Remote("com.intellij.openapi.Disposable")
private interface PlatformDisposable

@Remote("com.intellij.openapi.util.Disposer")
private interface PlatformDisposer {
    fun newCheckedDisposable(debugName: String): PlatformDisposable
    fun register(parent: PlatformDisposable, child: PlatformDisposable)
    fun isDisposed(disposable: PlatformDisposable): Boolean
}

@Remote("com.github.novotnyr.idea.jwt.JwtExplorer")
private interface RemoteJwtExplorer : PlatformDisposable

@Remote("javax.swing.JCheckBox")
private interface SwingCheckBox {
    fun isShowing(): Boolean
    fun isEnabled(): Boolean
    fun isSelected(): Boolean
    fun doClick(pressTime: Int)
}

private fun Driver.openInNewFrame(path: Path) {
    val fixturePath = path.toRealPath().toString()
    // Only trust the generated fixture in this test's disposable IDE configuration.
    utility<TrustedProjectPaths>().getInstance().addTrustedPath(fixturePath)
    requireNotNull(utility<ProjectOpening>().openOrImport(fixturePath, null, true))
    waitFor("Two initialized projects") {
        val projects = getOpenProjects()
        projects.size == 2 && projects.all { it.isInitialized() }
    }
}

@Remote("com.intellij.ide.impl.TrustedPathsSettings")
private interface TrustedProjectPaths {
    fun getInstance(): TrustedProjectPaths
    fun addTrustedPath(path: String)
}

@Remote("com.intellij.ide.impl.ProjectUtil")
private interface ProjectOpening {
    fun openOrImport(path: String, projectToClose: Project?, forceOpenInNewFrame: Boolean): Project?
}

private fun UiComponent.encodedInput() = x { byAttribute("name", "jwt.encoded.input") }

private fun JTableUiComponent.rowForClaim(name: String): Int = content().entries.single { it.value[0] == name }.key

private fun JTableUiComponent.claimValue(name: String): String = content().values.single { it[0] == name }.getValue(1)

private fun JTableUiComponent.hasErrorMarker(name: String): Boolean {
    val row = rowForClaim(name)
    return onEdt(SwingClaimsTable::class) {
        prepareRenderer(getCellRenderer(row, 1), row, 1).getComponents().any { it.isVisible() && it.getIcon() != null }
    }
}

private fun UiComponent.addTimestampClaim(name: String, value: () -> Long): Long {
    click()
    driver.ui.list { byType("com.intellij.ui.popup.list.ListPopupImpl\$MyList") }.clickItem("New timesta", fullMatch = false)
    val dialog = driver.ui.dialog(title = "Add JWT Claim")
    dialog.x { byAttribute("name", "jwt.claim.name") }.replaceFieldText(name)
    val timestamp = value()
    dialog.x { byAttribute("name", "jwt.claim.value") }.replaceFieldText(timestamp.toString())
    dialog.x { byAccessibleName("OK") }.click()
    dialog.waitNotFound()
    return timestamp
}

private fun IdeaFrameUI.selectTimestampFormat(format: String) {
    x { byAccessibleName("JWT Tool Window") }.x { byAccessibleName("Options") }.click()
    val timestampMenu = driver.ui.x { byVisibleText("Timestamp format") }.waitFound()
    timestampMenu.moveMouse()
    val entries = driver.ui.xx("//div[@class='ActionMenuItem' and @visible_text='$format']")
    val entry = checkNotNull(waitFor("Visible timestamp format: $format",
        getter = { entries.list().firstOrNull { it.component.isShowing() } }, checker = { it != null }))
    // A diagonal mouse move to the submenu can pass over and open a sibling menu.
    entry.onEdt(SwingMenuItem::class) { doClick(0) }
    driver.withContext(OnDispatcher.EDT) { utility<SwingMenuSelection>().defaultManager().clearSelectedPath() }
}

@Remote("javax.swing.JMenuItem")
private interface SwingMenuItem {
    fun doClick(pressTime: Int)
}

@Remote("javax.swing.MenuSelectionManager")
private interface SwingMenuSelection {
    fun defaultManager(): SwingMenuSelection
    fun clearSelectedPath()
}

@Remote("javax.swing.JTable")
private interface SwingClaimsTable {
    fun getCellRenderer(row: Int, column: Int): SwingClaimRenderer
    fun prepareRenderer(renderer: SwingClaimRenderer, row: Int, column: Int): SwingClaimCell
    fun getSelectedRow(): Int
}

@Remote("javax.swing.table.TableCellRenderer")
private interface SwingClaimRenderer

@Remote("java.awt.Container")
private interface SwingClaimCell {
    fun getComponents(): Array<SwingClaimCellLabel>
}

@Remote("javax.swing.JLabel")
private interface SwingClaimCellLabel {
    fun isVisible(): Boolean
    fun getIcon(): SwingClaimMarker?
}

@Remote("javax.swing.Icon")
private interface SwingClaimMarker

private fun UiComponent.hs256Secret(): UiComponent {
    x { byVisibleText("HS256") }.click()
    return x { byType("javax.swing.JTextField") }
}

private fun UiComponent.createHs256Token(secret: String): String {
    val dialog = openNewJwt("HS256")
    dialog.x { byType("javax.swing.JTextField") }.replaceFieldText(secret)
    dialog.x { byAccessibleName("OK") }.click()
    dialog.waitNotFound()
    assertEquals(secret, hs256Secret().fieldText())
    return encodedInput().text().also { assertEquals("HS256", tokenAlgorithm(it)) }
}

private fun UiComponent.verifySignature(expected: String) {
    val button = x { byAttribute("name", "jwt.verifySignature.button") }
    waitFor("Verify Signature is enabled") { button.isEnabled() }
    button.click()
    x { byAttribute("name", "jwt.signature.message") }.waitContainsText(expected)
}

private fun UiComponent.openNewJwt(algorithm: String): UiComponent {
    x { byAccessibleName("New JWT") }.click()
    return driver.ui.dialog(title = "New JWT").also { dialog ->
        dialog.x { byType("javax.swing.JComboBox") }.selectItem(algorithm)
    }
}

private fun tokenAlgorithm(token: String): String {
    val header = Base64.getUrlDecoder().decode(token.substringBefore('.')).decodeToString()
    return requireNotNull(Regex("\"alg\"\\s*:\\s*\"([^\"]+)\"").find(header)).groupValues[1]
}

private fun UiComponent.rsaPublicKey() = x { byAttribute("name", "jwt.rs256.publicKey") }

private fun UiComponent.rsaPrivateKey() = x { byAttribute("name", "jwt.rs256.privateKey") }

private fun UiComponent.waitForRsaKeyText(publicKey: String, privateKey: String) {
    val publicField = rsaPublicKey()
    val privateField = rsaPrivateKey()
    waitFor("Expected RSA key pair loaded") {
        publicField.rsaText().trim() == publicKey && privateField.rsaText().trim() == privateKey
    }
}

private fun UiComponent.rsaText(): String = onEdt(RsaEditorTextField::class) { getText() }

private fun UiComponent.rsaOutline(): String? = onEdt(RsaEditorTextField::class) { getClientProperty("JComponent.outline") as? String }

private fun UiComponent.replaceRsaText(text: String) = onEdt(RsaEditorTextField::class) { setText(text) }

@Remote("com.intellij.ui.EditorTextField")
private interface RsaEditorTextField {
    fun getText(): String
    fun setText(text: String)
    fun getClientProperty(key: Any): Any?
}

private val shortcutModifier = if (System.getProperty("os.name").startsWith("Mac")) KeyEvent.VK_META else KeyEvent.VK_CONTROL

private fun UiComponent.checkPasteUndoRedo(expected: String) {
    waitFor("RSA paste normalized the newline") { rsaText() == expected }
    val editor = editor().component
    driver.invokeAction("\$Undo", component = editor)
    waitFor("Undo restored the empty RSA input") { rsaText().isEmpty() }
    driver.invokeAction("\$Redo", component = editor)
    waitFor("Redo restored the normalized newline") { rsaText() == expected }
}

private fun jwtToken(payload: String, algorithm: String = "HS256"): String {
    val header = "{\"alg\":\"$algorithm\",\"typ\":\"JWT\"}"
    val encodedHeader = Base64.getUrlEncoder().withoutPadding().encodeToString(header.toByteArray())
    val encodedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray())
    return "$encodedHeader.$encodedPayload.c2ln"
}

private fun hs256Token(payload: String, secret: String): String {
    val unsigned = jwtToken(payload).substringBeforeLast('.')
    val signer = Mac.getInstance("HmacSHA256")
    signer.init(SecretKeySpec(secret.toByteArray(), signer.algorithm))
    return "$unsigned.${Base64.getUrlEncoder().withoutPadding().encodeToString(signer.doFinal(unsigned.toByteArray()))}"
}

private fun rs256Token(payload: String, privatePem: String): String {
    val unsigned = jwtToken(payload, "RS256").substringBeforeLast('.')
    val pemBody = privatePem.lineSequence().filterNot { it.startsWith("-----") }.joinToString("")
    val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(pemBody)))
    val signer = Signature.getInstance("SHA256withRSA")
    signer.initSign(key)
    signer.update(unsigned.toByteArray())
    return "$unsigned.${Base64.getUrlEncoder().withoutPadding().encodeToString(signer.sign())}"
}

private fun UiComponent.replaceText(text: String) = onEdt(SwingEncodedInput::class) { setText(text) }

private fun UiComponent.text(): String = onEdt(SwingEncodedInput::class) { getText() }

private fun UiComponent.replaceFieldText(text: String) = onEdt(SwingTextField::class) { setText(text) }

private fun UiComponent.fieldText(): String = onEdt(SwingTextField::class) { getText() }

private fun UiComponent.selectItem(item: String) = onEdt(SwingComboBox::class) { setSelectedItem(item) }

private fun UiComponent.selectedItem(): String? = onEdt(SwingComboBox::class) { getSelectedItem() as? String }

private fun UiComponent.placeholderText(): String = onEdt(SwingEncodedInput::class) { getEmptyText().getText() }

private fun UiComponent.assertPayloadHighlight(token: String) {
    val payloadStart = token.indexOf('.') + 1
    val payloadEnd = token.indexOf('.', payloadStart)
    assertEquals(listOf(payloadStart to payloadEnd), highlightOffsets())
}

private fun UiComponent.highlightOffsets(): List<Pair<Int, Int>> = onEdt(SwingEncodedInput::class) {
    getHighlighter().getHighlights().map { it.getStartOffset() to it.getEndOffset() }
}

private fun UiComponent.selectedTabTitle(): String = onEdt(SwingTabbedPane::class) {
    getTitleAt(getSelectedIndex())
}

private fun UiComponent.tabTitleAt(index: Int): String = onEdt(SwingTabbedPane::class) { getTitleAt(index) }

private fun <T : Any, R> UiComponent.onEdt(type: KClass<T>, action: T.() -> R): R {
    val target = component
    return driver.withContext(OnDispatcher.EDT) { cast(target, type).action() }
}

@Remote("com.intellij.ui.components.JBTextArea")
private interface SwingEncodedInput {
    fun getText(): String
    fun setText(text: String)
    fun getEmptyText(): SwingStatusText
    fun getHighlighter(): SwingHighlighter
}

@Remote("javax.swing.JTextField")
private interface SwingTextField {
    fun getText(): String
    fun setText(text: String)
    fun isEditable(): Boolean
}

@Remote("javax.swing.JEditorPane")
private interface SwingEditorPane {
    fun getText(): String
}

@Remote("javax.swing.JComboBox")
private interface SwingComboBox {
    fun getSelectedItem(): Any?
    fun setSelectedItem(item: Any?)
}

@Remote("com.intellij.util.ui.StatusText")
private interface SwingStatusText {
    fun getText(): String
}

@Remote("javax.swing.text.Highlighter")
private interface SwingHighlighter {
    fun getHighlights(): Array<SwingHighlight>
}

@Remote("javax.swing.text.Highlighter\$Highlight")
private interface SwingHighlight {
    fun getStartOffset(): Int
    fun getEndOffset(): Int
}

@Remote("javax.swing.JTabbedPane")
private interface SwingTabbedPane {
    fun getSelectedIndex(): Int
    fun getTitleAt(index: Int): String
    fun getSelectedComponent(): Component
}