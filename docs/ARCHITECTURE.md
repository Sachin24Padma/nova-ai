# Architecture

Single `app` module, MVVM with Hilt. Packages under `com.nova.ai`:

| Package | Responsibility |
|---|---|
| `ai/` | LLM providers: `OpenAiCompatibleProvider`, `GeminiProvider`. Also the `SseParser` streaming parser, `LlmService` (config, keys, test, list models) and friendly error messages |
| `agent/` | `NovaTool` contract, `ToolRegistry` (built-ins + custom plugins), `ToolExecutor` (permission/risk checks, retries, logging), `AgentRole` (8 agents), `PlanParser`, `Prompts`, `AgentOrchestrator` |
| `tools/` | 42 tool implementations, grouped by domain, plus `CustomToolFactory` for HTTP plugins |
| `automation/` | Workflow models, `ConditionEvaluator`, `WorkflowEngine`, `WorkflowScheduler` (WorkManager), battery and notification triggers, templates, natural-language `WorkflowBuilder` |
| `data/` | Room (`NovaDatabase`, 12 tables), `ChatRepository`, `ActivityLogRepository`, DataStore `SettingsRepository` |
| `security/` | `SecureKeyStore`: Android Keystore AES-256-GCM encryption of API keys |
| `device/` | Notifications, intent launching, installed apps, the optional Accessibility and Notification Listener services |
| `documents/` | Import (PDF via pdfbox-android, images via ML Kit OCR, text) and map-reduce summarisation |
| `voice/` | `SpeechRecognizer` push-to-talk, TTS, voice navigation commands |
| `productivity/` | Reminders via AlarmManager, plus reschedule on boot |
| `ui/` | Compose screens, components, theme and navigation |

## Agent request flow
```
user text ─► AgentOrchestrator.plan()      planner LLM → JSON {summary, steps[agent, tool, args, reason]}
          ─► prepare()                     unknown tools dropped; agent scope enforced (out-of-scope → reassigned + SECURITY log);
                                           risk computed; approval required if any step ≥ MEDIUM or "confirm all" is on
          ─► [Plan card: Approve / Reject]
          ─► execute()                     ToolExecutor per step: disabled? permission? HIGH-risk in background?
                                           {{prev}} substitution · retry transient IO ×2 · one LLM argument repair
          ─► report (streamed)             written strictly from recorded step statuses and outputs
```
If the planner returns no steps, NOVA answers as a normal streamed chat. Agent mode can be turned off in Settings.

## Automation flow
Triggers are handled as follows:

| Trigger | Mechanism |
|---|---|
| Manual | `WorkflowWorker` enqueued |
| Daily HH:mm | 24h periodic work with an initial delay, optional weekdays |
| Interval | Periodic work, minimum 15 min |
| Battery | `BatteryMonitorWorker` every 15 min, fires once per crossing |
| Notification | `NovaNotificationListener` → `NotificationTriggerHandler`, rate-limited to one run per 60 s |

`WorkflowEngine` then runs the steps in order:
- It evaluates each step's optional condition.
- It runs tools with `background=true`, so HIGH-risk tools are refused.
- It stores a `WorkflowRun` and notifies you on failure.

HIGH-risk tools are also rejected when a workflow is saved.

## Security model
- Keys: Android Keystore, non-exportable AES key, GCM; `allowBackup=false`. Settings show keys masked only.
- Network: HTTPS only; cleartext allowed only for localhost/emulator host (local model servers).
- Approval gate for MEDIUM/HIGH; HIGH tools never in automations/background.
- Activity launches from the background become tap-to-open notifications (Android 10+ rule respected, never bypassed).
- Accessibility service: opt-in, `canRetrieveWindowContent=false`. Used only for global actions (back/home/recents/lock/screenshot).
- Every tool call, plan, automation run and security event is written to the activity log (retention configurable).
