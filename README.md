# Archea Usage

One self-hosted Deno service for Claude, Codex and Grok quota windows,
OpenRouter and GreenPT account credit balances. Includes an Omarchy Quickshell plugin and
a native Android home-screen widget. No CodexBar dependency.

Provider collectors adapted from `fc/operators/src/usage.ts` at `dcc7c0e`.
GreenPT prepaid balance is the euro amount in `X-Credits-Remaining` on
authenticated `GET https://api.greenpt.ai/v1/agents`. That call does not start
a run and does not bill inference. Checked on 12 October 2026, the same
response has no `x-credit-balance` header; `GET /v1/models` has neither header,
and a `glm-5.3-flash` completion can succeed without `x-credit-balance`. Those
names are not substitutes. A missing or non-numeric `X-Credits-Remaining` is
`invalid_response`, including when only `x-credit-balance` is present. Numeric
zero is a real balance. `401`, `402` and `429` stay `provider_http_401`,
`provider_http_402` and `provider_http_429`. A network failure is
`provider_unavailable`. Each of those keeps the previous successful reading and
marks it stale.

Account spend comes from `GET https://api.greenpt.ai/v1/agents/usage`. On
12 October 2026 it returned the server's window (the previous 30 days), total
EUR, call count, and per-model cost and token counts, and it described that
total as whole-account API spend. The body field `remainingCreditsEur` is not
used as the balance. There is no per-API-key breakdown in that payload.
`GET /v1/usage` and `GET /v1/credits` return 404. The account portal page
`https://account.greenpt.ai/api/usage` is HTML and describes per-key analytics,
but it is not a machine-readable source, so per-key cost is not reported.
A failed or unusable usage response omits `spend` and does not invalidate a
balance read in the same refresh. Clients share this cached snapshot; refreshing
a client does not call GreenPT again. Provider endpoints for Grok/Codex are internal and can change.
Credentials are read from the owner's existing CLI login files and are never
returned by the API. Grok and Codex OAuth access tokens are renewed automatically
when they are within ten minutes of expiry, and a 401 triggers one recovery and
one retry. Initial login and revoked refresh tokens still require the provider
CLI (`grok login` or `codex login`); the API reports `login_required` and preserves
the last successful reading. Transient renewal failures are retried at the next
scheduled poll; a still-valid access token remains usable in the meantime.
Grok's reported billing period end is returned without inventing a reset date.
OpenRouter balance is not a weekly subscription quota.

Renewal follows the [Codex OAuth implementation](https://github.com/openai/codex/blob/main/codex-rs/login/src/auth/manager.rs)
and [Grok OAuth implementation](https://github.com/xai-org/grok-build/blob/main/crates/codegen/xai-grok-login/src/oidc/protocol.rs).
Rotated tokens are saved atomically to the existing `auth.json` with mode 600,
preserving account metadata and other Grok login entries. Renewal is serialized
using `auth.json.lock` (shared with Grok CLI), and credentials are reloaded before
and after exchange to pick up CLI changes. Only the official OpenAI and xAI
issuers are supported; credentials are never sent to a configured alternate issuer.

## API

`GET /v1/usage` returns a versioned JSON snapshot. Provider polling runs every
300 seconds, independently of client requests. Failed polls retain the last
successful reading with `stale: true` and a sanitized error. Missing values are
null/unavailable, never fabricated zero values. Times are UTC ISO 8601.

Codex, Grok, OpenRouter and GreenPT are polled on Archea. Claude is pushed from
ROG (see below) because Claude Code is logged in only there.

## Claude from ROG

Claude Code stays on ROG; nothing Claude-related is installed on Archea. A
systemd user timer on ROG runs `rog/claude-push.ts` every five minutes. It reads
the OAuth access token from `~/.claude/.credentials.json` (or
`$CLAUDE_CONFIG_DIR`) read-only, calls
`GET https://api.anthropic.com/api/oauth/usage` (internal endpoint, may change),
and sends only the five-hour, weekly, and (when available) Fable weekly
utilization with their own reset times to
`POST /v1/push/claude`. The token never leaves ROG and is never renewed by the
collector, so Claude Code remains the only owner of its login. When the token
has expired because Claude Code has not run for a while, the collector reports
`auth_expired` (`sesja wygasła`) and the last reading stays visible as stale.
If Archea receives nothing for three intervals (15 minutes), the card is marked
`source_offline` (`źródło offline`), for example while ROG is asleep.

Fable comes from the endpoint's `limits[]` entry with `kind: "weekly_scoped"`
and `scope.model.display_name` identifying Fable; its `percent` and `resets_at`
are independent of the all-models weekly window. Omarchy and Android show it
as a third thin bar labelled `Fable` inside the Claude card, with the same
80%/100% warning colors. A missing Fable quota is omitted, not reported as zero.
Existing installations need the updated collector on ROG and updated clients
to display the new label. Re-run `rog/install.ts` on ROG and `omarchy/install.ts`
on the desktop from the updated source, and install the new Android APK.

The push route uses its own bearer token, not the Basic Auth login of the
widgets. Generate it on ROG and store the SHA-256 on Archea:

```
token=$(openssl rand -hex 32)
printf '%s' "$token" | sha256sum   # → push.tokenHash in server.json on Archea
deno run --allow-env=HOME,CLAUDE_CONFIG_DIR --allow-read --allow-write rog/install.ts
# put the token in ~/.config/archea-usage/push.json (mode 600)
systemctl --user daemon-reload && systemctl --user enable --now archea-usage-claude.timer
```

Both ROG installers write a Deno path that survives upgrades. When Deno comes
from mise they use its `latest` link (`~/.local/share/mise/installs/deno/latest/bin/deno`)
instead of the exact version directory, which mise deletes on upgrade; without
that link they refuse to write the unit. Re-run an installer to move an older
unit off a versioned Deno path.

Server configuration: `"push": { "tokenHash": "<64 hex>" }`. Without it the
push route returns 404 and no Claude card is shown. Pushed bodies are limited to
16 KB, six windows, known error codes and numeric percentages; anything else is
rejected with 400.

All routes require HTTP Basic Authentication, including `/health`, `/`, and:

- `/downloads/omarchy.tar.gz`
- `/downloads/android.apk`

The server binds only to loopback. Expose it through an HTTPS reverse proxy. Do
not enable access logging with Authorization headers. The public source
repository contains no account configuration or credentials.

Use Deno 2.9 or newer. Run `deno task check` and `deno task test`. Set `USAGE_CONFIG` to a private JSON
file with `credentials: {username, passwordHash}` (SHA-256 of a strong generated
password), `providerHome`, `downloads`, `port` (default 7350), and
`intervalSeconds` (default 300). Run `deno task serve`.

To measure a chosen GreenPT account, add `greenpt.key` to that private file
(mode 600). The key stays there: it is not written to the repository, the API,
logs, or the Omarchy and Android packages. If `greenpt.key` is absent or blank,
the service still reads `greenpt.key` from
`$providerHome/.local/share/opencode/auth.json`. When the explicit key differs
from the OpenCode key, both accounts are collected independently: `GreenPT · moje`
for OpenCode and `GreenPT · dodatkowe` for the configured key. Each keeps its own
balance, spend, timestamp and error state. Identical keys produce one card.
A missing original login remains visible as an error on its own card when an
additional key is configured. A missing file with no explicit key is `credentials_missing`; a file
without a GreenPT key is `login_required`.

Example, with the secret replaced locally:

```json
{
  "greenpt": { "key": "PASTE_THE_ACCOUNT_KEY" }
}
```

## Omarchy

Download and extract the authenticated `/downloads/omarchy.tar.gz`, then:

```
deno run --allow-env=HOME --allow-read --allow-write omarchy/install.ts
```

Fill `~/.config/archea-usage/client.json` with `url`, `username`, `password`;
keep mode 600. Enable using `omarchy plugin enable archea.usage` and restart the
shell when required. The plugin uses the existing Deno runtime, polls only our
API every five minutes. Left or right click on the bar icon toggles the cards.
The close button hides them. Resets use the local device timezone and Polish
short weekday/hour format, for example `5 h · do śr. 07:51`. Cards are compact:
one line and a thin limit bar per quota window, the highest usage in the card
header, and a status line only when a reading is stale or failed. Each quota
card turns yellow at 80% usage and red at 100%. A prepaid balance shows the
remaining amount, with no invented quota threshold. GreenPT also shows the
account spend in EUR for the period returned by the provider, and a distinct
stale/error label: `odrzucony klucz`, `brak środków`, `limit zapytań`,
`niepoprawny pomiar`, `awaria sieci`, `brak logowania`, `brak klucza`,
`sesja wygasła`, or `źródło offline`. The bar icon keeps the bar
color until one of those thresholds. No provider secrets on the
desktop. Configuration is separate from the downloadable plugin.

## Android

Install `/downloads/android.apk` (Android 8+), open Archea Usage, set the HTTPS
base URL and Basic Auth login/password, and tap “Zapisz i sprawdź połączenie”.
Then add the Archea Usage widget to the launcher. Credentials are encrypted with
Android Keystore AES-GCM; backups and cleartext HTTP are disabled. Redirects are
rejected so credentials cannot be forwarded to another host. Failed requests
retain the cached readings and visibly report the error.

The Android scheduler refreshes approximately every 15 minutes, subject to
Android battery/Doze scheduling. The 48 dp “Odśwież” button immediately shows a
spinner and “Odświeżanie…” until the scheduled request finishes (at least 750 ms).
Manual requests declare a network requirement, because Android grants network
access to a background job only when it asks for one. If the job has not started
within 30 seconds (no network), the tap ends with `brak sieci` instead of spinning. A failed refresh names its
cause in parentheses (for example `HTTP 401`, `brak sieci lub DNS`,
`przekroczony czas`), never a response body or secret. Repeated taps during a
refresh do not enqueue more requests. “Zapisz i sprawdź połączenie” stores the
fetched snapshot, so a successful check also updates the widget.
The API itself still polls providers every five minutes. Tap a card
or the title to open `https://szymon.archea.dev`; the separate settings button
opens configuration. The widget background does not open the website. A scrollable two-column card grid displays every account, including both GreenPT
accounts. Rows grow with their content instead of clipping it to a fixed height.
Names and reset dates wrap; balance amounts shrink to fit next to the currency.
The compact cards match Omarchy: one line and a thin bar per quota window, the
remaining amount for a prepaid balance, GreenPT spend, the same stale/error
labels shown only when needed, the same 80%/100% colors, and the local short
weekday/time format. A failed client refresh keeps the last snapshot,
including the last GreenPT balance. Widget size is adjustable. No analytics or external SDKs.

GitHub Actions builds with JDK 17, Gradle 8.11.1, AGP 8.9.2 and SDK 35, runs
lint and Android emulator instrumentation tests, and uploads a signed APK.
Signing keys are private GitHub Actions secrets (`ANDROID_KEYSTORE` base64
PKCS12, `ANDROID_SIGNING_PASSWORD`), never committed. Keep that key for future
upgrades.

## Deployment and rollback

See `deployment/` for the unit and proxy template. The push route needs no
extra outbound network permission on Archea. The unit uses an example
`usage` account and `/home/usage`; replace these with the service owner's account,
home and checkout paths. OAuth renewal requires read/write access to the owner's
`.grok` and `.codex` directories (for locks and atomic token replacement), plus
network access to `auth.x.ai:443` and `auth.openai.com:443`. Keep the other home
paths read-only. `credentials_write_failed` indicates missing write permissions;
`auth_refresh_failed` indicates a temporary renewal or lock failure.

Stop/disable only
`archea-usage.service`, remove only its Caddy site, validate/reload Caddy, and
remove only the `usageproxy` Incus proxy device to roll back. Preserve the
private credentials/signing key and avoid changing Operators or T3.

## Antigravity / Gemini

On the machine already signed into Antigravity CLI, `agy usage --json`
returns the official quota panel as `command.data.groups[].buckets[]`. This
subcommand makes no model turn (`num_turns: 0`, zero inference tokens). The
collector never uses print mode (`agy -p /usage`): if a CLI release stopped
recognizing the slash command, print mode would send it to the model as a
prompt. The ROG collector reads the structured
`remaining_fraction` and `reset_time` for Gemini groups, including the separate
Gemini 4 Argon pool. It does not infer quotas from token counts or use Gemini
API billing. The CLI owns login and refresh; no Google credentials are copied.

With the existing private `~/.config/archea-usage/push.json` configured:

```
deno run --allow-env=HOME --allow-read --allow-write rog/install-antigravity.ts /usr/bin/agy
systemctl --user daemon-reload
systemctl --user enable --now archea-usage-antigravity.timer
systemctl --user start archea-usage-antigravity.service
```

Pass a version-independent CLI path: the packaged `/usr/bin/agy` stays put when
the CLI updates, while a path inside a versioned install directory breaks with
the next update. The unit gets a fixed `PATH` (`~/.local/bin`, `/usr/local/bin`,
`/usr/bin`, `/bin`), not the installing shell's. A missing CLI binary is reported
as `provider_unavailable` (it is not a missing login), and the last reading
stays visible as stale.

Only public quota percentages and UTC reset times are sent to
`POST /v1/push/antigravity` using the existing push secret. Polling is every five
minutes; CLI failures preserve the previous reading, and three missed polls
mark the source offline. CLI stdout/stderr and credentials are never logged.
The collector converts the CLI's remaining share into consumption once
(`usedPercent = 100 - remaining`), and every client shows Antigravity exactly
like Claude, Codex and Grok: the percentage used, the same 80%/100% warning
colors, bars filled to the consumed share, and the card counts toward
“Najwyższe zużycie”. An untouched Gemini pool therefore shows 0%.
Reset dates use the device timezone. Missing resets remain unknown, and an
invalid/missing quota is never reported as a full or empty pool. Updating the
service, collector, desktop plugin and APK is required for the complete view.
