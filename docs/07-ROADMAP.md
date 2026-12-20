# 07 — Roadmap

Perkiraan usaha di bawah untuk **1 developer Android berpengalaman** penuh
waktu. Dengan bantuan AI coding dan tim lebih besar, waktunya bisa jauh lebih
singkat, tapi urutannya tetap sama.

## F0 — Fondasi (±1–2 minggu) ✅ selesai

- Proyek Gradle multi-modul, version catalog, convention plugins, CI (GitHub
  Actions: build, lint, unit test, ktlint/detekt).
- `core:designsystem`: tema Starry M3, dynamic color, tipografi.
- Navigasi + `NavigationSuiteScaffold` dengan 4 tab kosong.
- Room skeleton, DataStore, Tink secrets, Hilt.
- Harness golden test di `core:testing`.

**Selesai jika:** app terpasang, tab berpindah, CI hijau.

Catatan hasil F0: modul yang dibuat baru yang dibutuhkan F0; modul lain di
dokumen 02 (`core:card`, `core:prompt`, `core:llm`, dst.) ditambahkan saat
fasenya dimulai. Tab Karakter sudah bisa membuat, memfavoritkan, dan menghapus
karakter (nama saja) untuk menguji alur Room → repository → UI.

## F1 — Core Chat / MVP (±5–7 minggu)

- `core:card`: import/export PNG & JSON (V1/V2/V3).
- Karakter: daftar, detail, editor, favorit, karakter contoh bawaan.
- Persona dasar.
- Koneksi: profil, OpenAI-compatible (+ preset OpenAI/OpenRouter/DeepSeek/
  Groq/xAI/Mistral/custom), Claude, Gemini, KoboldCpp, llama.cpp, Ollama,
  Ooba, Tabby; daftar model; tes koneksi.
- Mesin prompt v1: Prompt Manager dengan preset default ST, macro inti,
  trimming dengan JTokkit/estimasi; text completion dengan beberapa template
  instruct populer (ChatML, Llama 3, Mistral, Gemma, Alpaca).
- Chat: kirim, streaming, stop, swipe, regenerate, continue, impersonate,
  edit/hapus/salin, banyak chat per karakter, reasoning collapsible, markdown.
- `GenerationService` foreground + notifikasi.
- Export chat JSONL.
- Preset sampler dasar.

**Selesai jika:** pengguna bisa import kartu dari Chub/ST, menghubungkan
OpenRouter atau KoboldCpp, dan chat panjang dengan swipe tanpa crash; golden
test kasus dasar lolos.

**➜ Rilis alfa tertutup.**

## F2 — Mesin Prompt Lengkap (±6–8 minggu)

- World Info lengkap (semua fitur di §3 dokumen 05) + editor + import format
  lain + Character Book.
- Semua template instruct/context/sysprompt/reasoning bawaan ST + editor.
- Prompt Manager penuh (prompt custom, injeksi absolut, semua toggle format).
- Macro penuh + variabel.
- Author's Note, Character's Note, posisi persona, lock persona.
- Semua sumber Chat/Text Completion lain, multi-key, header/body custom.
- Tag & folder, bulk edit, branch, bookmark, hide message, pencarian FTS,
  import chat format lain, lampiran gambar (vision), itemized prompt.
- Backup/restore ZIP kompatibel ST + auto-backup.
- Background chat, pengaturan tampilan.

**Selesai jika:** golden test WI/instruct/PM lolos ≥ 95% kasus; backup dari ST
di PC bisa dipulihkan di Starry dan sebaliknya.

**➜ Rilis beta terbuka.**

## F3 — Grup & Ekstensi Inti (±4–5 minggu)

- Grup chat lengkap (4 strategi, 3 mode, auto-mode, mute, nudge).
- Regex (global/karakter/preset), Quick Reply (tanpa STscript dulu:
  teks + aksi bawaan), Summarize.
- NovelAI, Horde, KoboldAI Classic; logit bias; CFG.
- Import dari URL; temporary chat; auto-deteksi chat template.

## F4 — Ekstensi Media & RAG (±5–6 minggu)

- TTS (sistem + cloud), STT input suara.
- Image generation (A1111/Forge, ComfyUI workflow, NovelAI, OpenAI, dll) +
  galeri.
- Caption & vision, expressions/sprites.
- Translate (termasuk ML Kit on-device).
- Data Bank/lampiran + Vectors (embedding via API; evaluasi on-device kecil).
- Tool calling, structured output, logprobs.

## F5 — STscript & Otomasi (±5–7 minggu)

- `core:stscript`: lexer/parser/executor kompatibel (pipe `|`, closure `{: :}`,
  scope, named args, `/if`, `/while`, `/times`, break, abort).
- Port command bertahap: prioritas command yang dipakai set Quick Reply
  populer (gen, send, sendas, sys, setvar/getvar, echo, popup, buttons, input,
  trigger, swipe, del, cut, inject, member-*, wi-*, ...), lalu sisanya.
- Quick Reply dengan STscript + auto-execute.
- Autocomplete command di composer.

## F6 — Polish & Rilis (±3–4 minggu, lalu berkelanjutan)

- Statistik, Data Maid, pencarian pengaturan, bahasa tambahan.
- Optimasi performa (chat 10.000+ pesan, cold start < 1 detik, baseline
  profile), screenshot test, aksesibilitas audit.
- Evaluasi sinkron dengan server ST dan sandbox WebView untuk ekstensi JS.
- Rilis Play Store (cek kebijakan konten AI generatif & user-generated content)
  dan F-Droid (cocok dengan AGPL).

## Total

| Fase | Perkiraan |
|---|---|
| F0–F1 (MVP) | ±2 bulan |
| F2 (beta) | +±2 bulan |
| F3–F5 (fitur setara ST) | +±4 bulan |
| F6 | +±1 bulan |
| **Total menuju paritas fitur** | **±9 bulan** (1 dev) |

## Risiko & mitigasi

| Risiko | Dampak | Mitigasi |
|---|---|---|
| ST berkembang cepat (rilis tiap beberapa minggu) | Paritas cepat usang | Catat versi ST target; golden test diperbarui per rilis; prioritaskan fitur yang banyak dipakai |
| Perbedaan regex JS vs Java | Regex/WI key berperilaku beda | Penerjemah pola + test suite besar |
| Tokenizer tidak akurat untuk model non-OpenAI | Konteks kelebihan/kekurangan | Endpoint tokenize backend; margin aman; HF tokenizer via JNI |
| Android membunuh proses saat generate | Balasan hilang | Foreground service + simpan parsial berkala |
| Kebijakan Play Store soal konten AI/NSFW | Ditolak/diturunkan | Rating konten, filter opsional, distribusi F-Droid/APK sebagai alternatif |
| Ekosistem ekstensi pihak ketiga ST tidak jalan | Pengguna power user kecewa | Port ekstensi populer secara native; evaluasi sandbox JS |
| Lisensi AGPL | Wajib open source | Repo publik sejak awal, header lisensi, kredit ke SillyTavern |

## Langkah berikutnya yang disarankan

1. Setujui dokumen ini (atau minta revisi).
2. Mulai **F0**: buat kerangka proyek Gradle multi-modul Starry dan CI.
3. Siapkan fixture golden test pertama dari instalasi SillyTavern asli.
