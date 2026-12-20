# 01 — Analisis SillyTavern

Sumber yang dianalisis: `SillyTavern/SillyTavern` branch default, versi
**1.19.1**, commit `72aa6b3` (18 Des 2026).

## 1. Gambaran besar

SillyTavern (ST) adalah **frontend LLM untuk power user**, terutama untuk
roleplay dan chat dengan karakter. Ia tidak menjalankan model sendiri; ia
menyusun prompt yang sangat bisa dikustomisasi lalu mengirimnya ke puluhan
backend LLM (cloud maupun lokal).

```
┌──────────────────────────── Browser ────────────────────────────┐
│ public/index.html + public/script.js (12.6k baris) + 100+ modul  │
│ jQuery, DOM manual, state global, event bus                      │
│   • UI, state chat, mesin prompt, World Info, macro, STscript    │
└───────────────────────────────┬─────────────────────────────────┘
                                │ fetch /api/*
┌───────────────────────────────▼─────────────────────────────────┐
│ Node.js + Express  (server.js → src/server-main.js)              │
│   • Penyimpanan file (data/<user>/...)                           │
│   • Proxy ke API LLM (menyimpan API key = "secrets")             │
│   • Parser kartu PNG, tokenizer, thumbnail, multi-user           │
└──────────────────────────────────────────────────────────────────┘
```

Ukuran kode JavaScript (tanpa library pihak ketiga): **±167.000 baris** di
`public/scripts` dan `src`.

**Konsekuensi penting untuk port:** sebagian besar "otak" ST ada di
**frontend** (penyusunan prompt, World Info, macro, grup, STscript), bukan di
server. Server terutama berfungsi sebagai penyimpanan file dan proxy API. Di
Android, keduanya digabung menjadi satu proses app.

## 2. Modul frontend utama (`public/scripts`)

| File | Baris | Fungsi |
|---|---:|---|
| `script.js` | 12.599 | Inti: state chat, `Generate()`, render pesan, swipe, karakter, alur kirim |
| `openai.js` | 7.396 | Chat Completion: 26 sumber API, penyusunan pesan, Prompt Manager, streaming |
| `slash-commands.js` + `slash-commands/` | 7.122+ | STscript: parser, executor, closure, scope, 267 command |
| `world-info.js` | 6.408 | Lorebook: scan keyword, rekursi, budget, timed effects, grup inklusi |
| `power-user.js` | 4.484 | Pengaturan lanjutan, tema, format |
| `personas.js` | 3.006 | Persona pengguna (avatar + deskripsi), lock per chat/karakter |
| `tags.js` | 2.828 | Tag karakter, filter, folder |
| `group-chats.js` | 2.491 | Grup chat: strategi aktivasi, mode gabung kartu |
| `chats.js` | 2.424 | Lampiran file, data bank, manajemen chat |
| `PromptManager.js` | 2.144 | Editor urutan prompt untuk Chat Completion |
| `textgen-settings.js` | 1.849 | Text Completion: 15 tipe backend, sampler |
| `reasoning.js` | 1.702 | Parsing "thinking"/reasoning dari model |
| `tool-calling.js` | 1.175 | Function calling |
| `instruct-mode.js` | 870 | Template instruct (ChatML, Llama 3, Mistral, dll) |
| `macros/` | — | Mesin macro baru: lexer, parser, CST walker, ±74 macro |
| `tokenizers.js` | — | 20 jenis tokenizer, sebagian lokal, sebagian lewat API |
| `extensions/` | — | 13 ekstensi bawaan (lihat §5) |

## 3. Endpoint server (`src/endpoints`) — 39 grup route

```
anthropic  assets  avatars  azure  backgrounds  backups  characters  chats
content  data-maid  extensions  files  google  groups  horde  image-metadata
images  minimax  moving-ui  nanogpt  novelai  openai  openrouter  presets
quick-replies  sd  search  secrets  settings  speech  sprites  stats  themes
tokenizers  translate  users  vector  volcengine  worldinfo
```

Ditambah `backends/chat-completions.js`, `text-completions.js`, `kobold.js`
yang menerjemahkan request ke format masing-masing provider.

## 4. Backend LLM yang didukung

**Chat Completion (26 sumber)**
`openai, claude, openrouter, ai21, makersuite (Google AI Studio), vertexai,
mistralai, custom (OpenAI-compatible), cohere, perplexity, groq, electronhub,
chutes, nanogpt, deepseek, aimlapi, xai, pollinations, moonshot, fireworks,
cometapi, azure_openai, zai, siliconflow, workers_ai, minimax`

**Text Completion (15 tipe)**
`ooba (text-generation-webui), mancer, vllm, aphrodite, tabby, koboldcpp,
togetherai, llamacpp, ollama, infermaticai, dreamgen, openrouter,
featherless, huggingface, generic`

**Lainnya:** KoboldAI Classic, AI Horde, NovelAI.

Sebagian besar sumber Chat Completion memakai format OpenAI
`/v1/chat/completions`, jadi **satu adapter OpenAI-compatible yang
dikonfigurasi** sudah mencakup ±18 sumber. Yang butuh adapter khusus:
Claude (Messages API), Google (Gemini `generateContent`), Vertex AI, Cohere,
AI21, Azure (path dan header berbeda), NovelAI, Horde.

## 5. Ekstensi bawaan

| Ekstensi | Fungsi |
|---|---|
| `regex` | Find/replace regex pada input, output, prompt, tampilan |
| `quick-reply` | Tombol cepat berisi teks/STscript, auto-execute |
| `memory` | Summarize otomatis chat panjang |
| `vectors` | RAG: embedding chat, file, World Info |
| `attachments` | Data Bank: file yang dilampirkan ke chat/karakter |
| `tts` | Text-to-speech (banyak provider) |
| `stable-diffusion` | Generate gambar (A1111, ComfyUI, NovelAI, OpenAI, dll) |
| `caption` | Captioning gambar (multimodal) |
| `expressions` | Sprite ekspresi karakter + klasifikasi emosi |
| `translate` | Terjemahan otomatis pesan |
| `gallery` | Galeri gambar per karakter |
| `token-counter` | Hitung token teks |
| `connection-manager` | Profil koneksi (API + model + preset) |
| `assets` | Unduh aset (background, ekstensi, karakter) |

Plus ekosistem **ekstensi pihak ketiga** (JavaScript yang diinjeksi ke
halaman). Ini tidak bisa dijalankan begitu saja di app native.

## 6. Alur `Generate()` (inti yang harus direplikasi persis)

Diringkas dari `script.js:4290` dan `openai.js`:

1. Tentukan tipe generate: `normal`, `regenerate`, `swipe`, `continue`,
   `impersonate`, `quiet`.
2. Jalankan regex `USER_INPUT` dan simpan pesan pengguna.
3. Kumpulkan bahan kartu: description, personality, scenario, persona,
   examples (`mes_example`), system prompt, post-history instructions,
   depth prompt (Character's Note).
4. **World Info scan** pada N pesan terakhir (+ deskripsi jika diaktifkan),
   dengan rekursi, probabilitas, inclusion group, sticky/cooldown/delay,
   dan budget token. Hasilnya dibagi ke posisi: before/after char,
   Author's Note top/bottom, at-depth, Example Messages top/bottom, outlet.
5. Author's Note dan injeksi at-depth.
6. Susun prompt:
   - **Chat Completion:** Prompt Manager menyusun daftar pesan
     `{role, content}` berdasarkan `prompt_order` (main, worldInfoBefore,
     personaDescription, charDescription, charPersonality, scenario,
     worldInfoAfter, dialogueExamples, chatHistory, jailbreak/PHI, dll).
   - **Text Completion:** story string (template Handlebars) + instruct
     sequence (`input_sequence`, `output_sequence`, `system_sequence`,
     suffix, stop string).
7. Potong riwayat chat dari belakang agar muat dalam `max_context -
   max_tokens` (pakai tokenizer).
8. Substitusi macro (`{{char}}`, `{{user}}`, `{{getvar}}`, `{{random}}`, ...).
9. Kirim ke backend, streaming SSE, tampilkan bertahap.
10. Pisahkan reasoning (`<think>...</think>` atau field reasoning dari API).
11. Regex `AI_OUTPUT`, trim kalimat tak lengkap, simpan sebagai pesan atau
    swipe baru.
12. Untuk grup: pilih karakter berikutnya sesuai strategi aktivasi, ulangi.

## 7. Format data di disk (`data/<user>/`)

```
characters/*.png        kartu karakter (JSON di chunk PNG tEXt 'chara'/'ccv3')
chats/<char>/*.jsonl    satu file per chat; baris 1 = metadata, sisanya pesan
group chats/*.jsonl     chat grup
groups/*.json           definisi grup
worlds/*.json           lorebook World Info
User Avatars/*.png      avatar persona
OpenAI Settings/, TextGen Settings/, KoboldAI Settings/, NovelAI Settings/
instruct/, context/, sysprompt/, reasoning/   preset
QuickReplies/*.json     set Quick Reply
themes/*.json           tema
settings.json           semua pengaturan (power_user, persona, ekstensi, ...)
secrets.json            API key
```

Detail skema ada di [04-MODEL-DATA.md](04-MODEL-DATA.md).

## 8. Hal yang tidak perlu/tidak bisa di-port 1:1

| Fitur ST | Alasan | Pengganti di Android |
|---|---|---|
| Multi-user, login, basic auth, whitelist IP | App personal di satu perangkat | Kunci app via biometrik (opsional) |
| Server proxy & CORS bypass | App native tidak kena CORS | Panggil API langsung |
| Ekstensi pihak ketiga (JS) | Tidak ada DOM/jQuery | Ekstensi bawaan native; opsi sandbox WebView di masa depan |
| Custom CSS / tema CSS bebas | UI Compose, bukan HTML | Tema Material 3 + dynamic color + pengaturan tampilan |
| MovingUI (panel bisa digeser) | Tidak cocok di mobile | Layout adaptif |
| Update via git, plugin server | — | Update lewat Play Store/F-Droid |
| Tokenizer Python/WASM | — | JTokkit (OpenAI), SentencePiece/HF tokenizer via JNI, atau estimasi |
