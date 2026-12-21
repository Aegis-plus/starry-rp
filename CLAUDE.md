# CLAUDE.md — Starry

Starry adalah port **native Android** dari fitur-fitur
[SillyTavern](https://github.com/SillyTavern/SillyTavern) (frontend LLM untuk
roleplay/chat karakter): Kotlin + Jetpack Compose + Material 3, mobile first,
tanpa server. Lisensi **AGPL-3.0** (karya turunan SillyTavern).

- Package / applicationId: `com.aegisplus.starry` (debug: `.debug`)
- Repo: `Aegis-plus/starry-rp`, branch default `main`
- Bahasa dokumen & UI: Indonesia + Inggris (`values/` = Inggris, `values-in/` = Indonesia)

## Status proyek

Terakhir diperbarui: 2026-12-21

| Fase | Isi | Status |
|---|---|---|
| Rencana | `docs/01`–`docs/07` | ✅ selesai |
| **F0** Fondasi | multi-modul, convention plugins, tema M3, navigasi 4 tab, Room, DataStore, Tink SecretStore, harness golden test, CI | ✅ selesai (commit `6c44068`) |
| **F1** Core Chat (MVP) | import kartu, koneksi LLM + streaming, mesin prompt v1, layar chat, persona, GenerationService | ✅ selesai; crash regex ICU saat buka chat diperbaiki |
| **F2** | World Info, dll. (lihat `docs/07-ROADMAP.md`) | ⏳ berikutnya |
| F3–F6 | lihat `docs/07-ROADMAP.md` | belum |

**Yang sudah berfungsi di app (F1):**
- Karakter: import kartu ST (PNG V2/V3, JSON, CharX) lewat SAF, editor semua field
  (sapaan alternatif, override prompt, character's note), ganti avatar, ekspor PNG/JSON,
  karakter contoh orisinal "Mira" saat pertama kali dibuka.
- Koneksi (Setelan → Koneksi): profil OpenAI-kompatibel (OpenAI, OpenRouter, DeepSeek, Groq,
  xAI, Mistral, custom), Claude, Gemini, KoboldCpp, llama.cpp, Ollama, Ooba, Tabby; API key di
  SecretStore; ambil daftar model; uji koneksi; sampler; template instruct/konteks bawaan ST.
- Chat: streaming, swipe, regenerate, continue, impersonate, edit/salin/hapus/sembunyikan,
  blok reasoning, markdown, daftar chat per karakter, ekspor JSONL ST, GenerationService
  (foreground + tombol Stop) agar balasan tidak terputus saat app di latar belakang.
- Persona (Pustaka → Persona), tab Chat berisi chat terbaru.
- `core:prompt`: port `Generate()` ST 1.19.1 (macro engine baru, Prompt Manager Chat
  Completion, story string + instruct Text Completion, stopping strings, cleanUpMessage).
  Expected output test diturunkan tangan dari kode ST, belum dari dry-run ST sungguhan.

**Belum ada:** World Info, Author's Note UI, regex, Quick Replies, grup, import setelan ST.

Perbarui bagian ini setiap kali sebuah fase atau bagian besar selesai.

## Dokumen rencana (baca sebelum mengerjakan fitur)

| File | Isi |
|---|---|
| `docs/01-ANALISIS-SILLYTAVERN.md` | Cara kerja ST 1.19.1 (commit `72aa6b3`), alur `Generate()` |
| `docs/02-ARSITEKTUR.md` | Stack, modul, lapisan, pipeline generate, provider LLM |
| `docs/03-PETA-FITUR.md` | Semua fitur ST → modul → fase |
| `docs/04-MODEL-DATA.md` | Format kartu V2/V3, chat JSONL, World Info, skema Room |
| `docs/05-PROMPT-ENGINE.md` | Macro, World Info scanner, Prompt Manager, instruct, regex, golden test |
| `docs/06-UI-UX.md` | Navigasi, layar, gestur, layout adaptif |
| `docs/07-ROADMAP.md` | Fase F0–F6, kriteria selesai, risiko |

Saat mem-port perilaku SillyTavern, baca kode sumber ST aslinya (clone dangkal
`https://github.com/SillyTavern/SillyTavern`), jangan menebak. Output prompt
harus identik dengan ST untuk input yang sama.

## Build & test

```bash
export ANDROID_HOME=$HOME/.android-sdk     # atau tulis sdk.dir di local.properties (di-.gitignore)
./gradlew :app:assembleDebug --max-workers=2
./gradlew test --max-workers=2
./gradlew :app:lintDebug --max-workers=2
```

- Butuh JDK 17+ (diuji JDK 21) dan SDK `platforms;android-37.2` + `build-tools;37.0.0`.
  Di cloud container, SDK dipasang dari `dl.google.com` (lingkungan "starry-rp"
  mengizinkannya): unduh `commandlinetools-linux-*_latest.zip`, lalu
  `sdkmanager "platform-tools" "platforms;android-37.2" "build-tools;37.0.0"`.
- Tidak ada `/dev/kvm` di cloud container. Emulator **bisa** jalan dengan emulasi software
  (`ANDROID_I_WANT_MY_TCG=yes emulator -avd <avd> -no-window -accel off`, image
  `system-images;android-34;default;x86_64`, boot ±7 menit) — cukup untuk cek crash saat layar
  dibuka (`adb logcat`), tetapi terlalu lambat untuk mengetik/menavigasi banyak langkah.
  Uji lengkap tetap di perangkat user (APK dari artifact GitHub Actions `starry-debug-apk`).
- Sebelum commit: `test`, `:app:lintDebug` (0 error), dan `:app:assembleDebug` harus lolos.

## Gotcha yang sudah ditemukan (jangan diulang)

- **Regex di Android = ICU, bukan regex JVM.** `}` / `]` literal dan `{` yang bukan
  kuantifier `{n,m}` **wajib di-escape** (`\{\{char\}\}`, bukan `\{\{char}}`). JVM menerimanya
  sehingga unit test lolos, tetapi di perangkat langsung `PatternSyntaxException` (F1: setiap chat
  crash saat dibuka). `AndroidRegexCompatTest` (core:prompt) memindai semua literal regex di
  `src/main` dan gagal bila ada yang ditolak ICU.

- **Kotlin tetap 2.4.x.** Hilt 2.61 hanya membaca metadata Kotlin ≤ 2.4;
  Kotlin 2.5 membuat `hiltJavaCompileDebug` gagal. Naikkan hanya setelah Hilt mendukung.
- **AGP 9 punya Kotlin bawaan.** Jangan pasang plugin `org.jetbrains.kotlin.android`
  di modul Android. Modul JVM murni memakai `org.jetbrains.kotlin.jvm` lewat
  `starry.jvm.library`.
- **compileSdk 37.2** wajib (Compose 1.13 / androidx Hilt 1.4). Diatur di
  convention plugin dengan `compileSdk { version = release(37) { minorApiLevel = 2 } }`
  dari `compileSdk`/`compileSdkMinor` di version catalog.
- **Maven Central sering 429** lewat proxy. Repositori pertama adalah mirror
  resmi Google `https://maven-central.storage-download.googleapis.com/maven2/`
  (di `settings.gradle.kts` dan `build-logic/settings.gradle.kts`). Jika masih
  429: `./gradlew --stop`, jalankan dengan `--max-workers=2`, lalu ulangi.
- **Test memakai `kotlin-test-junit`** (alias `libs.kotlin.test`), bukan
  `kotlin-test` polos — di modul Android, `kotlin.test.Test` tidak ter-resolve tanpanya.
- **Ikon launcher harus di `mipmap-anydpi-v26`.** Memindahkannya ke
  `mipmap-anydpi` (saran lint ObsoleteSdkInt) membuat AAPT gagal menemukan `ic_launcher`.
- `ListItem` Material3 1.5: pakai overload baru dengan headline sebagai trailing
  lambda (`ListItem(leadingContent = ...) { Text(...) }`); overload `headlineContent =` deprecated.
- Room `@Upsert` mengembalikan -1 saat update; pakai `@Insert` bila butuh ID baru.
- Material3 1.5: `ExposedDropdownMenu` adalah extension top-level — wajib
  `import androidx.compose.material3.ExposedDropdownMenu`.
- `NavigationSuiteScaffold` dengan `navigationSuiteItems =` memakai parameter `layoutType`
  (bukan `navigationSuiteType`). Bar tab disembunyikan (`NavigationSuiteType.None`) di luar 4 tab.
- Lint error `LocalContextGetResourceValueCall`: ambil string di Compose lewat
  `LocalResources.current.getString(...)`, bukan `LocalContext.current.getString(...)`.
- Modul Android baru wajib punya `consumer-rules.pro` (boleh kosong), kalau tidak lint gagal.
- Cleartext http diizinkan global di `network_security_config.xml` (NSC tidak bisa rentang IP);
  `core:llm` (`Http.kt` + `UrlSecurity`) yang menolak http ke host non-lokal.
- KDoc berisi `/*` (mis. path `st/*.json`) membuka komentar bersarang → "Unclosed comment".

## Arsitektur & konvensi kode

- Modul: `app`, `build-logic/convention`, `core/*`, `feature/*`. Namespace
  modul otomatis dari path: `:core:designsystem` → `com.aegisplus.starry.core.designsystem`.
- Convention plugin (pakai lewat alias catalog `libs.plugins.starry.*`):
  `android.application(.compose)`, `android.library(.compose)`, `android.feature`,
  `android.room`, `hilt`, `jvm.library`.
- **Aturan dependensi:** `feature:*` hanya bergantung pada `core:*` (otomatis:
  designsystem, model, data), **tidak pernah antar-feature**. Logika inti
  (`core:model`, `core:common`, nanti `core:prompt`, `core:card`, `core:stformat`,
  `core:stscript`) harus **JVM murni** tanpa Android.
- UI: satu `XxxRoute` (ambil ViewModel via `hiltViewModel()`) + `XxxScreen`
  stateless dengan `@Preview`. State lewat `StateFlow` + `collectAsStateWithLifecycle()`.
- Navigasi type-safe: tiap feature punya `navigation/XxxNavigation.kt` berisi
  `@Serializable data object XxxDestination` dan `NavGraphBuilder.xxxScreen()`.
  Tab didaftarkan di `app/.../navigation/TopLevelDestination.kt`.
- Layar tab memakai `Scaffold(contentWindowInsets = WindowInsets(0))` karena
  inset bawah sudah ditangani `NavigationSuiteScaffold`.
- Tema: `StarryTheme` di `core:designsystem` (seed indigo `#4F5BD5`, tertiary
  emas `#F4C542`, dibangun dengan `material-color-utilities`).
- Data dari SillyTavern harus **round-trip tanpa kehilangan field**: simpan
  JSON asli (`rawJson`, `metadataJson`, `extraJson`, `infoJson`) dan merge saat export.
- API key hanya lewat `SecretStore` (Tink + Android Keystore); dikecualikan
  dari backup (`app/src/main/res/xml/*backup*`). Jangan pernah log API key.
- Perubahan skema Room: naikkan `version`, tambahkan migrasi, commit file
  `core/database/schemas/`.
- Setiap string UI baru wajib ada di `values/strings.xml` **dan**
  `values-in/strings.xml`, dengan prefix nama modul (`feature_settings_...`).
- Versi library hanya di `gradle/libs.versions.toml`.

## Git

- Push langsung ke `main` (sesuai permintaan user), kecuali diminta lain.
- Commit sebagai author `Aegis-plus <Aegis-plus@users.noreply.github.com>`.
- Jangan commit `local.properties`, keystore, atau API key.
