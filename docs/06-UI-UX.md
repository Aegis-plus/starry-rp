# 06 — UI/UX Material 3, Mobile First

## 1. Prinsip desain

1. **Chat adalah pusatnya.** 80% waktu pengguna ada di layar chat. Layar itu
   harus cepat, nyaman dibaca, dan bisa dipakai satu tangan.
2. **Kekuatan ST tetap ada, tapi bertingkat.** ST terkenal dengan puluhan
   panel pengaturan. Di Starry, pengaturan yang sering dipakai ada di quick
   settings (bottom sheet), sedangkan yang jarang ada di layar Settings
   terpisah dengan pencarian. Pengguna baru tidak perlu menyentuh sampler.
3. **Gestur, bukan tombol kecil.** Geser untuk swipe, tekan lama untuk aksi
   pesan, tarik composer untuk memperbesar.
4. **Material 3 asli:** dynamic color, typography scale M3, shape, motion,
   komponen standar. Tidak meniru tampilan web ST.

## 2. Identitas visual Starry

- **Seed color default:** indigo malam `#4F5BD5`, dengan aksen tertiary emas
  bintang `#F4C542`. Skema dihasilkan dengan Material Color Utilities.
- **Dynamic color** (Android 12+) bisa diaktifkan; default memakai skema
  Starry agar identitasnya terasa.
- Tema: Light, Dark, **AMOLED Night** (latar hitam murni + titik bintang samar
  opsional di empty state).
- Tipografi: font sistem (Roboto Flex/Google Sans di perangkat yang
  menyediakan). Ukuran teks chat bisa diatur (90–150%).
- Ikon app: bintang bergaya bubble chat.

## 3. Arsitektur navigasi

```
Ponsel (compact)                     Foldable/tablet (medium/expanded)
┌──────────────────────┐             ┌────┬───────────────┬──────────────────┐
│ Top app bar          │             │Rail│ Daftar        │ Detail (chat)    │
│                      │             │    │ (chat/karakter)│                  │
│   Konten tab         │             │ ☆  │               │                  │
│                      │             │ 👤 │               │                  │
├──────────────────────┤             │ 📚 │               │                  │
│ ☆Chat 👤Karakter 📚Pustaka ⚙Setelan│ │ ⚙  │               │                  │
└──────────────────────┘             └────┴───────────────┴──────────────────┘
NavigationSuiteScaffold otomatis memilih bottom bar / rail / drawer.
```

Empat tujuan utama:

| Tab | Isi |
|---|---|
| **Chat** | Chat terbaru (karakter & grup), dipin di atas, cari |
| **Karakter** | Grid/list karakter & grup, filter tag, favorit, FAB import/buat |
| **Pustaka** | World Info, Persona, Preset (sampler, instruct, context, system prompt), Regex, Quick Reply |
| **Setelan** | Koneksi API, tampilan, perilaku chat, ekstensi, backup, tentang |

Layar chat dibuka **layar penuh** di ponsel (bottom bar disembunyikan), dan
sebagai panel detail di layar lebar.

## 4. Layar-layar utama

### 4.1 Chat terbaru (Home)

- `LargeTopAppBar` "Starry" yang mengecil saat scroll, ikon cari, avatar
  persona aktif (tap = ganti persona).
- Item: avatar, nama, cuplikan pesan terakhir, waktu, badge "sedang
  menulis…" jika generate berjalan di background.
- Geser item: kiri = arsip/hapus (dengan undo snackbar), kanan = pin.
- Empty state: ilustrasi bintang + tombol "Import karakter" dan "Coba
  Seraphina" (karakter contoh bawaan ST).
- Onboarding pertama kali: 3 langkah (pilih API → masukkan key/URL → tes
  koneksi), bisa dilewati.

### 4.2 Karakter

- Toggle grid (kartu besar dengan avatar) ↔ list.
- `FilterChip` tag yang bisa digulir horizontal, chip "Favorit", "Grup".
- Sort: terakhir dipakai, nama, tanggal dibuat, jumlah token.
- FAB "+" → menu: Import file (PNG/JSON/CharX), Import dari URL, Buat baru,
  Buat grup.
- Tekan lama → mode multi-select (`TopAppBar` kontekstual: tag, hapus,
  export).
- **Detail karakter:** header avatar besar + nama + creator + tag, lalu tab
  "Ringkasan | Definisi | Sapaan | Lanjutan | Lore":
  - Ringkasan: creator notes (markdown), tombol "Mulai chat", daftar chat lama.
  - Definisi: description, personality, scenario, examples, dengan jumlah
    token per field.
  - Sapaan: first message + alternate greetings (reorder, tambah).
  - Lanjutan: system prompt, post-history, Character's Note (depth, role),
    talkativeness, regex karakter.
  - Lore: lorebook tertaut + Character Book.
- Editor memakai `OutlinedTextField` multi-baris dengan mode layar penuh
  untuk teks panjang, dan autosave dengan indikator.

### 4.3 Chat (layar paling penting)

```
┌─────────────────────────────────────┐
│ ←  (●) Seraphina          ⋮   ⚙     │ TopAppBar: tap nama = detail karakter
├─────────────────────────────────────┤ ⚙ = Quick settings sheet
│                                     │
│ (●) Seraphina                 10:31 │
│ ┌─────────────────────────────────┐ │
│ │ ▸ Thinking · 4.2s               │ │ reasoning collapsible
│ │ *She smiles softly.* "Welcome   │ │ aksi miring, dialog berwarna
│ │ to the glade, traveler."        │ │
│ └─────────────────────────────────┘ │
│            ‹  2 / 5  ›              │ indikator swipe (hanya pesan terakhir)
│                                     │
│                    Kamu       10:32 │
│        ┌──────────────────────────┐ │
│        │ "Where am I?"            │ │
│        └──────────────────────────┘ │
├─────────────────────────────────────┤
│ [QR1] [QR2] [Lanjut] [Impersonate]  │ Quick Reply bar (bisa disembunyikan)
│ ┌───────────────────────────┐  ┌──┐ │
│ │ Ketik pesan…          📎 🎤│  │➤ │ │ ➤ berubah jadi ■ Stop saat generate
│ └───────────────────────────┘  └──┘ │
└─────────────────────────────────────┘
```

Interaksi:

| Aksi | Gestur |
|---|---|
| Swipe balasan berikutnya/sebelumnya | Geser horizontal pada pesan terakhir; geser kanan di swipe terakhir = generate swipe baru |
| Menu aksi pesan | Tekan lama → `ModalBottomSheet`: Edit, Salin, Hapus, Hapus dari sini ke bawah, Branch, Bookmark, Sembunyikan dari prompt, Lihat prompt, Terjemahkan, Bacakan (TTS), Generate gambar |
| Edit cepat | Ketuk dua kali pesan → edit inline, dengan tombol Simpan/Batal |
| Regenerate / Continue / Impersonate | Tombol di Quick Reply bar atau menu ⋮ composer |
| Stop | Tombol kirim berubah jadi Stop; juga di notifikasi |
| Perbesar composer | Tarik handle composer ke atas → editor layar penuh |
| Lompat ke bawah | FAB kecil muncul saat scroll ke atas, dengan jumlah pesan baru |

Detail:

- Gaya pesan bisa dipilih: **Bubble** (default ponsel), **Flat** (ala ST),
  **Document** (tanpa avatar, untuk novel).
- Streaming: teks muncul halus dengan kursor berkedip; auto-scroll hanya jika
  pengguna sudah di dasar.
- Teks panjang: `LazyColumn` + Paging; markdown di-render sekali lalu di-cache
  per (messageId, swipe, versi).
- Background chat opsional dengan scrim agar teks tetap kontras (cek kontras
  WCAG AA).
- `imePadding()` + `WindowInsets` supaya composer menempel di atas keyboard.
- Haptic ringan saat swipe berpindah dan saat generate selesai.

### 4.4 Quick settings (bottom sheet dari ⚙ di chat)

Sheet dengan `PrimaryTabRow`:

| Tab | Isi |
|---|---|
| **Koneksi** | Profil koneksi aktif (dropdown), model, status koneksi |
| **Preset** | Preset sampler + slider utama (Temperature, Max response, Context size); "Semua sampler…" membuka layar penuh |
| **Prompt** | Prompt Manager ringkas: toggle prompt on/off, drag untuk urutkan |
| **Catatan** | Author's Note (teks, posisi, depth, frekuensi), Character's Note |
| **Lore** | Lorebook aktif untuk chat ini, entri yang terpicu di generate terakhir |
| **Persona** | Ganti persona, kunci ke chat ini |

### 4.5 World Info editor

- Daftar lorebook → daftar entri (`LazyColumn`, cari, filter: aktif/
  constant/disabled, sort berdasarkan order/judul/token).
- Entri ditampilkan sebagai kartu: judul (comment), chip key, indikator posisi
  (ikon), switch aktif.
- Editor entri layar penuh dengan bagian bisa dilipat:
  1. Dasar: judul, key (input chip), konten, posisi, depth/role.
  2. Logika: secondary keys + logika, constant, regex, case/whole words.
  3. Aktivasi: probabilitas, order, inclusion group, weight, scoring.
  4. Waktu: sticky, cooldown, delay.
  5. Rekursi & scan: exclude/prevent/delay recursion, scan depth, sumber match.
  6. Filter: karakter/tag, trigger tipe generate.
- Pengaturan global WI di layar terpisah dengan penjelasan singkat setiap
  opsi (ST minim penjelasan; ini salah satu nilai tambah Starry).

### 4.6 Koneksi API

- Daftar profil koneksi (kartu): nama, ikon provider, model, status.
- Wizard tambah koneksi: pilih **jenis** (Chat Completion / Text Completion /
  lainnya) → pilih **provider** (grid ikon, dengan pencarian) → isi URL/API key
  (field password, tombol paste) → pilih model (daftar dari API, pencarian,
  info context length & harga bila ada) → tes koneksi → simpan.
- Untuk backend lokal: petunjuk "Pastikan KoboldCpp/Ollama di PC bisa diakses
  dari jaringan" + deteksi otomatis di LAN (opsional, mDNS/port umum).

### 4.7 Layar lain

- **Grup:** editor anggota (reorder drag, mute switch), strategi aktivasi
  (`SegmentedButton`), mode generate, auto-mode.
- **Persona:** grid avatar, editor deskripsi, posisi, default, kunci.
- **Preset:** list per jenis, editor JSON mentah untuk power user + editor form.
- **Prompt yang dikirim (itemization):** bar bertumpuk token per bagian
  (system, kartu, WI, riwayat, dll), lalu teks lengkap per pesan, tombol salin.

## 5. Adaptif

| Window class | Layout |
|---|---|
| Compact (< 600dp) | Bottom bar, satu panel, sheet untuk pengaturan |
| Medium (600–840dp) | Navigation rail, list-detail (daftar chat + chat) |
| Expanded (> 840dp) | Rail/drawer, list-detail, **supporting pane** di kanan untuk quick settings/WI saat chat |

Foldable: posisi tabletop → chat di atas, composer & quick reply di bawah
lipatan.

## 6. Aksesibilitas & lokalisasi

- Semua target sentuh ≥ 48dp, content description untuk avatar & ikon.
- Aksi swipe juga tersedia lewat tombol (`‹ ›`) dan custom accessibility
  actions untuk TalkBack.
- Dukung font scaling sistem sampai 200% tanpa layout rusak.
- Bahasa awal: Indonesia & Inggris (string resources), RTL siap.

## 7. Motion

- Transisi shared element avatar dari daftar → chat.
- Container transform untuk FAB → layar buat karakter.
- Animasi kecil bintang saat generate selesai (bisa dimatikan; hormati
  setelan "kurangi animasi" sistem).
