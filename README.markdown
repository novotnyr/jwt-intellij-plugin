# JWT (JSON Web Token) Analyzer for IntelliJ IDEA

Inspect, verify, and edit JSON Web Tokens in a dedicated IntelliJ IDEA tool window.

[Get it on JetBrains Marketplace](https://plugins.jetbrains.com/plugin/9831-jwt-json-web-token-analyzer)

## What you can do

### Inspect a token

Paste a JWT into the tool window. The **Payload** tab shows decoded claims, the **Header** tab shows every supplied header parameter, and the third tab is named for the token's signing algorithm (**HS256**, **HS384**, or **RS256**) and contains its signing-input editor. It is named **Signature** when the algorithm is unsupported or no signing editor is active. You can browse claims without supplying a secret or key. The encoded token highlights its payload segment, and malformed tokens show an error beside the input.

### Verify signatures and time claims

The plugin checks the optional `exp` and `nbf` time limits as soon as a token is parsed, without requiring a signing key. An expired token shows a warning above the tabs with its expiration time in the selected format, and the `exp` value is marked in the payload table. To check a signature, enter a shared secret for HS256 or HS384, or an RSA public key for RS256 in the tab named for that algorithm, then select **Verify Signature**. Signature results appear above the tabs, alongside any expiration warning. This checks only the signature; the plugin checks that `exp`, `nbf`, and `iat` contain numeric timestamps when present as part of its automatic time-claim validation.

### Create and edit JWTs

Use **New JWT** to create an HS256, HS384, or RS256 token, with an optional `iat` claim. To sign a new token or re-sign it after adding, editing, or removing claims, provide a shared secret for HS256 or HS384, or an RSA private key for RS256. The RSA public key is used only for signature verification. The payload table provides editors for strings, numbers, booleans, timestamps, and raw JSON.

### Work with timestamps

Choose **Timestamp format** in the JWT tool window's gear menu:

- **Unix timestamp** — Seconds since the Unix epoch.
- **ISO (UTC)** — ISO date and time in UTC (the default).
- **ISO (Local)** — ISO date and time in Java's default time zone, showing the offset in effect at the timestamp.
- **Medium Format** — Localized date and time using Java's default formatting locale and time zone.
  For example, with `sk-SK` and `Europe/Bratislava`, `2026-11-22T17:50:00Z` displays as `22. 11. 2026, 18:50:00`.
- **Relative** — Time relative to now, such as `2 hours ago`.

When editing a timestamp:

- Preview UTC and local time. 
- Use **Now**, **+15 min**, or **-15 min** to adjust the value.
- Fractional seconds are preserved while editing.

### Copy or open the payload

Copy the whole payload as formatted JSON, or open it in a JSON scratch file formatted with the IDE's code style. You can also right-click a claim to copy its value or a `name=value` pair.

### Configure RS256 keys

In **Settings/Preferences → Tools → JWT**, you can configure default RS256 PEM files independently: a private key for signing and a public key for verification. Either path can be left blank. The plugin validates the files before saving and uses them to prefill the RS256 key fields. You can also paste keys directly, including text with escaped newlines (`\n`).

## Install

Open **Settings/Preferences → Plugins → Marketplace**, search for **JWT (JSON Web Token) Analyzer**, and select **Install**.

For a local ZIP, download it from [GitHub Releases](https://github.com/novotnyr/jwt-intellij-plugin/releases) and use **Install Plugin from Disk** in the Plugins settings.

## Get started

1. Open **View → Tool Windows → JWT** and paste a token into the text area.
2. Select the tab named for the token's algorithm (for example, **HS256** or **RS256**) and enter the matching secret or public key, then select **Verify Signature** in the top toolbar to check its signature. The button stays visible beside the toolbar actions; when disabled, its tooltip and accessible description explain what is needed. The signature result appears above the tabs, while time claims are checked automatically.
3. To edit and re-sign a token, provide the shared secret for HS256 or HS384, or only the private key for RS256, and use the controls above the payload table. Use **New JWT** to create a token from scratch with the same signing requirements.

## UI tests

The Starter/Driver UI tests cover the [live IDE scenarios](src/test/doc/test-scenarios.md) in disposable projects, including key and secret handling, claim editing, clipboard history, scratch files, and dynamic plugin reload:

```shell
./gradlew testUi --tests 'com.github.novotnyr.idea.jwt.*UiTest'
```

The tests start IntelliJ IDEA 2024.3 instances with this plugin. Run them in an unlocked graphical desktop session and leave the test window in the foreground. The regular `./gradlew test` suite does not launch these instances.

Starter stores per-test IDE sandboxes and logs under `out/ide-tests/tests/`. These artifacts are not removed by `./gradlew clean` and can use several gigabytes. They are separate from the reusable IDE download and cache data under `out/ide-tests/installers/` and `out/ide-tests/cache/`.

If an XPath query fails, open the Remote Driver hierarchy URL printed in the test log while the IDE is running. Inspect the actual attributes: Reset exposes the accessible name `Reset`, not its tooltip description. The input placeholder and claims-table cells are not separate XPath nodes. The test reads the placeholder from Swing and uses Driver's table fixture to find the `sub` cell.

## Screenshots

The screenshots show the earlier layout, before signing inputs moved into the algorithm-named tab.

**HS256:** The tool window shows decoded claims and a shared secret field. The expired `exp` claim is highlighted in red.

<img src="screenshot.png" alt="HS256 token with decoded claims and shared secret field" width="515">

**RS256:** The public key field is used to verify the signature. The private key field lets you edit claims and sign the updated token.

<img src="screenshot-keypair.png" alt="RS256 token with separate public and private key fields" width="515">
