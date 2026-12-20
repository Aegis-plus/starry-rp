# 05 — Mesin Prompt (`core:prompt`)

Modul ini paling kritis. Kualitas balasan di Starry sepenuhnya bergantung pada
apakah prompt yang disusun **identik** dengan yang disusun SillyTavern untuk
input yang sama. Modul ini Kotlin/JVM murni, tanpa Android, tanpa I/O.

## 1. Antarmuka utama

```kotlin
class PromptEngine(
    private val macros: MacroEngine,
    private val worldInfo: WorldInfoScanner,
    private val regex: RegexEngine,
    private val tokenizer: Tokenizer,
) {
    fun build(ctx: GenerationContext): BuiltPrompt
}

data class GenerationContext(
    val type: GenerationType,               // NORMAL, REGENERATE, SWIPE, CONTINUE, IMPERSONATE, QUIET
    val character: CharacterCard?,           // null jika grup (pakai members)
    val group: GroupContext?,
    val persona: Persona,
    val chat: List<ChatMessage>,             // sudah termasuk swipe aktif, tanpa yang hidden
    val chatMetadata: ChatMetadata,          // Author's Note, variabel lokal, timed WI state
    val worlds: List<WorldBook>,             // gabungan global + karakter + chat + persona
    val worldSettings: WorldInfoSettings,
    val api: ApiMode,                         // CHAT_COMPLETION(promptManager) | TEXT_COMPLETION(instruct, context)
    val sysPrompt: SystemPromptPreset?,
    val reasoning: ReasoningTemplate?,
    val regexScripts: List<RegexScript>,
    val globalVariables: Map<String, JsonElement>,
    val limits: ContextLimits,                // maxContext, maxResponse
    val quietPrompt: String? = null,
    val random: Random,                       // diinjeksi → tes deterministik
    val clock: Clock,
)

sealed interface BuiltPrompt {
    val itemization: PromptItemization        // rincian token per bagian (untuk layar "Prompt yang dikirim")
    val wiState: TimedWorldInfoState          // state sticky/cooldown baru → disimpan ke chat metadata
    data class Chat(val messages: List<ChatMessage>, override val itemization: PromptItemization, override val wiState: TimedWorldInfoState) : BuiltPrompt
    data class Text(val prompt: String, val stopStrings: List<String>, override val itemization: PromptItemization, override val wiState: TimedWorldInfoState) : BuiltPrompt
}
```

## 2. Macro engine

ST 1.19 memakai mesin macro baru (`public/scripts/macros/engine`: Lexer →
Parser → CST → Walker, dengan registry). Port strukturnya:

```
MacroLexer → MacroParser → MacroNode tree → MacroEvaluator(env, registry)
```

- **Registry:** `name → MacroDefinition(args, evaluate(env, args))`.
- **Env:** char, user, persona, group, chat, variabel, model, waktu, random.
- Mendukung argumen (`{{random::a::b}}`, `{{roll:1d20}}`), blok
  (`{{if}}…{{else}}…{{/if}}`), nested, escape, dan `{{trim}}`.

Macro yang harus ada (dari `macros/definitions`):

| Kelompok | Macro |
|---|---|
| Core | `space newline noop trim if else input reverse roll random pick banned outlet original` |
| Karakter/persona | `user char group groupNotMuted notChar charPrompt charInstruction charDescription charPersonality charScenario persona mesExamples mesExamplesRaw charDepthPrompt charCreatorNotes charFirstMessage charVersion systemPrompt` |
| Chat | `lastMessage lastMessageId lastUserMessage lastCharMessage firstIncludedMessageId firstDisplayedMessageId lastSwipeId currentSwipeId allChatRange lastGenerationType idleDuration` |
| Variabel | `setvar addvar incvar decvar getvar hasvar deletevar setvarkey getvarkey` + versi `globalvar` |
| Env | `model isMobile maxPrompt maxContext maxResponse hasExtension` |
| Waktu | `time date weekday isotime isodate datetimeformat timeDiff` |
| Instruct | `instructInput instructOutput instructSystem …` (sequence instruct aktif) |
| Legacy | `<USER>`, `<BOT>`, `<CHAR>`, `{{original}}` |

`{{random}}` dan `{{pick}}`: `pick` harus stabil per chat (ST memakai seed
dari hash chat + posisi). Port algoritmanya persis.

## 3. World Info scanner

Port dari `world-info.js` (`checkWorldInfo`), dibagi menjadi kelas kecil yang
bisa diuji:

```
WorldInfoScanner
 ├─ ScanBufferBuilder   — N pesan terakhir (scanDepth) + sumber tambahan (persona, description, scenario, ...)
 ├─ KeyMatcher          — plain / regex (/.../flags), case sensitive, whole words, transformasi macro di key
 ├─ SelectiveLogic      — AND_ANY, NOT_ALL, NOT_ANY, AND_ALL untuk secondary keys
 ├─ TimedEffects        — sticky, cooldown, delay (state per chat, berdasarkan jumlah pesan)
 ├─ InclusionGroups     — group, groupOverride, groupWeight, group scoring
 ├─ ProbabilityRoller   — memakai Random yang diinjeksi
 ├─ RecursionController — loop rekursi, excludeRecursion, preventRecursion, delayUntilRecursion (level), maxRecursionSteps
 ├─ MinActivations      — perluas scan depth sampai minimal N entri aktif / max depth
 ├─ BudgetAllocator     — budget % dari maxContext (dan cap), urut berdasarkan order, ignoreBudget
 └─ PositionRouter      — distribusi ke before/after/AN top/AN bottom/atDepth(depth, role)/EM top/EM bottom/outlet
```

Pengaturan global WI (`world_info_*` di ST): `depth`, `min_activations`,
`min_activations_depth_max`, `budget`, `budget_cap`, `include_names`,
`recursive`, `case_sensitive`, `match_whole_words`, `use_group_scoring`,
`max_recursion_steps`, `overflow_alert`, `character_strategy`
(evenly / character first / global first).

## 4. Chat Completion assembler (Prompt Manager)

- Preset CC berisi `prompts[]` (identifier, name, role, content, system_prompt,
  marker, injection_position, injection_depth, injection_order, forbid_overrides)
  dan `prompt_order[]` (urutan + enabled per karakter, default karakter
  `100001`).
- **Marker** diisi dari konteks: `worldInfoBefore`, `personaDescription`,
  `charDescription`, `charPersonality`, `scenario`, `worldInfoAfter`,
  `dialogueExamples`, `chatHistory`. Prompt bawaan: `main`, `nsfw`,
  `jailbreak` (post-history), `enhanceDefinitions`.
- Prompt dengan `injection_position = ABSOLUTE` disisipkan ke riwayat chat pada
  `injection_depth`.
- Prompt khusus: `impersonate`, `continueNudge`, `groupNudge`, `quietPrompt`,
  `authorsNote`, `summary`, `vectorsMemory`, `vectorsDataBank`, `bias`.
- Pengaturan format: `names_behavior` (none/default/completion/content),
  `continue_prefill`, `continue_postfix`, `squash_system_messages`,
  `wrap_in_quotes`, `send_if_empty`, `assistant_prefill` (Claude),
  `use_sysprompt`, `custom_prompt_post_processing` (merge/semi/strict/single).
- Algoritma budget: masukkan semua prompt non-history dulu, lalu isi riwayat
  chat dari pesan terbaru ke terlama sampai token habis. Example dialog
  dimasukkan sesuai mode (selalu / bila muat / tidak pernah).

## 5. Text Completion assembler

1. Render **story string** (sintaks Handlebars subset: `{{#if x}}…{{/if}}`,
   variabel: `system, description, personality, scenario, persona, wiBefore,
   wiAfter, loreBefore, loreAfter, anchorBefore, anchorAfter, mesExamples,
   mesExamplesRaw, char, user, trim`). Perlu interpreter Handlebars kecil, tidak
   perlu library penuh.
2. Bungkus dengan `story_string_prefix/suffix` instruct, tempatkan sesuai
   `story_string_position` (default di atas, atau in-chat di depth/role).
3. Format setiap pesan dengan sequence instruct: `input_sequence` +
   `input_suffix`, `output_sequence` + `output_suffix`, `system_sequence`, varian
   `first_*` / `last_*`, `names_behavior` (none/force/always), `wrap`,
   `macro` (substitusi `{{name}}` dalam sequence).
4. `example_separator`, `chat_start`, `user_alignment_message`.
5. **Stop strings**: `stop_sequence`, sequence sebagai stop
   (`sequences_as_stop_strings`), nama sebagai stop (`names_as_stop_strings`),
   custom stopping strings.
6. Prefill `last_output_sequence` + nama karakter, plus prefix reasoning bila
   "start reply with" aktif.
7. Trimming riwayat sesuai budget token.
8. Auto-pilih template berdasarkan `activation_regex` terhadap nama model.

## 6. Reasoning parser

- Template `{prefix, suffix, separator}` (DeepSeek `<think>`, Gemma, GPT-OSS
  `analysis` channel, dll; diambil dari `default/content/presets/reasoning`).
- Untuk stream: state machine yang mendeteksi prefix di awal output,
  mengarahkan token ke `reasoning` sampai suffix, lalu ke `text`.
- Untuk API yang mengirim reasoning terpisah (Claude thinking, DeepSeek
  `reasoning_content`, OpenRouter `reasoning`, Gemini thoughts) → langsung ke
  field reasoning.
- Opsi: tambahkan reasoning ke prompt (`add_to_prompts`, max N), auto-expand,
  tampilkan durasi.

## 7. Regex engine

- Placement: `USER_INPUT(1)`, `AI_OUTPUT(2)`, `SLASH_COMMAND(3)`,
  `WORLD_INFO(5)`, `REASONING(6)`.
- Ephemerality: `markdownOnly` (hanya tampilan), `promptOnly` (hanya prompt),
  keduanya mati = mengubah teks tersimpan.
- `minDepth`/`maxDepth`, `trimStrings`, `substituteRegex` (NONE/RAW/ESCAPED,
  macro di dalam pola), `{{match}}`, `$1`.
- **Perbedaan sintaks regex JS vs Java:** buat penerjemah kecil untuk flag
  (`/pola/gimsuy`), named group `(?<n>)` (sudah sama), lookbehind (didukung
  Java), `\d` unicode, dan `$<name>` di replacement → `${name}`. Wajib ada
  test suite khusus.

## 8. Golden tests

```
core/testing/golden/
  cases/
    001-basic-cc/            input.json (kartu, chat, preset, settings)  expected.json (messages)
    002-instruct-chatml/     input.json                                    expected.txt
    003-wi-recursion/
    004-wi-timed-sticky/
    005-group-swap/
    ...
```

Fixture dibuat dengan menjalankan SillyTavern asli (versi yang dicatat di
README fixture) dan mengambil prompt final dari request yang dikirim ke mock
API. Setiap kali Starry menyelaraskan diri dengan versi ST baru, fixture
dibuat ulang dan diff-nya ditinjau.
