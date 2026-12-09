# Contributing to NOVA AI

1. Fork the repo, create a branch, and keep pull requests focused.
2. Run `./gradlew testDebugUnitTest assembleDebug` before you open a PR. CI runs the same steps.
3. Add unit tests for pure logic (parsers, evaluators, converters) under `app/src/test`.

## Adding a tool
1. Implement `NovaTool` (`agent/ToolModels.kt`) in `tools/`:
   - Give it a unique snake_case `name`, a clear `description` and typed `params`.
   - Set the correct `risk` level:
     - **LOW** — read-only or easily undone.
     - **MEDIUM** — changes user data or device state.
     - **HIGH** — sensitive; never runs in the background.
   - Declare any runtime `permissions`.
2. Return `ToolResult.fail(...)` with a helpful message instead of throwing for expected errors. **Never report success unless the action really happened.** If Android needs the user to confirm, for example an intent, say so in the output.
3. Register it in `di/ToolModule.kt` with `@Binds @IntoSet`. It then appears automatically in the Tools hub, the planner catalog and the agent scopes (by category).

## Rules
- No API keys, keystores or passwords in commits. Keys belong in `SecureKeyStore`, and signing goes through env vars or CI secrets.
- No hidden background recording, screen reading or silent control of other apps. Every capability must be visible, optional where possible, and logged.
- Prefer platform APIs to new dependencies.
