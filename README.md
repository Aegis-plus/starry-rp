# Starry — rencana port SillyTavern ke Android native

Repositori `starry-rp` ini berisi **rencana arsitektur** untuk menulis ulang fungsi
[SillyTavern](https://github.com/SillyTavern/SillyTavern) (LLM frontend untuk
roleplay & chat karakter) menjadi **aplikasi Android native** dengan
**Kotlin + Jetpack Compose + Material 3**, mobile first.

Status: **Fase F0 (fondasi) selesai.** Kerangka app sudah bisa di-build dan
dipasang: 4 tab (Chat, Karakter, Pustaka, Setelan), tema Material 3 Starry,
database Room, penyimpanan API key terenkripsi, dan CI. Fitur chat dengan LLM
belum ada; itu fase F1. Lihat [docs/07-ROADMAP.md](docs/07-ROADMAP.md).

## Build

Kebutuhan: JDK 17+ (diuji dengan JDK 21) dan Android SDK dengan
`platforms;android-37.2`.

```bash
./gradlew :app:assembleDebug      # APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew test                    # unit test semua modul
./gradlew :app:lintDebug          # lint
```

Atau buka folder ini di Android Studio versi terbaru. Setiap push ke `main`
menjalankan GitHub Actions yang membangun APK debug (bisa diunduh dari tab
Actions → artifact `starry-debug-apk`).

## Struktur modul

```
app/                 shell app, navigasi 4 tab (NavigationSuiteScaffold)
build-logic/         convention plugin Gradle
core/common          util JVM: dispatcher, ID, format tanggal ST
core/model           model domain (Character, Chat, ChatMessage, Persona, ...)
core/designsystem    tema Material 3 Starry (indigo + emas), komponen bersama
core/database        Room: karakter, persona, chat, pesan, swipe
core/datastore       pengaturan app (DataStore) + SecretStore (Tink + Keystore)
core/data            repository
core/testing         harness golden test
feature/home         tab Chat
feature/characters   tab Karakter
feature/library      tab Pustaka
feature/settings     tab Setelan
```

> **Starry** adalah nama app ini. App ini proyek independen, bukan produk
> resmi SillyTavern: jangan memakai nama dan logo "SillyTavern" di app yang
> dirilis. Lihat bagian lisensi di bawah.
>
> **Package name / applicationId:** `com.aegisplus.starry` (dari akun GitHub
> `Aegis-plus`; tanda hubung dihapus karena tidak valid di package name).

## Dokumen

| Dokumen | Isi |
|---|---|
| [docs/01-ANALISIS-SILLYTAVERN.md](docs/01-ANALISIS-SILLYTAVERN.md) | Cara kerja SillyTavern: arsitektur, modul, alur generate, ukuran kode |
| [docs/02-ARSITEKTUR.md](docs/02-ARSITEKTUR.md) | Arsitektur app Android: stack, modul Gradle, lapisan, alur data, keputusan teknis |
| [docs/03-PETA-FITUR.md](docs/03-PETA-FITUR.md) | Matriks semua fitur SillyTavern → modul Android → fase |
| [docs/04-MODEL-DATA.md](docs/04-MODEL-DATA.md) | Skema Room, format kompatibel (Character Card V2/V3, chat JSONL, World Info, preset) |
| [docs/05-PROMPT-ENGINE.md](docs/05-PROMPT-ENGINE.md) | Rancangan mesin prompt: macro, World Info, instruct/context template, Prompt Manager |
| [docs/06-UI-UX.md](docs/06-UI-UX.md) | Desain Material 3: navigasi, layar, gestur, layout adaptif |
| [docs/07-ROADMAP.md](docs/07-ROADMAP.md) | Fase pengerjaan, urutan, perkiraan usaha, risiko |

## Ringkasan keputusan

- **Tanpa server.** SillyTavern adalah server Node.js + web UI. App Android
  memanggil API LLM langsung dari perangkat; semua logika server
  (penyimpanan, proxy API, parser kartu) ditulis ulang di Kotlin.
- **Kompatibel dengan data SillyTavern.** Kartu karakter PNG/JSON (V1/V2/V3,
  CharX), chat `.jsonl`, lorebook World Info, dan preset JSON bisa
  di-import dan di-export tanpa kehilangan data.
- **Mesin prompt sebagai modul Kotlin murni** (`core:prompt`) yang tidak
  bergantung pada Android, jadi bisa diuji unit dan dibandingkan langsung
  dengan output SillyTavern (golden tests).
- **Streaming lewat foreground service**, supaya generate tidak putus saat
  app ditinggal ke background.
- **Ekstensi bawaan ditulis ulang native** (Regex, Quick Reply, Summarize,
  TTS, Image Gen, Translate, Vectors, dll). Ekstensi pihak ketiga berbasis
  JavaScript tidak didukung di versi awal.

## Lisensi

SillyTavern berlisensi **AGPL-3.0**. Port ini membaca kode sumbernya, memakai
ulang format data, nilai default, dan preset bawaan (instruct/context
template, dll), sehingga app ini harus dianggap karya turunan dan **dirilis di
bawah AGPL-3.0** dengan kode sumber terbuka. Lihat [LICENSE](LICENSE).
