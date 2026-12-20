# 04 — Model Data & Kompatibilitas Format

## 1. Format SillyTavern yang wajib didukung

### 1.1 Character Card

**Lokasi di PNG:** chunk `tEXt` dengan keyword `chara` (V2, base64 JSON) dan
opsional `ccv3` (V3, base64 JSON). Saat membaca, **utamakan `ccv3`** bila ada,
lalu `chara`. Saat menulis, tulis keduanya: `chara` sebagai V2 dan `ccv3`
dengan `spec: "chara_card_v3"`, sama seperti `src/character-card-parser.js`.

**V2 (`spec: "chara_card_v2"`, `spec_version: "2.0"`)**

```jsonc
{
  "spec": "chara_card_v2",
  "spec_version": "2.0",
  "data": {
    "name": "", "description": "", "personality": "", "scenario": "",
    "first_mes": "", "mes_example": "",
    "creator_notes": "", "system_prompt": "", "post_history_instructions": "",
    "alternate_greetings": [],
    "character_book": { /* lorebook tertanam, format Character Book */ },
    "tags": [], "creator": "", "character_version": "",
    "extensions": {
      "talkativeness": "0.5",
      "fav": false,
      "world": "",                         // nama lorebook yang ditautkan
      "depth_prompt": { "prompt": "", "depth": 4, "role": "system" },
      // + field ekstensi lain: regex_scripts, ... → SIMPAN APA ADANYA
    }
  }
}
```

**V3** menambahkan: `nickname`, `group_only_greetings`, `assets[]`
(`{type, uri, name, ext}`), `creator_notes_multilingual`, `source[]`,
`creation_date`, `modification_date`.

**V1** (JSON datar tanpa `spec`) dikonversi ke V2 saat import.

**CharX** (`.charx`) = ZIP berisi `card.json` (V3) + folder `assets/`.

**Aturan:** seluruh JSON kartu asli disimpan di kolom `raw_json` agar field yang
tidak dikenali tidak hilang. Field yang bisa diedit diproyeksikan ke kolom
Room. Saat export, kolom yang diedit di-merge kembali ke `raw_json`.

### 1.2 Chat `.jsonl`

```jsonc
// Baris 1 — header
{"user_name":"unused","character_name":"unused","create_date":"2026-12-20@10h30m00s","chat_metadata":{
   "note_prompt":"", "note_interval":1, "note_position":1, "note_depth":4, "note_role":0,  // Author's Note
   "world_info":"",          // lorebook khusus chat
   "variables":{},           // variabel lokal
   "persona":"",             // persona terkunci
   "integrity":"uuid", "timedWorldInfo":{...}, "main_chat":"..."  // branch
}}
// Baris 2..n — pesan
{"name":"Seraphina","is_user":false,"is_system":false,"send_date":"...","mes":"teks aktif",
 "swipes":["alt 1","alt 2"],"swipe_id":0,"swipe_info":[{"send_date":"...","gen_started":"...","gen_finished":"...","extra":{}}],
 "gen_started":"...","gen_finished":"...","force_avatar":"...",
 "extra":{"api":"openai","model":"...","reasoning":"...","reasoning_duration":1234,"token_count":120,
          "bias":"","display_text":"","image":"","file":{},"isSmallSys":false,"type":"..."}}
```

Chat grup memakai format yang sama; `name` dan `force_avatar` menentukan
pembicara.

### 1.3 World Info (`worlds/*.json`)

```jsonc
{ "entries": { "0": { "uid":0, "key":[], "keysecondary":[], "comment":"", "content":"",
    "constant":false, "vectorized":false, "selective":true, "selectiveLogic":0,
    "addMemo":false, "order":100, "position":0, "disable":false, "ignoreBudget":false,
    "excludeRecursion":false, "preventRecursion":false, "delayUntilRecursion":0,
    "matchPersonaDescription":false, "matchCharacterDescription":false,
    "matchCharacterPersonality":false, "matchCharacterDepthPrompt":false,
    "matchScenario":false, "matchCreatorNotes":false,
    "probability":100, "useProbability":true, "depth":4, "outletName":"",
    "group":"", "groupOverride":false, "groupWeight":100,
    "scanDepth":null, "caseSensitive":null, "matchWholeWords":null, "useGroupScoring":null,
    "automationId":"", "role":0, "sticky":null, "cooldown":null, "delay":null,
    "characterFilter":{"names":[],"tags":[],"isExclude":false}, "triggers":[],
    "displayIndex":0, "extensions":{} } } }
```

Enum penting:

- `position`: 0 before, 1 after, 2 AN top, 3 AN bottom, 4 at depth,
  5 EM top, 6 EM bottom, 7 outlet
- `selectiveLogic`: 0 AND_ANY, 1 NOT_ALL, 2 NOT_ANY, 3 AND_ALL
- `role` (at depth): 0 system, 1 user, 2 assistant

### 1.4 Preset

| Jenis | Folder ST | Isi utama |
|---|---|---|
| Chat Completion | `OpenAI Settings/` | sampler, `prompts[]`, `prompt_order[]`, toggle format |
| Text Completion | `TextGen Settings/` | semua sampler (temp, min_p, dry, xtc, mirostat, ...) |
| Instruct | `instruct/` | `input_sequence`, `output_sequence`, `system_sequence`, suffix, `stop_sequence`, `first_/last_*`, `wrap`, `names_behavior`, `activation_regex`, ... |
| Context | `context/` | `story_string` (Handlebars), `example_separator`, `chat_start`, `story_string_position/depth/role`, stop strings |
| System prompt | `sysprompt/` | `name`, `content`, `post_history` |
| Reasoning | `reasoning/` | `prefix`, `suffix`, `separator` |
| Quick Reply | `QuickReplies/` | set + daftar QR (label, message, auto-execute flags) |

Semua preset bawaan ST (38 instruct, puluhan context, dll) di-bundle sebagai
asset app (AGPL).

## 2. Skema Room

Prinsip: kolom untuk yang dicari/diurutkan/difilter, `JSON` (TEXT) untuk
struktur yang dibaca utuh, dan `extras_json` untuk field yang tidak dikenali.

```kotlin
@Entity(tableName = "characters")
data class CharacterEntity(
    @PrimaryKey val id: String,              // UUID
    val name: String,
    val nickname: String?,
    val description: String,
    val personality: String,
    val scenario: String,
    val firstMes: String,
    val mesExample: String,
    val creatorNotes: String,
    val systemPrompt: String,
    val postHistoryInstructions: String,
    val alternateGreetings: List<String>,    // TypeConverter JSON
    val groupOnlyGreetings: List<String>,
    val creator: String,
    val characterVersion: String,
    val talkativeness: Float,
    val favorite: Boolean,
    val depthPrompt: String, val depthPromptDepth: Int, val depthPromptRole: Role,
    val linkedWorldId: String?,
    val avatarPath: String,                  // filesDir/characters/<id>.png
    val specVersion: CardSpec,               // V1/V2/V3
    val rawJson: String,                     // JSON kartu asli (round-trip)
    val createdAt: Instant, val updatedAt: Instant, val lastChatAt: Instant?,
)

@Entity data class TagEntity(@PrimaryKey val id: String, val name: String, val color: Int?, val isFolder: Boolean, val sortOrder: Int)
@Entity(primaryKeys = ["characterId","tagId"]) data class CharacterTagCrossRef(val characterId: String, val tagId: String)

@Entity(tableName = "chats")
data class ChatEntity(
    @PrimaryKey val id: String,
    val title: String,                       // = nama file .jsonl di ST
    val characterId: String?,                // null jika grup
    val groupId: String?,
    val personaId: String?,                  // persona terkunci
    val worldId: String?,                    // lorebook khusus chat
    val parentChatId: String?, val branchFromMessageId: Long?,
    val metadataJson: String,                // chat_metadata utuh (AN, timedWorldInfo, dll)
    val createdAt: Instant, val updatedAt: Instant,
    val messageCount: Int,
)

@Entity(tableName = "messages", indices = [Index("chatId","position")])
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val chatId: String,
    val position: Int,                       // urutan dalam chat (mesId)
    val senderName: String,
    val role: MessageRole,                   // USER / CHARACTER / SYSTEM / NARRATOR
    val characterId: String?,                // pembicara di grup
    val forceAvatar: String?,
    val activeSwipe: Int,
    val hidden: Boolean,                     // is_system (ghost)
    val bookmark: String?,
    val sendDate: Instant,
    val extraJson: String,                   // extra{} utuh
)

@Entity(tableName = "swipes", primaryKeys = ["messageId","index"])
data class SwipeEntity(
    val messageId: Long, val index: Int,
    val text: String,
    val reasoning: String?, val reasoningDurationMs: Long?,
    val genStarted: Instant?, val genFinished: Instant?,
    val api: String?, val model: String?, val tokenCount: Int?,
    val infoJson: String,                    // swipe_info[i] utuh
)

@Fts4(contentEntity = SwipeEntity::class) @Entity data class SwipeFts(val text: String)

@Entity data class GroupEntity(@PrimaryKey val id: String, val name: String, val avatarPath: String?,
    val activationStrategy: Int, val generationMode: Int, val allowSelfResponses: Boolean,
    val autoModeDelaySec: Int, val hideMutedSprites: Boolean, val scenarioOverride: String?,
    val joinPrefix: String, val joinSuffix: String, val favorite: Boolean, val rawJson: String)
@Entity(primaryKeys = ["groupId","characterId"]) data class GroupMemberEntity(val groupId: String, val characterId: String, val order: Int, val muted: Boolean)

@Entity data class WorldEntity(@PrimaryKey val id: String, val name: String, val settingsJson: String, val extrasJson: String)
@Entity(indices = [Index("worldId")]) data class WorldEntryEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long, val worldId: String, val uid: Int,
    val keys: List<String>, val secondaryKeys: List<String>, val comment: String, val content: String,
    val constant: Boolean, val disabled: Boolean, val position: Int, val depth: Int, val role: Int,
    val order: Int, val displayIndex: Int,
    val optionsJson: String,                 // semua field lain (probability, group, sticky, ...)
)
@Entity data class WorldBindingEntity(@PrimaryKey(autoGenerate = true) val id: Long, val worldId: String,
    val scope: WorldScope /* GLOBAL, CHARACTER, CHARACTER_EXTRA, CHAT, PERSONA */, val ownerId: String?)

@Entity data class PersonaEntity(@PrimaryKey val id: String, val name: String, val description: String,
    val descriptionPosition: Int, val depth: Int, val role: Int, val avatarPath: String,
    val worldId: String?, val isDefault: Boolean, val lockedCharacterIds: List<String>)

@Entity data class PresetEntity(@PrimaryKey val id: String, val kind: PresetKind /* CC_SAMPLER, TC_SAMPLER, INSTRUCT, CONTEXT, SYSPROMPT, REASONING, NOVEL, KOBOLD */,
    val name: String, val json: String, val builtIn: Boolean)

@Entity data class ConnectionProfileEntity(@PrimaryKey val id: String, val name: String,
    val apiType: ApiType /* CHAT, TEXT, KOBOLD, HORDE, NOVEL */, val source: String, val baseUrl: String?,
    val model: String?, val secretRef: String?, val ccPresetId: String?, val tcPresetId: String?,
    val instructId: String?, val contextId: String?, val sysPromptId: String?, val reasoningId: String?,
    val tokenizer: String?, val extraHeadersJson: String?, val extraBodyJson: String?)

@Entity data class RegexScriptEntity(@PrimaryKey val id: String, val name: String, val scope: RegexScope /* GLOBAL, CHARACTER, PRESET */,
    val ownerId: String?, val findRegex: String, val replaceString: String, val trimStrings: List<String>,
    val placement: List<Int>, val disabled: Boolean, val markdownOnly: Boolean, val promptOnly: Boolean,
    val runOnEdit: Boolean, val substituteRegex: Int, val minDepth: Int?, val maxDepth: Int?, val order: Int)

@Entity data class QuickReplySetEntity(@PrimaryKey val id: String, val name: String, val json: String, val scope: String, val ownerId: String?)
@Entity(primaryKeys = ["scope","ownerId","name"]) data class VariableEntity(val scope: VarScope /* GLOBAL, CHAT */, val ownerId: String, val name: String, val valueJson: String)
@Entity data class AttachmentEntity(@PrimaryKey val id: String, val scope: String, val ownerId: String?, val name: String, val path: String, val mime: String, val size: Long, val textCache: String?)
@Entity data class VectorChunkEntity(@PrimaryKey(autoGenerate = true) val id: Long, val collection: String, val hash: Long, val text: String, val embedding: ByteArray /* float32 LE */, val model: String)
```

## 3. Mapping import/export

| Format ST | Import → | Export ← |
|---|---|---|
| `characters/X.png` | `CharacterEntity` + salin PNG asli + `character_book` → `WorldEntity` (scope CHARACTER) + `extensions.regex_scripts` → `RegexScriptEntity` | Tulis ulang chunk `chara`+`ccv3` ke PNG avatar terkini |
| `chats/X/*.jsonl` | `ChatEntity` (header → `metadataJson`) + `MessageEntity` + `SwipeEntity` | Rekonstruksi JSONL; `mes` = swipe aktif |
| `worlds/*.json` | `WorldEntity` + `WorldEntryEntity` | `{entries:{uid:{...}}}` |
| preset JSON | `PresetEntity.json` (utuh) | apa adanya |
| `settings.json` | sebagian → DataStore (power_user, persona, setting ekstensi yang didukung) | subset yang dikenali |
| ZIP backup `data/default-user/` | semua di atas | semua di atas |

## 4. Migrasi skema

- Room `autoMigrations` untuk perubahan aditif, migrasi manual untuk yang
  lain. Setiap migrasi diuji dengan `MigrationTestHelper`.
- Kolom `*Json` memberi ruang untuk fitur ST baru tanpa migrasi.
