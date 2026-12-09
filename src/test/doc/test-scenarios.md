# Manual IDE validation scenarios

These scenarios exercise live IDE behavior beyond the unit tests and Plugin Verifier: editor focus, popups, clipboard history, responsiveness, project disposal, and dynamic plugin unload. The linked Starter/Driver tests run them on IntelliJ IDEA 2024.3; the steps below remain available for manual validation on other IDE builds. For a failure, record the IDE build, steps, actual result, and any relevant exception from `idea.log`.

## Setup

1. Run the plugin in the 2024.3 sandbox with `./gradlew runIde`. Repeat the key scenarios in the 2026.3 sandbox with `./gradlew runIde263` if available. Use two disposable projects, **A** and **B**, in separate IDE windows.
2. Generate two disposable RSA key pairs for the settings and RS256 scenarios:

   ```sh
   openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out /tmp/jwt-manual-private-a.pem
   openssl pkey -in /tmp/jwt-manual-private-a.pem -pubout -out /tmp/jwt-manual-public-a.pem
   openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out /tmp/jwt-manual-private-b.pem
   openssl pkey -in /tmp/jwt-manual-private-b.pem -pubout -out /tmp/jwt-manual-public-b.pem
   ```

3. Open the **JWT** tool window on the right in each project. Keep the token values you create in a temporary text file so you can paste them back later. Use the generated keys only for this test; Paste from History may retain copied key text.

## Core scenarios

### M1. Settings state and key-file validation

- [x] Automated by `PreferencesUiTest.settingsStateAndRsaFileValidation`

1. In project A, open **Settings → Tools → JWT**. Record any existing paths. With no edits, check that **Apply** is disabled.
2. Change one path, choose **Cancel**, reopen the page, and check that the saved paths reappear.
3. Enter a nonexistent public-key path and choose **Apply**. Check that an error appears. Choose **Cancel**, reopen the page, and check that the invalid path was not saved. Repeat with the private-key path, or put the private PEM path in the public-key field to check a wrong key type.
4. Set the public and private paths to pair A from Setup, choose **Apply**, close Settings, and reopen it.

**Expected:** Apply is enabled only for actual changes. Cancel restores saved values. Invalid files produce a visible error without saving either path. Both valid paths persist together. The IDE remains responsive while Apply validates files.

### M2. Secrets belong to their project and survive raw-token changes

- [x] Automated by `JwtUiTest.hmacInputsStayWithTheirProject`

1. In project A, choose **New JWT**, select **HS256**, enter `project-A-secret`, and accept. Save the encoded token as **token A**.
2. In project B, create an HS256 token with `project-B-secret`. Save it as **token B**. Select the **HS256** tab and choose **Verify Signature** in both projects; each should report a valid signature.
3. Paste token A into project B's encoded-token area. Open **HS256** and check that it still contains `project-B-secret`; **Verify Signature** should report a signature error. Paste token B back and verify again.
4. Choose **Reset** in project A. Check that A's token and HS256 secret clear while project B still has token B and its secret.

**Expected:** Pasting a JWT changes the token, not the tool window's secret. Reset affects only its own project. No listener error appears in the other window.

### M3. New-token dialog drafts and acceptance

- [x] Automated by `JwtUiTest.m3NewTokenDraftsAndAcceptance`

1. With an HS256 secret already present in project B's tool window, open **New JWT**. Its HS256 secret should start empty.
2. Enter `draft-256`, switch to **HS384**, enter `draft-384`, then switch back to HS256. Check that `draft-256` is still in the dialog. Choose **Cancel**.
3. Check that the tool window still has its original token and secret. Open **New JWT** again; the new dialog's HS256 secret should start empty.
4. Enter `accepted-256` and accept. Save the new HS256 token. Select **HS256** and check for `accepted-256`, then choose **Verify Signature**.
5. Create and save an HS384 token with a different secret. Paste the saved HS256 token back and check its secret in **HS256**. Then paste the HS384 token back and check its secret in **HS384**.

**Expected:** Drafts survive algorithm switches within one dialog. Cancel does not change the tool window. A fresh dialog has fresh HMAC fields. Accepting a token transfers its secret to the matching algorithm tab. The tool window remembers its HS256 and HS384 secrets separately when pasted tokens switch algorithms.

### M4. RS256 defaults and malformed-key errors

- [x] Automated by `JwtUiTest.rsaDefaultsAndMalformedKeys`

1. With pair A saved in project A's **Tools → JWT** settings, open **New JWT** and select **RS256**. Allow the public and private fields to populate from the configured files.
2. Replace the private field with `not a PEM` and choose **OK**.
3. Restore the private key and choose **OK**. In the **RS256** tab, enter `not a PEM` in the public field and choose **Verify Signature**. Restore the public key and verify again.
4. Reopen **New JWT**, select RS256, edit a key field, and choose **Cancel**. Check that the existing tool-window key text and token remain unchanged.

**Expected:** A malformed private key keeps the signing dialog open and shows an error. A malformed public key produces a verification error in the tool window, not a signing error. Correct keys produce an RS256 JWT that validates. Cancel does not alter the tool window. Key loading and signing do not freeze the IDE.

### M5. RSA settings refresh respects local edits

- [x] Automated by `JwtUiTest.rsaDefaultsRefreshPreservesLocalEdits`

1. In project A, save the RS256 token from M4, choose **Reset**, then paste that token back. Select **RS256** and wait until pair A populates the key fields from settings; leave both fields untouched.
2. Change **Tools → JWT** to pair B and choose **Apply**. Wait for the fields in **RS256** to update and check that they now contain pair B.
3. Edit either tool-window key field to a recognizable draft. Change settings back to pair A and choose **Apply**.

**Expected:** New defaults replace untouched fields. Once either field has been edited locally, applying other defaults does not overwrite that draft or the other field. The UI remains responsive during the reload.

### M6. RSA paste scope, Paste from History, and undo

- [x] Automated by `JwtUiTest.rsaPasteNormalizesOnlyKeyEditorsAndSupportsUndo`

1. In an ordinary IDE editor, type the single line `line1\nline2` (a literal backslash followed by `n`), select it, and **Copy** it so it enters IDE clipboard history.
2. With an RS256 token loaded, select **RS256**. In the public-key field, use ordinary **Paste**. Repeat in the private-key field. In each field, try **Undo** and **Redo**.
3. Clear one RSA field and use **Paste from History** to insert the same entry. Try Undo and Redo again.
4. Paste the same clipboard entry into the ordinary editor and another unrelated editor.

**Expected:** Both RSA fields receive two actual lines. Undo restores the previous field text and Redo restores the two lines. Paste from History behaves the same way. Unrelated editors keep the literal `\n` characters on one line. The key text in this scenario is intentionally invalid; no signature validation is needed.

### M7. Claim controls and timestamp error refresh

- [x] Automated by `JwtUiTest.claimControlsAndTimestampRefresh`

1. Reset project B. Check that **Copy payload as JSON**, **Create scratch file from payload**, and claim editing controls reflect the empty state.
2. Create an HS256 JWT with a secret and at least one claim. Select and deselect a payload row; check that **Edit** and **Remove** follow selection and that **Add** follows whether a usable secret is present.
3. Add a timestamp claim named `nbf` with value `4102444800` (year 2100) and choose **Verify Signature**. Add `iat` with the same future value and verify again.
4. Set an `exp` claim a short time in the future and select its row. Clear the shared secret in **HS256**, return to **Payload**, and wait until that time passes. Use `python3 -c 'import time; print(int(time.time()) + 60)'` to obtain a value about a minute ahead.
5. After the expiration warning and row marker update automatically, restore the signing input and choose **Verify Signature**.
6. Use the tool-window gear menu to switch timestamp display among **Unix timestamp**, **ISO**, and **Relative**.

**Expected:** Future `nbf` is marked invalid; future `iat` is not. Time-claim warnings and markers update automatically without signing credentials or **Verify Signature**. A verified signature can coexist with an expired-token warning. Timestamp format changes affect display, not the encoded JWT. Claim action states track the current token, signing input, and selection.

### M8. Encoded JWT highlight and unsupported algorithms

- [x] Automated by `JwtUiTest.m8EncodedJwtHighlightAndUnsupportedAlgorithm`

1. Paste a valid three-segment JWT. Edit or replace it several times; check that only its payload segment has the gray highlight and that highlights do not accumulate.
2. Remove a segment and check that the highlight clears. Restore the valid token, add an extra trailing dot, and check again. Choose **Reset** and check that the empty-text hint returns, **Payload** is selected, and the third tab is named **Signature**.
3. Paste this syntactically valid token with unsupported `HS512` and one `sub` claim:

   ```text
   eyJhbGciOiJIUzUxMiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJtYW51YWwifQ.c2ln
   ```

4. Check that **Signature** shows the unsupported-algorithm panel. Return to **Payload** and double-click the `sub` row.

**Expected:** The third tab stays named **Signature** for the unsupported token, and **Verify Signature** stays disabled without a missing-input hint. The claim opens in read-only mode with a warning banner explaining that the algorithm is unsupported; closing it leaves the token unchanged.

### M9. Scratch file focus and formatting

- [x] Automated by `JwtUiTest.m9ScratchFileFocusAndFormatting`

1. In project B, open an unrelated editor and note its text. For an obvious formatting difference, set **Settings → Editor → Code Style → JSON** to a four-space indent for this disposable project.
2. Display a JWT with a nonempty payload in the JWT tool window. Choose **Create scratch file from payload**.
3. Check the opened `jwt-*.json` tab, its JSON formatting, and the unrelated editor's text. Switch tabs and repeat with a JWT whose payload differs.

**Expected:** The scratch tab opens and contains the payload formatted with the project's JSON code style. The unrelated editor remains unchanged. Formatting applies to the newly created or returned scratch file, regardless of which editor was selected before the action.

### M10. Project close and dynamic plugin unload

- [x] Automated by `JwtUiTest.projectCloseAndDynamicPluginReload`

1. With projects A and B open, leave an HS token in one tool window and an RS256 token in the other. Close project A; continue editing and validating in B.
2. Open **Settings → Plugins → Installed**, find **JWT (JSON Web Token) Analyzer**, and disable it. Note whether the IDE asks for a restart. Re-enable it if the IDE allows, reopen the JWT tool window, and create and validate another HS256 token.
3. Review `idea.log` if the tool window disappears incorrectly, a restart is requested, or an exception appears.

**Expected:** Closing A disposes its original JWT explorer while B remains open and usable. Disabling JWT disposes B's original explorer and unregisters its tool window; re-enabling registers a new explorer that can create and verify a token without restarting. This scenario checks instance disposal and basic post-reload behavior, not listener leaks or classloader collection. Plugin Verifier reports only probable dynamic-unload eligibility.

### M11. Signing tabs, verification guidance, and read-only claims

- [x] Automated by `JwtUiTest.signingTabsVerificationGuidanceAndReadOnlyClaims`

1. In a short, narrow tool window, paste an HS256 token with a long payload and switch among **Payload**, **Header**, and **HS256**. Confirm that the tabs use the available content height and **Verify Signature** stays in the top toolbar.
2. Clear the secret in **HS256**. On all three tabs, check that **Verify Signature** is disabled and the warning says “Enter a shared secret in the HS256 tab”. Enter the matching secret, check that the warning disappears, then verify from **Payload** and expect success. Repeat with a mismatched secret and expect a verification error. Neither attempt should change the selected tab.
3. With **Header** selected and a secret entered in **HS256**, make the encoded token malformed. Check that **Header** stays selected, **HS256** keeps its title and draft, and verification is disabled without a missing-input warning. Restore the valid token and check that **Payload** is selected. Repeat the retention check with cleared input. Choose **Reset** and check that it selects **Payload** and returns the third tab to **Signature**. Paste the HS256 token back and check its draft is empty. Paste the unsupported token from M8 and check that **Signature** returns without a missing-input warning.
4. Load an RS256 token with at least one claim and a known key pair. Clear both fields in **RS256** and check that the warning says “Enter the RSA public key in the RS256 tab”. Enter the matching public key, leave the private key blank, and confirm **Verify Signature** succeeds from **Payload**. Keep the public key valid, enter `not a PEM` as the private key, then edit a claim from **Payload** while **RS256** is hidden. Check that the error is anchored to the tab strip and labeled as a JWT signing failure, not a verification result, and that the claim and encoded token are unchanged.
5. With a supported token but no signing input, double-click a claim. Check that the warning banner above the read-only fields points to **HS256** for the shared secret or **RS256** for the private key, depending on the token. Close the dialog and confirm the token is unchanged. Repeat with the unsupported token from M8 and check that the banner explains that the algorithm is unsupported.
6. In the same short, narrow dock, load a long PEM in **RS256** and confirm the dock remains usable and both key fields remain editable.

**Expected:** Missing-input guidance and signature results remain above the tabs without switching them or exposing credential text. Claim view mode explains why editing is unavailable and cannot commit changes. Signing and verification feedback remain distinct; automatic time-claim updates continue independently.
