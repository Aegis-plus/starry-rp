# 02 — Arsitektur App Android

## 1. Prinsip

1. **Offline-first, tanpa server.** Semua data di perangkat. Jaringan hanya
   untuk memanggil API LLM/TTS/gambar yang dipilih pengguna.
2. **Logika inti terpisah dari Android.** Mesin prompt, parser kartu, World
   Info, macro, dan STscript ada di modul Kotlin/JVM murni, supaya bisa diuji
   cepat dan hasilnya dibandingkan dengan SillyTavern asli.
3. **Kompatibilitas data dua arah dengan SillyTavern.** Apa pun yang di-import
   dari ST harus bisa di-export kembali tanpa kehilangan field, termasuk
   field yang tidak dikenali (`extensions`, `extra`) yang disimpan apa adanya.
4. **Mobile first, adaptif.** Didesain untuk ponsel satu tangan, lalu melebar
   ke foldable/tablet dengan layout list-detail.
5. **Fitur bertahap.** Setiap fase menghasilkan app yang bisa dipakai.

## 2. Stack teknologi

| Area | Pilihan | Catatan |
|---|---|---|
| Bahasa | Kotlin 2.x | Coroutines + Flow di semua lapisan |
| UI | Jetpack Compose + **Material 3** (termasuk komponen Expressive bila stabil) | Dynamic color (Android 12+), dark/light/AMOLED |
| Layout adaptif | `material3-adaptive` (`NavigationSuiteScaffold`, `ListDetailPaneScaffold`, `SupportingPaneScaffold`) | Bottom bar di ponsel, rail/drawer di layar lebar |
| Navigasi | Navigation Compose type-safe (atau Navigation 3 bila sudah stabil saat mulai) | Deep link ke chat |
| DI | Hilt | |
| Database | Room (SQLite) + FTS4 untuk pencarian pesan | Paging 3 untuk chat panjang |
| Preferensi | DataStore (Proto/JSON) | Pengganti `settings.json` |
| Rahasia (API key) | Android Keystore + Tink (AEAD) | Tidak pernah ikut backup/export kecuali diminta eksplisit |
| HTTP | Ktor Client (engine OkHttp) + SSE | Timeout panjang, cancel = abort |
| Serialisasi | kotlinx.serialization (JSON) | `JsonObject` mentah untuk field tak dikenal |
| Gambar | Coil 3 | Avatar, background, galeri |
| PNG chunk | Parser sendiri (baca/tulis chunk `tEXt`) | Kecil, tanpa dependensi |
| Markdown | commonmark-java → `AnnotatedString` sendiri | Butuh kontrol: kutipan `"..."` berwarna, `*aksi*` miring, sembunyikan tag reasoning |
| Tokenizer | JTokkit (tiktoken), tokenizer HF via JNI (fase lanjut), fallback estimasi | Lihat §8 |
| Background | Foreground Service (tipe `dataSync`/`specialUse`) untuk generate; WorkManager untuk backup | Generate tetap jalan saat layar mati |
| TTS | Android `TextToSpeech` + provider cloud | |
| Tes | JUnit4 + kotlin-test, Turbine, MockWebServer, Compose UI test, Roborazzi (screenshot) | Golden test dari output ST |
| Build | Gradle 9.9, AGP 9.5 (Kotlin bawaan AGP), Kotlin 2.4, version catalog, convention plugins | minSdk 26, compileSdk 37.2, targetSdk 37 |
| Package | `applicationId = "com.aegisplus.starry"` | Modul: `com.aegisplus.starry.core.prompt`, `com.aegisplus.starry.feature.chat`, dst |

## 3. Struktur modul Gradle

```
starry/
├─ app/                         # Application, MainActivity, navigasi tingkat atas, DI root
├─ build-logic/                 # convention plugins (android-library, compose, hilt, jvm-library)
│
├─ core/
│  ├─ model/          [JVM]     # data class domain: Character, Chat, Message, Swipe, WorldInfoEntry,
│  │                            #   Persona, Group, Preset, ConnectionProfile, ...
│  ├─ common/         [JVM]     # Result, dispatcher, util teks, Clock
│  ├─ card/           [JVM]     # parser/penulis Character Card V1/V2/V3, PNG tEXt, CharX (.charx zip), BYAF
│  ├─ stformat/       [JVM]     # import/export format ST: chat JSONL, World Info JSON, preset, QR set, tema
│  ├─ prompt/         [JVM]     # MESIN PROMPT: macro, World Info scanner, instruct/context template,
│  │                            #   Prompt Manager, trimming budget, reasoning parser, regex engine
│  ├─ tokenizer/      [JVM+JNI] # antarmuka Tokenizer + implementasi
│  ├─ stscript/       [JVM]     # lexer/parser/executor STscript (fase lanjut)
│  ├─ network/        [Android] # Ktor client, SSE, interceptor log (redaksi key), retry
│  ├─ llm/            [Android] # adapter provider: OpenAICompatible, Claude, Gemini, Vertex, Cohere,
│  │                            #   Kobold, TextGen (ooba/tabby/llamacpp/ollama/...), Horde, NovelAI
│  ├─ database/       [Android] # Room: entity, DAO, migrasi, FTS
│  ├─ datastore/      [Android] # pengaturan + secrets terenkripsi
│  ├─ data/           [Android] # repository (gabungan DB + file + network)
│  ├─ domain/         [JVM]     # use case: GenerateReply, Swipe, Continue, Impersonate, ImportCard, ...
│  ├─ generation/     [Android] # GenerationService (foreground), antrean, state streaming
│  ├─ designsystem/   [Android] # tema M3, warna, tipografi, komponen bersama (Avatar, MessageBubble, ...)
│  ├─ ui/             [Android] # komponen UI tingkat fitur yang dipakai ulang, renderer markdown
│  └─ testing/                  # fake repository, data contoh, golden fixtures
│
└─ feature/
   ├─ home/            # daftar chat terbaru
   ├─ characters/      # daftar, detail, editor, import kartu, tag/folder
   ├─ chat/            # layar chat, composer, swipe, edit, branch, bookmark, quick reply bar
   ├─ groups/          # editor grup, anggota, strategi aktivasi
   ├─ worldinfo/       # daftar lorebook, editor entri, pengaturan global WI
   ├─ personas/        # persona, lock ke chat/karakter
   ├─ connections/     # profil koneksi, pilih API & model, tes koneksi, secrets
   ├─ presets/         # sampler, instruct, context, system prompt, reasoning, Prompt Manager
   ├─ settings/        # tampilan, perilaku chat, backup/restore, tentang
   └─ extensions/
      ├─ regex/  quickreply/  summarize/  vectors/  databank/
      ├─ tts/  imagegen/  caption/  expressions/  translate/  gallery/
      └─ tokencounter/
```

Aturan dependensi:

```
feature:*  →  core:domain, core:ui, core:designsystem, core:model
core:domain → core:model, core:prompt, (antarmuka repository)
core:data  →  core:database, core:datastore, core:llm, core:card, core:stformat
core:prompt, core:card, core:stformat, core:stscript → hanya core:model + core:common (JVM murni)
feature:* tidak boleh saling bergantung (komunikasi lewat navigasi + domain)
```

## 4. Lapisan & alur data

```
┌──────────── UI (Compose) ────────────┐
│ Screen ← UiState (StateFlow)          │
│ Screen → UiEvent                      │
└──────────────▲───────────┬────────────┘
               │           │
┌──────────────┴───────────▼────────────┐
│ ViewModel (per layar)                  │
└──────────────▲───────────┬────────────┘
               │           │
┌──────────────┴───────────▼────────────┐
│ Use case (core:domain)                 │
│  GenerateReply, Swipe, EditMessage,    │
│  ImportCharacter, ScanWorldInfo, ...   │
└───────▲─────────────┬─────────▲───────┘
        │             │         │
  Repository     PromptEngine   LlmClient
  (Room+file)    (core:prompt)  (core:llm)
```

- **Satu arah:** UI mengirim event, ViewModel memanggil use case, state
  mengalir balik lewat `StateFlow`.
- **Room menjadi sumber kebenaran** untuk chat & metadata. File PNG kartu dan
  avatar disimpan di `filesDir`, path-nya di Room.
- Streaming token tidak ditulis ke DB per token. `GenerationService`
  menyimpan buffer di memori (StateFlow), lalu menulis ke DB per ±500 ms dan
  saat selesai. Jadi jika app mati di tengah jalan, teks parsial tetap ada.

## 5. Pipeline generate

```
User tekan kirim
  │
  ▼
ChatViewModel ──► GenerateReplyUseCase(type = NORMAL|REGENERATE|SWIPE|CONTINUE|IMPERSONATE|QUIET)
  │
  ├─1 RegexEngine.apply(USER_INPUT) → simpan pesan user
  ├─2 GenerationContextLoader: kartu, persona, chat, grup, preset, WI aktif, Author's Note, variabel
  ├─3 WorldInfoScanner.scan(...)     → WiResult(before, after, anTop, anBottom, atDepth[], emTop, emBottom, outlets)
  ├─4 PromptAssembler
  │      ├─ ChatCompletionAssembler (Prompt Manager order) → List<ChatMessage>
  │      └─ TextCompletionAssembler (story string + instruct) → String + stop strings
  ├─5 ContextTrimmer (tokenizer)     → buang riwayat terlama sampai muat
  ├─6 MacroEngine.substitute(...)    → teks final
  ├─7 LlmClient.stream(request)      → Flow<StreamEvent(Text|Reasoning|ToolCall|Usage|Done|Error)>
  ├─8 ReasoningParser                → pisahkan <think> / field reasoning
  ├─9 RegexEngine.apply(AI_OUTPUT), trim kalimat, auto-continue bila perlu
  └─10 MessageRepository.save(message | swipe)
                     │
                     ▼
        GroupOrchestrator (jika grup) → pilih pembicara berikutnya → ulangi dari 2
```

`GenerateReplyUseCase` dijalankan di dalam `GenerationService` (foreground
service dengan notifikasi "Sedang menulis balasan… [Stop]") sehingga:

- Generate tidak terputus saat pengguna pindah app atau layar mati.
- Tombol Stop di notifikasi membatalkan coroutine, dan request HTTP ikut
  di-abort.
- Notifikasi "Balasan selesai" muncul jika app tidak sedang dibuka.

## 6. Abstraksi provider LLM (`core:llm`)

```kotlin
interface LlmProvider {
    val id: ProviderId
    val capabilities: Capabilities      // streaming, tools, vision, reasoning, logprobs, tokenizerEndpoint
    suspend fun listModels(conn: Connection): List<ModelInfo>
    suspend fun testConnection(conn: Connection): ConnectionStatus
    fun stream(conn: Connection, req: GenerationRequest): Flow<StreamEvent>
    suspend fun countTokens(conn: Connection, text: String): Int? = null
}

sealed interface GenerationRequest {
    data class Chat(val messages: List<ChatMessage>, val params: SamplerParams, val tools: List<ToolDef>) : GenerationRequest
    data class Text(val prompt: String, val stop: List<String>, val params: SamplerParams) : GenerationRequest
}
```

Implementasi:

| Kelas | Mencakup |
|---|---|
| `OpenAICompatibleProvider` (dikonfigurasi per sumber: base URL, header, quirk) | OpenAI, OpenRouter, DeepSeek, Groq, xAI, Mistral, Perplexity, Fireworks, Moonshot, Z.AI, SiliconFlow, Chutes, NanoGPT, ElectronHub, AIMLAPI, CometAPI, Pollinations, MiniMax, Workers AI, Custom |
| `AzureOpenAIProvider` | Azure OpenAI |
| `ClaudeProvider` | Anthropic Messages API (system terpisah, prefill, thinking, cache control) |
| `GeminiProvider` / `VertexProvider` | Google AI Studio / Vertex AI |
| `CohereProvider`, `Ai21Provider` | Format khusus |
| `TextGenProvider` (per tipe) | ooba, tabby, koboldcpp, llamacpp, ollama, vllm, aphrodite, mancer, togetherai, infermatic, dreamgen, featherless, huggingface, openrouter-text, generic |
| `KoboldClassicProvider`, `HordeProvider`, `NovelAIProvider` | API khusus |

Konversi format pesan khusus provider (merge pesan system, aturan
user/assistant harus bergantian, dll) diport dari
`src/prompt-converters.js`.

Untuk backend lokal (KoboldCpp, llama.cpp, Ollama di PC), app harus
mengizinkan **HTTP cleartext ke alamat LAN** lewat `network_security_config`
yang hanya membuka rentang privat, dengan peringatan di UI.

## 7. Penyimpanan

- **Room** — karakter (indeks + field kartu), chat, pesan, swipe, grup,
  World Info, persona, tag, preset, Quick Reply, regex, variabel, bookmark,
  statistik. Skema di [04-MODEL-DATA.md](04-MODEL-DATA.md).
- **File** — `filesDir/characters/<uuid>.png` (kartu asli tetap disimpan agar
  export identik), `avatars/`, `backgrounds/`, `gallery/<char>/`,
  `attachments/`, `sprites/<char>/`.
- **DataStore** — pengaturan aplikasi, pengaturan global WI, pilihan preset
  aktif, profil koneksi aktif.
- **Secrets** — API key dienkripsi dengan Tink AEAD, kuncinya di Android
  Keystore. Disimpan per sumber, mendukung banyak key per sumber seperti
  ST.
- **Backup** — export ZIP berstruktur folder `data/default-user/` ala ST, jadi
  hasil backup Android bisa langsung disalin ke instalasi SillyTavern di PC,
  dan sebaliknya. Auto-backup terjadwal lewat WorkManager ke folder pilihan
  pengguna (Storage Access Framework).

## 8. Tokenizer

| Kebutuhan | Solusi |
|---|---|
| Model OpenAI (cl100k, o200k) | JTokkit, Java murni |
| Claude, Gemini, dll | Endpoint count-tokens provider bila ada, jika tidak estimasi |
| Llama/Mistral/Qwen/Gemma/DeepSeek dsb | Fase lanjut: `tokenizers` HF via JNI, file `tokenizer.json` diunduh sesuai kebutuhan |
| Backend lokal | Endpoint tokenize milik KoboldCpp/llama.cpp/ooba/tabby |
| Fallback | Estimasi `ceil(chars / 3.35)` seperti tokenizer "None" di ST |

Hasil tokenisasi di-cache per (tokenizer, hash teks) di memori + Room supaya
trimming chat panjang tetap cepat.

## 9. Keamanan & privasi

- API key tidak pernah ditulis ke log. Interceptor menyamarkan header
  `Authorization`, `x-api-key`, `x-goog-api-key`.
- `android:allowBackup` hanya untuk DB dan pengaturan; secrets dikecualikan.
- Kunci app biometrik opsional (`BiometricPrompt`).
- Konten kartu dari luar dianggap tidak tepercaya: markdown di-render ke
  `AnnotatedString` (tidak ada WebView/HTML), dan link perlu konfirmasi
  sebelum dibuka.

## 10. Strategi pengujian

1. **Golden test mesin prompt.** Jalankan SillyTavern asli dengan sekumpulan
   kartu/chat/preset/WI contoh, rekam prompt final yang dikirim (lewat
   "Prompt Itemization" atau intercept request), simpan sebagai fixture.
   `core:prompt` harus menghasilkan output yang identik.
2. **Unit test** parser kartu (PNG V2/V3, CharX, kartu rusak), JSONL, macro,
   World Info (rekursi, probabilitas dengan seed tetap, timed effects).
3. **Contract test provider** dengan MockWebServer: payload request dan
   parsing SSE per provider.
4. **UI test & screenshot test** (Roborazzi) untuk layar utama dalam
   light/dark dan ukuran ponsel/tablet.
5. **Round-trip test:** import → export → bandingkan JSON (field tak dikenal
   harus tetap ada).
