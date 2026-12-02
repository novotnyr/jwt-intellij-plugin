package com.github.novotnyr.idea.jwt

import com.intellij.driver.client.Remote
import com.intellij.driver.model.OnDispatcher
import com.intellij.driver.sdk.invokeAction
import com.intellij.driver.sdk.ui.components.UiComponent
import com.intellij.driver.sdk.ui.components.UiComponent.Companion.waitNotFound
import com.intellij.driver.sdk.ui.components.dialog
import com.intellij.driver.sdk.ui.components.ideFrame
import com.intellij.driver.sdk.ui.components.table
import com.intellij.driver.sdk.ui.ui
import com.intellij.driver.sdk.waitForIndicators
import com.intellij.ide.starter.driver.engine.runIdeWithDriver
import com.intellij.ide.starter.ide.IdeProductProvider
import com.intellij.ide.starter.models.TestCase
import com.intellij.ide.starter.plugins.PluginConfigurator
import com.intellij.ide.starter.project.LocalProjectInfo
import com.intellij.ide.starter.runner.Starter
import java.nio.file.Files
import java.nio.file.Path
import kotlin.reflect.KClass
import kotlin.time.Duration.Companion.minutes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class JwtUiTest {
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
}

private fun UiComponent.replaceText(text: String) = onEdt(SwingEncodedInput::class) { setText(text) }

private fun UiComponent.text(): String = onEdt(SwingEncodedInput::class) { getText() }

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
}