# 03 — Peta Fitur: SillyTavern → Android

Kode fase: **F1** Core Chat (MVP) · **F2** Mesin Prompt Lengkap · **F3** Grup &
Ekstensi Inti · **F4** Ekstensi Media & RAG · **F5** STscript & Otomasi ·
**F6** Polish, Sinkronisasi, Rilis. Detail fase di [07-ROADMAP.md](07-ROADMAP.md).

Status: ✅ port penuh · 🟡 port dengan penyesuaian mobile · ⛔ tidak di-port (ada alasan)

## Karakter

| Fitur ST | Sumber ST | Modul Android | Fase | Status |
|---|---|---|---|---|
| Daftar karakter (grid/list), cari, urutkan | `script.js`, `filters.js` | `feature:characters` | F1 | ✅ |
| Import kartu PNG (V1/V2/V3), JSON | `character-card-parser.js`, `endpoints/characters.js` | `core:card` | F1 | ✅ |
| Import CharX (`.charx`), BYAF | `charx.js`, `byaf.js` | `core:card` | F2 | ✅ |
| Import dari URL (Chub, JanitorAI, RisuRealm, dll) | `endpoints/content-manager.js` | `core:data` | F3 | 🟡 hanya sumber dengan API publik |
| Editor kartu (semua field V2/V3) | `script.js` | `feature:characters` | F1 | ✅ |
| Alternate greetings, group-only greetings | | `feature:characters` | F1 | ✅ |
| Character's Note (depth prompt) | | `core:prompt` | F1 | ✅ |
| Character Book (lorebook tertanam) | `world-info.js` | `core:prompt` | F2 | ✅ |
| Export kartu PNG/JSON | `character-card-parser.js` | `core:card` | F1 | ✅ |
| Duplikat, hapus, ganti nama | | `feature:characters` | F1 | ✅ |
| Favorit | | `feature:characters` | F1 | ✅ |
| Tag, folder tag, filter tag | `tags.js` | `feature:characters` | F2 | ✅ |
| Bulk edit / bulk delete | `BulkEditOverlay.js` | `feature:characters` | F2 | 🟡 multi-select M3 |
| Talkativeness | | `core:domain` (grup) | F3 | ✅ |
| Token count per field kartu | `stats.js` | `feature:characters` | F2 | ✅ |

## Chat

| Fitur ST | Sumber ST | Modul Android | Fase | Status |
|---|---|---|---|---|
| Kirim pesan, streaming | `script.js`, `sse-stream.js` | `feature:chat`, `core:generation` | F1 | ✅ |
| Stop generate | | `core:generation` | F1 | ✅ |
| Swipe (geser balasan alternatif) | `script.js`, `swipe-picker.js` | `feature:chat` | F1 | ✅ gestur geser |
| Regenerate, Continue, Impersonate | `script.js` | `core:domain` | F1 | ✅ |
| Edit, hapus, salin pesan | | `feature:chat` | F1 | ✅ |
| Hapus banyak pesan sekaligus | | `feature:chat` | F1 | 🟡 mode seleksi |
| Sembunyikan pesan dari prompt (ghost) | `system-messages.js` | `core:prompt` | F2 | ✅ |
| Banyak chat per karakter, ganti, ganti nama, hapus | `chats.js` | `feature:chat` | F1 | ✅ |
| Branch (cabang chat dari pesan) | `bookmarks.js` | `feature:chat` | F2 | ✅ |
| Checkpoint / bookmark | `bookmarks.js` | `feature:chat` | F2 | ✅ |
| Import chat dari ST/Ooba/Agnai/CAI tools | `endpoints/chats.js` | `core:stformat` | F2 | ✅ |
| Export chat (JSONL, TXT) | | `core:stformat` | F1 | ✅ |
| Pencarian pesan dalam chat & lintas chat | | `core:database` FTS | F2 | ✅ |
| Format markdown, kutipan berwarna, aksi miring | `message-formatter.js`, showdown | `core:ui` | F1 | ✅ |
| Tampilan reasoning/thinking (collapsible) | `reasoning.js` | `feature:chat` | F1 | ✅ |
| Lampiran gambar (vision) | `chats.js` | `feature:chat`, `core:llm` | F2 | ✅ |
| Lampiran file ke pesan | `chats.js` | `feature:extensions:databank` | F4 | ✅ |
| Itemized prompt (lihat prompt yang dikirim) | `itemized-prompts.js` | `feature:chat` | F2 | ✅ bottom sheet |
| Logprobs viewer | `logprobs.js` | `feature:chat` | F4 | 🟡 |
| Auto-continue jika balasan pendek | | `core:domain` | F2 | ✅ |
| Trim kalimat tak lengkap, single line | `power-user.js` | `core:prompt` | F2 | ✅ |
| Waktu kirim, durasi generate, jumlah token per pesan | | `feature:chat` | F1 | ✅ |
| Welcome screen / chat terbaru | `welcome-screen.js` | `feature:home` | F1 | ✅ |
| Temporary chat (tanpa simpan) | | `feature:chat` | F3 | ✅ |

## Persona

| Fitur ST | Sumber | Modul | Fase | Status |
|---|---|---|---|---|
| Banyak persona (nama, avatar, deskripsi) | `personas.js` | `feature:personas` | F1 | ✅ |
| Posisi deskripsi persona (prompt, AN, at-depth) | | `core:prompt` | F2 | ✅ |
| Lock persona ke chat / karakter, default persona | | `feature:personas` | F2 | ✅ |
| Lorebook persona | | `core:prompt` | F2 | ✅ |

## Grup

| Fitur ST | Sumber | Modul | Fase | Status |
|---|---|---|---|---|
| Buat grup, anggota, avatar gabungan | `group-chats.js` | `feature:groups` | F3 | ✅ |
| Strategi aktivasi: Natural, List, Manual, Pooled | | `core:domain` GroupOrchestrator | F3 | ✅ |
| Mode generate: Swap, Append, Append (disabled incl.) | | `core:prompt` | F3 | ✅ |
| Mute anggota, paksa anggota bicara | | `feature:groups` | F3 | ✅ |
| Auto-mode (bergiliran otomatis) | | `core:domain` | F3 | ✅ |
| Group nudge, scenario override | | `core:prompt` | F3 | ✅ |

## Koneksi API

| Fitur ST | Sumber | Modul | Fase | Status |
|---|---|---|---|---|
| OpenAI-compatible (custom endpoint) | `openai.js` | `core:llm` | F1 | ✅ |
| OpenAI, OpenRouter, DeepSeek, Groq, xAI, Mistral | | `core:llm` | F1 | ✅ |
| Claude (Messages API) | `endpoints/anthropic.js`, `backends/chat-completions.js` | `core:llm` | F1 | ✅ |
| Google AI Studio (Gemini) | `endpoints/google.js` | `core:llm` | F1 | ✅ |
| KoboldCpp, llama.cpp, Ollama, Ooba, Tabby (Text Completion) | `textgen-settings.js`, `backends/text-completions.js` | `core:llm` | F1 | ✅ |
| Sumber Chat Completion lainnya (±15) | | `core:llm` | F2 | ✅ konfigurasi |
| Tipe Text Completion lainnya | | `core:llm` | F2 | ✅ |
| Vertex AI, Azure OpenAI, Cohere, AI21 | | `core:llm` | F2 | ✅ |
| NovelAI, AI Horde, KoboldAI Classic | `nai-settings.js`, `horde.js`, `kai-settings.js` | `core:llm` | F3 | ✅ |
| Daftar model dari API | `textgen-models.js` | `core:llm` | F1 | ✅ |
| Profil koneksi (Connection Manager) | `extensions/connection-manager` | `feature:connections` | F1 | ✅ diangkat jadi fitur inti |
| Banyak API key per sumber, rotasi | `secrets.js` | `core:datastore` | F2 | ✅ |
| Header & body tambahan custom | `additional-headers.js`, `custom-request.js` | `core:llm` | F2 | ✅ |
| Tool calling / function calling | `tool-calling.js` | `core:llm`, `core:domain` | F4 | ✅ |
| Structured output (JSON schema) | | `core:llm` | F4 | ✅ |
| Prompt caching Claude, reasoning effort, web search | | `core:llm` | F2 | ✅ |

## Preset & Mesin Prompt

| Fitur ST | Sumber | Modul | Fase | Status |
|---|---|---|---|---|
| Preset sampler Chat Completion (temp, top_p, dll) | `openai.js`, `preset-manager.js` | `feature:presets` | F1 | ✅ |
| Preset sampler Text Completion (semua sampler) | `textgen-settings.js`, `samplerSelect.js` | `feature:presets` | F2 | ✅ |
| Prompt Manager (urutan, toggle, prompt custom, role, depth) | `PromptManager.js` | `core:prompt`, `feature:presets` | F1 dasar / F2 penuh | ✅ |
| Instruct template (38 preset bawaan) | `instruct-mode.js` | `core:prompt` | F2 | ✅ |
| Context template / story string (Handlebars) | `power-user.js` | `core:prompt` | F2 | ✅ |
| System prompt preset | `sysprompt.js` | `core:prompt` | F2 | ✅ |
| Reasoning template (prefix/suffix/separator) | `reasoning.js` | `core:prompt` | F1 | ✅ |
| Macro (±74 macro: `{{char}}`, `{{random}}`, `{{getvar}}`, `{{if}}`, ...) | `macros/` | `core:prompt` | F1 dasar / F2 penuh | ✅ |
| Variabel lokal & global | `variables.js` | `core:prompt` | F2 | ✅ |
| Author's Note (posisi, depth, frekuensi) | `authors-note.js` | `core:prompt` | F2 | ✅ |
| Logit bias | `logit-bias.js` | `core:llm` | F3 | ✅ |
| CFG scale / negative prompt | `cfg-scale.js` | `core:llm` | F3 | 🟡 hanya backend yang mendukung |
| Chat template auto-deteksi (dari model GGUF) | `chat-templates.js` | `core:prompt` | F3 | ✅ |
| Import/export preset format ST | | `core:stformat` | F1 | ✅ |

## World Info / Lorebook

| Fitur ST | Sumber | Modul | Fase | Status |
|---|---|---|---|---|
| Lorebook: buat, import, export, aktifkan global/per karakter/per chat | `world-info.js` | `feature:worldinfo` | F2 | ✅ |
| Entri: key, secondary key, logika AND/NOT, constant, regex key | | `core:prompt` | F2 | ✅ |
| Posisi: before/after char, AN top/bottom, at-depth (role), EM top/bottom, outlet | | `core:prompt` | F2 | ✅ |
| Scan depth, budget (% konteks / cap), case sensitive, whole words | | `core:prompt` | F2 | ✅ |
| Rekursi, exclude/prevent/delay recursion | | `core:prompt` | F2 | ✅ |
| Probabilitas, inclusion group, group scoring, weight | | `core:prompt` | F2 | ✅ |
| Timed effects: sticky, cooldown, delay | | `core:prompt` | F2 | ✅ |
| Min activations, max depth | | `core:prompt` | F2 | ✅ |
| Filter karakter/tag, trigger per tipe generate | | `core:prompt` | F2 | ✅ |
| Match persona/description/scenario/creator notes | | `core:prompt` | F2 | ✅ |
| Vectorized entries | `extensions/vectors` | `feature:extensions:vectors` | F4 | ✅ |
| Import lorebook dari Novel AI / Agnai / RisuAI | `world-info.js` | `core:stformat` | F2 | ✅ |

## Ekstensi bawaan

| Ekstensi | Modul | Fase | Status |
|---|---|---|---|
| Regex (global, per karakter, per preset; placement & ephemerality) | `feature:extensions:regex`, `core:prompt` | F3 | ✅ |
| Quick Reply (set, tombol, auto-execute, context menu) | `feature:extensions:quickreply` | F3 (teks) / F5 (STscript) | ✅ |
| Summarize / Memory | `feature:extensions:summarize` | F3 | ✅ |
| Token Counter | `feature:extensions:tokencounter` | F2 | ✅ |
| Translate (Google, DeepL, LibreTranslate, ML Kit on-device) | `feature:extensions:translate` | F4 | 🟡 tambah ML Kit |
| TTS (Android TTS, ElevenLabs, OpenAI, Edge, dll) | `feature:extensions:tts` | F4 | 🟡 tambah TTS sistem |
| Speech-to-text input | — | F4 | 🟡 `SpeechRecognizer` Android |
| Image generation (A1111/Forge, ComfyUI, NovelAI, OpenAI, Pollinations, dll) | `feature:extensions:imagegen` | F4 | ✅ |
| Caption (multimodal) | `feature:extensions:caption` | F4 | ✅ |
| Expressions / sprites + klasifikasi | `feature:extensions:expressions` | F4 | 🟡 klasifikasi via LLM / model on-device |
| Gallery | `feature:extensions:gallery` | F4 | ✅ |
| Vectors / RAG (chat, Data Bank, WI) | `feature:extensions:vectors` | F4 | 🟡 embedding via API, opsi on-device |
| Data Bank / Attachments (scrape web, file) | `feature:extensions:databank` | F4 | ✅ |
| Assets downloader | — | F6 | 🟡 |
| Ekstensi pihak ketiga (JS) | — | — | ⛔ tidak ada runtime DOM; opsi sandbox WebView dievaluasi di F6 |

## STscript & otomasi

| Fitur ST | Sumber | Modul | Fase | Status |
|---|---|---|---|---|
| Parser & executor STscript (pipe, closure, scope, break, abort) | `slash-commands/` | `core:stscript` | F5 | ✅ |
| 267 slash command | `slash-commands.js` + ekstensi | `core:stscript` | F5 | 🟡 bertahap, prioritas yang dipakai QR populer |
| Autocomplete command di composer | `autocomplete/` | `feature:chat` | F5 | ✅ |
| Debugger STscript | `SlashCommandDebugController.js` | — | ⛔ atau F6 | |

## Pengaturan, tampilan, data

| Fitur ST | Modul | Fase | Status |
|---|---|---|---|
| Tema (warna, font, ukuran teks, gaya chat bubble/flat/document) | `feature:settings` | F1 dasar / F6 | 🟡 M3 + dynamic color, bukan CSS bebas |
| Background chat (gambar), per chat | `feature:settings` | F2 | ✅ |
| Avatar style, lebar chat, timestamp, nomor pesan | `feature:settings` | F2 | ✅ |
| Bahasa UI (i18n) | `app` | F1 (ID, EN) / F6 (lainnya) | ✅ string resources |
| Backup/restore, auto-backup chat | `feature:settings` | F2 | ✅ |
| Data Maid (bersihkan file yatim) | `feature:settings` | F6 | ✅ |
| Statistik (waktu chat, jumlah pesan) | `stats.js` | F6 | ✅ |
| Pencarian pengaturan | `setting-search.js` | F6 | ✅ |
| Multi-user, login, admin | | — | ⛔ app personal |
| Sinkron dengan server SillyTavern | — | F6 | 🟡 opsional: import/export ZIP, lalu evaluasi sinkron via API ST |
| Accessibility | `a11y.js` | F1+ | ✅ TalkBack, content description, target sentuh 48dp |
