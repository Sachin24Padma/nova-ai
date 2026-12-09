# API configuration

All keys are entered **in the app** (Settings → AI models & API keys). They are encrypted on the device and are never in the repo or build.

## OpenAI
1. Create a key at https://platform.openai.com/api-keys (billing must be enabled).
2. Paste it into **OpenAI API key** and tap **Save key**.
3. Tap **Fetch models**, pick a model (default `gpt-4o-mini`), then tap **Test**.
4. Optional: change the base URL for Azure-style or proxy endpoints that speak the OpenAI Chat Completions API.

## Google Gemini
1. Create a key at https://aistudio.google.com/apikey.
2. Paste it, then **Fetch models** (only models that support `generateContent` are listed) and **Test**. The default is `gemini-2.0-flash`.

## Custom (OpenAI-compatible)
Set the **Base URL** to the API root that ends before `/chat/completions`. For example:

| Service | Base URL |
|---|---|
| OpenRouter | `https://openrouter.ai/api/v1` |
| Groq | `https://api.groq.com/openai/v1` |
| Together | `https://api.together.xyz/v1` |
| Mistral | `https://api.mistral.ai/v1` |
| DeepSeek | `https://api.deepseek.com/v1` |
| Ollama (same device, e.g. Termux) | `http://localhost:11434/v1` |

A key is optional for local servers. A server on another machine on your LAN must use **HTTPS**, because plain HTTP is blocked except for localhost.

## Web search (optional)
The `web_search` tool uses the Brave Search API. Get a free key at https://api.search.brave.com and save it under **Web search**. Without it, NOVA can still fetch specific URLs you give it.

## Troubleshooting
The **Test** button shows the provider's own error text:

| Error | What to check |
|---|---|
| 401/403 | The key is wrong |
| 404 | The model name or base URL is wrong |
| 429 | Quota or rate limit |
| 5xx | The provider is having problems |

Cloud AI needs internet. When you're offline, the home screen says so, and local features keep working.
