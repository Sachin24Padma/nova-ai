# Features

## Screens
- Home dashboard: status, today's tasks and reminders, AI "Plan my day" briefing, quick actions.
- Chat with streaming replies, plan cards (approve/reject) and saved prompts.
- Searchable history.
- Voice assistant with a live level orb.
- Automations dashboard and workflow editor.
- Tools hub, where you can enable or disable each tool and add custom HTTP plugins.
- Notes, tasks, documents and memory/custom instructions.
- Settings, AI models and API keys, permissions, agents and their activity, and the execution log.
- A floating "Ask NOVA" button: tap opens chat, long-press opens voice.
- Dark, light or system theme with 5 accents and Material You colours.

## Tools
Risk levels: L = runs freely, M = asks first, H = asks first and never runs in background.

Tools are grouped by category, and each category is the default scope of one agent.

| Category (default agent) | Tools |
|---|---|
| Device (Android Automation) | launch_app (L), list_apps (L), open_settings (L), set_alarm (M), set_timer (L), media_control (L), set_volume (M), flashlight (L), battery_status (L), device_info (L), clipboard_copy (M), clipboard_read (M), share_text (L), system_navigation (H, accessibility), read_notifications (H), clear_notifications (H) |
| Productivity (Productivity) | create_note (L), search_notes (L), create_task (L), list_tasks (L), complete_task (L), set_reminder (L), list_reminders (L), notify (L), create_calendar_event (L, opens a pre-filled event for you to confirm) |
| Automation (Task Manager) | create_workflow (M), run_workflow (M), list_workflows (L) |
| Web (Research / Web Assistant) | web_search (L, needs Brave key), fetch_webpage (L), open_url (L), http_request (H, API tester) |
| Utility (Coding) | calculator (L, offline), unit_convert (L, offline), json_analyze (L), translate (L), ask_ai (L, sub-question to the model, e.g. code help), current_datetime (L) |
| Knowledge (Knowledge / Files) | search_knowledge (L, notes + documents + memories), list_documents (L), read_document (L), save_memory (M) |
| Plugins (Web Assistant) | Custom HTTP tools you define (M), with `{{param}}` templating |

## Automations
- Triggers: manual, daily time with weekdays, interval (≥15 min), battery below/above X%, notification from an app or containing text.
- Each step can have a condition: previous step succeeded/failed/contains text, battery, charging, time window, weekday.
- Step arguments can use `{{prev}}`, `{{date}}`, `{{time}}` and `{{datetime}}`.
- Built-in templates:
  - Morning task briefing
  - Study mode
  - Daily productivity report
  - Low battery alert
  - OTP / bank alert to notes
- You can also describe a workflow in plain language and NOVA drafts it for you to review.
- Every run is recorded, with per-step output, and failures post a notification. You can pause, resume, edit, run now or delete each workflow.

## Documents
Import PDF, images (OCR for Latin and Devanagari scripts) and text files through the system picker. Text is stored locally and searchable offline. Summaries use map-reduce over large documents and need the cloud model.

## Voice
- Push-to-talk using the system speech recognizer. Hindi (hi-IN), English (en-IN, en-US).
- Replies can be spoken; Devanagari replies are spoken in a Hindi voice.
- Navigation phrases in English and Hindi ("open tasks", "सेटिंग्स खोलो") open screens directly. Anything else goes to the agent.

## Offline vs cloud
| Works offline | Needs internet |
|---|---|
| Notes, tasks, reminders, saved chats, history search, documents library and knowledge search, calculator, unit converter, device tools, automations made only of offline tools, templates | AI chat and planning, summaries, translation, web search and fetch, plugins |
