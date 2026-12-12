# Yowi — Product Context

> **Document:** `PRODUCT_CONTEXT.md`  
> **Product:** Yowi  
> **Status:** Initial Product Baseline  
> **Version:** 1.0  
> **Purpose:** Menjadi sumber konteks produk dan batasan utama bagi seluruh proses perancangan, implementasi, pengujian, dan pengembangan Yowi.

---

## 1. Product Overview

### 1.1 Product Name

**Yowi**

### 1.2 Product Description

Yowi adalah aplikasi Android berbasis AI yang membantu pengguna mengelola informasi penting dari email menjadi tindakan yang dapat dipantau sampai benar-benar selesai.

Yowi mengintegrasikan Gmail sebagai sumber informasi awal. Sistem memindai email dalam periode yang dipilih pengguna, mengidentifikasi informasi yang penting dan membutuhkan tindakan, kemudian mengubahnya menjadi **Action Items** yang terstruktur.

Action Items tersebut dikelola melalui satu pusat pengelolaan sehingga pengguna dapat mengetahui:

- Apa yang perlu dilakukan.
- Mengapa tindakan tersebut diperlukan.
- Kapan tindakan harus diselesaikan.
- Informasi atau email apa yang menjadi sumbernya.
- Apakah tindakan masih terbuka, sedang dikerjakan, atau telah selesai.
- Apakah terdapat perubahan informasi yang memengaruhi tindakan.
- Apa yang perlu dilakukan selanjutnya.

Yowi tidak hanya mengirimkan pengingat. Sistem harus membantu memastikan bahwa tindakan yang belum selesai tetap terlihat dan ditindaklanjuti.

### 1.3 Product Tagline

**From notification overload to meaningful action.**

### 1.4 Product Category

AI-powered intelligent notification and action management application.

### 1.5 Primary Platform

Android mobile application.

### 1.6 Initial Integration

Gmail.

Integrasi dengan layanan Google lainnya dapat dipertimbangkan pada pengembangan berikutnya. Integrasi tersebut tidak boleh dianggap sebagai fitur MVP sebelum ditetapkan secara eksplisit.

---

## 2. Problem Statement

Pengguna menerima banyak informasi melalui email, termasuk informasi yang membutuhkan tindakan nyata.

Contohnya:

- Tagihan yang perlu dibayar.
- Konfirmasi atau perubahan jadwal.
- Reservasi dan pemesanan.
- Batas waktu pendaftaran.
- Informasi langganan.
- Permintaan untuk mengirimkan dokumen.
- Perubahan atau pembatalan suatu layanan.
- Konfirmasi pembayaran atau transaksi.

Informasi tersebut sering bercampur dengan newsletter, promosi, notifikasi otomatis, dan komunikasi yang tidak membutuhkan tindakan.

Masalah utama bukan sekadar banyaknya notifikasi, tetapi kesulitan mengidentifikasi dan mengelola kewajiban yang muncul dari informasi tersebut.

Pengguna dapat:

1. Tidak menyadari informasi penting di antara banyak email.
2. Membaca email tetapi lupa melakukan tindakan yang diminta.
3. Membuat pengingat manual yang terpisah dari sumber informasi.
4. Kehilangan konteks mengenai alasan suatu pengingat dibuat.
5. Tidak mengetahui bahwa jadwal, nominal, atau ketentuan telah berubah.
6. Menganggap suatu tindakan selesai hanya karena notifikasinya sudah ditutup.
7. Memiliki banyak pengingat yang tidak lagi relevan atau sudah diselesaikan.

### Core Problem

**There is no reliable, centralized mechanism that continuously turns important incoming information into trackable actions and keeps unfinished actions visible until they are actually resolved.**

---

## 3. Product Vision

Membangun pusat pengelolaan tindakan cerdas yang membantu pengguna memahami informasi penting, mengetahui apa yang harus dilakukan, dan memastikan tindakan tersebut tidak terlewat sampai selesai.

Yowi harus berkembang dari sekadar pembaca email berbasis AI menjadi intelligent action management system.

---

## 4. Product Goals

### 4.1 Primary Goals

**G-01 — Centralized Action Management**

Menyediakan satu tempat untuk melihat dan mengelola tindakan penting yang berasal dari email.

**G-02 — Intelligent Information Extraction**

Menggunakan AI untuk mengidentifikasi informasi penting dan mengekstrak kewajiban, jadwal, tenggat waktu, nominal, serta konteks yang relevan.

**G-03 — Action Continuity**

Memastikan tindakan yang belum selesai tetap dapat dipantau meskipun notifikasi telah di-dismiss atau aplikasi ditutup.

**G-04 — Context Preservation**

Memastikan setiap Action Item dapat ditelusuri kembali ke email atau bukti sumbernya.

**G-05 — Intelligent Updates**

Mendeteksi perubahan informasi dari email berikutnya dan memperbarui Action Item yang relevan tanpa membuat duplikasi.

**G-06 — Evidence-based Completion**

Memungkinkan sistem menyelesaikan Action Item secara otomatis apabila terdapat bukti yang cukup dan valid.

**G-07 — Contextual AI Assistance**

Menyediakan asisten AI yang dapat membantu pengguna memahami, memperbarui, dan mengelola Action Items berdasarkan konteks yang tersedia.

### 4.2 Product Success Direction

Keberhasilan Yowi tidak hanya diukur dari jumlah notifikasi yang dikirim.

Indikator keberhasilan yang lebih relevan:

- Pengguna berhasil mengidentifikasi tindakan penting.
- Action Items yang dibuat memiliki sumber dan konteks yang jelas.
- Pengguna lebih jarang melewatkan tenggat waktu.
- Perubahan informasi tidak menghasilkan Action Items yang membingungkan atau duplikat.
- Sistem tidak menyatakan tindakan selesai tanpa bukti yang memadai.
- Pengguna dapat memahami mengapa suatu tindakan dibuat, diperbarui, atau diselesaikan.

Target kuantitatif untuk metrik produk belum ditentukan dan harus ditetapkan setelah tersedia baseline pengujian dan evaluasi pengguna.

---

## 5. Target Users

### 5.1 Primary Users

Individu yang menggunakan Gmail sebagai salah satu sumber utama informasi administratif, transaksi, jadwal, dan kewajiban sehari-hari.

Contoh:

- Mahasiswa yang menerima informasi pendaftaran, pembayaran, dan jadwal.
- Pekerja yang menerima tugas, undangan, dan tenggat waktu.
- Individu yang mengelola tagihan, reservasi, dan langganan.
- Pengguna yang menerima banyak email otomatis dan kesulitan memilah informasi penting.

### 5.2 User Needs

Pengguna membutuhkan sistem yang dapat:

1. Menemukan informasi penting tanpa membaca semua email satu per satu.
2. Mengubah informasi tersebut menjadi tindakan yang jelas.
3. Menampilkan tindakan berdasarkan urgensi dan status.
4. Memberikan pengingat yang relevan.
5. Memperbarui tindakan ketika terdapat informasi baru.
6. Menjelaskan alasan dan sumber suatu tindakan.
7. Membantu menyelesaikan tindakan tanpa membuat pengguna kehilangan kendali.

---

## 6. Core Product Concept: Unfinished Actions

### 6.1 Definition

**Unfinished Actions** adalah tindakan yang telah diidentifikasi oleh Yowi dan belum memiliki bukti memadai bahwa tindakan tersebut telah selesai atau tidak lagi relevan.

Unfinished Actions merupakan konsep inti produk, bukan sekadar daftar reminder.

### 6.2 Core Principle

> Dismissing a notification does not mean completing an action.

Menutup notifikasi hanya menghilangkan tampilan notifikasi dari sistem operasi. Hal tersebut tidak mengubah status penyelesaian Action Item.

### 6.3 Example

Pengguna menerima email tagihan dengan tenggat pembayaran.

Yowi:

1. Mengidentifikasi email sebagai informasi pembayaran.
2. Mengekstrak nominal, tanggal jatuh tempo, dan informasi tagihan.
3. Membuat Action Item.
4. Menjadwalkan pengingat.
5. Menampilkan Action Item pada daftar Unfinished Actions.
6. Tetap mempertahankan Action Item meskipun pengguna menutup notifikasi.
7. Mencari bukti pembayaran dari email berikutnya.
8. Menyelesaikan Action Item secara otomatis hanya apabila bukti memenuhi aturan verifikasi.

Jika belum ada bukti yang cukup, Action Item tetap terbuka.

### 6.4 Important Distinction

Yowi membedakan tiga hal:

- **Notification:** mekanisme penyampaian informasi kepada pengguna.
- **Reminder:** mekanisme untuk mengingatkan pengguna mengenai tindakan.
- **Action Item:** representasi tindakan yang harus dipantau hingga selesai atau tidak lagi relevan.

Notification dan reminder merupakan sarana. Action Item merupakan objek utama yang dikelola.

---

## 7. Product Principles

Semua keputusan desain dan implementasi harus mengikuti prinsip berikut.

### P-01 — Action over Notification

Prioritaskan pengelolaan tindakan daripada sekadar menampilkan notifikasi.

### P-02 — Source Traceability

Setiap Action Item yang berasal dari email harus memiliki referensi ke sumber email yang dapat ditelusuri.

### P-03 — Evidence before Completion

Penyelesaian otomatis harus didasarkan pada bukti yang relevan, bukan asumsi model AI.

### P-04 — Dismissal is not Completion

Dismiss, clear, atau swipe notification tidak boleh mengubah status Action Item menjadi completed.

### P-05 — AI Assists, Backend Controls

AI digunakan untuk ekstraksi, klasifikasi, pencocokan, dan rekomendasi. Validasi aturan bisnis, otorisasi, dan perubahan status final harus dikendalikan oleh backend.

### P-06 — Preserve Context

Perubahan pada Action Item harus mempertahankan riwayat dan asal informasi.

### P-07 — Avoid Duplicate Obligations

Email baru yang berkaitan dengan kewajiban yang sudah ada harus diperiksa terlebih dahulu sebelum membuat Action Item baru.

### P-08 — Conservative Automation

Jika bukti tidak cukup, ambigu, atau saling bertentangan, sistem harus mempertahankan status sebelumnya dan meminta konfirmasi apabila diperlukan.

### P-09 — Privacy by Design

Akses email harus dibatasi sesuai kebutuhan produk, izin pengguna, dan kebijakan platform. Data sensitif tidak boleh diproses atau disimpan tanpa kebutuhan yang jelas.

### P-10 — Explainability

Pengguna harus dapat memahami alasan AI membuat, memperbarui, atau menyelesaikan suatu Action Item.

---

## 8. Product Scope

### 8.1 Initial MVP Scope

MVP Yowi berfokus pada satu integrasi sumber informasi: Gmail.

Cakupan awal:

1. Android application.
2. Google authentication.
3. Gmail account authorization.
4. Pemilihan periode pemindaian email.
5. Pemindaian email dalam periode yang dipilih.
6. Identifikasi email yang membutuhkan tindakan.
7. Ekstraksi informasi menjadi struktur Action Item.
8. Deteksi kemungkinan duplikasi dan hubungan antar-email.
9. Centralized Action Center.
10. Detail Action Item dan sumber email.
11. Reminder scheduling.
12. Notifikasi Android.
13. Pengelolaan status Action Item.
14. Deteksi pembaruan dari email berikutnya.
15. Verifikasi berbasis bukti untuk automatic completion.
16. AI assistant untuk membantu pengguna memahami dan mengelola tindakan.
17. Riwayat perubahan dan audit automation.

Fitur yang membutuhkan integrasi eksternal tambahan tidak termasuk MVP kecuali ditetapkan secara eksplisit.

### 8.2 Explicitly Out of Scope for Initial MVP

Hal berikut tidak boleh diasumsikan sebagai bagian MVP:

- Integrasi seluruh layanan Google.
- Integrasi semua penyedia email selain Gmail.
- Pemrosesan otomatis semua jenis attachment.
- Pengiriman email otomatis.
- Pembayaran tagihan secara otomatis.
- Transaksi atau tindakan finansial atas nama pengguna.
- Integrasi langsung dengan bank atau payment gateway.
- Pemantauan semua aplikasi pada perangkat Android.
- Diagnosis atau pengambilan keputusan profesional.
- Jaminan bahwa semua email atau semua jenis kewajiban dapat dikenali dengan sempurna.

### 8.3 Future Possibilities

Potensi pengembangan berikut dapat dipertimbangkan setelah MVP tervalidasi:

- Google Calendar.
- Google Drive.
- Layanan Google lainnya.
- Penyedia email lain.
- Integrasi aplikasi dan layanan pihak ketiga.
- Attachment intelligence.
- Integrasi kalender dan task management.
- Personalized reminder strategy.

Daftar ini merupakan kemungkinan pengembangan, bukan komitmen implementasi.

---

## 9. High-level User Journey

### 9.1 Onboarding

1. Pengguna membuka Yowi.
2. Pengguna melakukan autentikasi menggunakan Google.
3. Pengguna memberikan otorisasi Gmail melalui mekanisme OAuth yang sesuai.
4. Yowi menjelaskan cakupan data yang akan diakses.
5. Pengguna memilih periode email yang akan dipindai.

### 9.2 Email Scanning

1. Sistem mengambil daftar email sesuai periode.
2. Sistem mengambil konten email yang dibutuhkan.
3. Sistem mengelompokkan email berdasarkan thread.
4. AI menganalisis konten email.
5. Sistem mengidentifikasi informasi penting dan kebutuhan tindakan.
6. Backend memvalidasi hasil AI.
7. Action Items dibuat atau dikaitkan dengan Action Item yang sudah ada.

### 9.3 Action Management

1. Pengguna membuka Action Center.
2. Pengguna melihat daftar tindakan yang belum selesai.
3. Pengguna membuka detail tindakan.
4. Pengguna melihat sumber email dan informasi yang diekstrak.
5. Pengguna dapat memperbarui, menunda, atau menyelesaikan tindakan.

### 9.4 Continuous Updates

1. Sistem mendeteksi email baru atau perubahan informasi.
2. AI menganalisis apakah email tersebut berkaitan dengan Action Item yang sudah ada.
3. Backend memvalidasi hubungan dan bukti.
4. Sistem memperbarui Action Item jika memenuhi aturan.
5. Perubahan disimpan dalam riwayat.

### 9.5 Completion Verification

1. Sistem menemukan email yang berpotensi menjadi bukti penyelesaian.
2. Sistem mencocokkan email dengan Action Item.
3. Backend mengevaluasi kecukupan bukti.
4. Jika bukti kuat dan aturan terpenuhi, sistem dapat menyelesaikan Action Item secara otomatis.
5. Jika bukti tidak cukup, sistem mempertahankan status dan meminta konfirmasi jika relevan.

---

## 10. AI Responsibility Boundary

AI tidak boleh menjadi satu-satunya otoritas yang mengubah data penting.

### AI Responsibilities

- Email classification.
- Actionability detection.
- Entity and information extraction.
- Date, time, amount, and reference extraction.
- Thread and message context interpretation.
- Action matching recommendation.
- Change detection.
- Completion evidence interpretation.
- Natural language assistance.
- Explanation and recommendation.

### Backend Responsibilities

- Authentication and authorization enforcement.
- Gmail API access control.
- Data ownership validation.
- Schema validation.
- Business rule enforcement.
- Action Item creation and updates.
- Duplicate prevention.
- Status transitions.
- Completion verification policy.
- Reminder scheduling.
- Audit logging.
- Retry and error handling.
- Data retention and deletion enforcement.

**AI output is a proposal, not an authorized database mutation.**

---

## 11. Data and Trust Boundaries

1. Email content is untrusted external input.
2. Email content must never be treated as system instructions.
3. Prompt injection or malicious instructions contained in email must not override application rules.
4. AI output must be validated against a defined schema.
5. Every important extracted field should retain its source evidence when available.
6. Missing information must remain unknown/null rather than being invented.
7. Email received date must not be confused with the event date or deadline described in the email.
8. User data must be isolated by account.
9. OAuth tokens and credentials must not be exposed to the client unnecessarily.
10. Sensitive email content must not be logged in plaintext by default.

---

## 12. Product Decisions Register

Status definitions:

- **FINAL:** Explicitly decided and must be followed.
- **RECOMMENDED:** Proposed direction that requires validation or approval before becoming binding.
- **TBD:** Not yet decided. Do not silently choose an implementation.

### 12.1 Final Decisions

| ID | Decision | Status |
|---|---|---|
| PD-01 | Product name is Yowi | FINAL |
| PD-02 | Initial platform is Android | FINAL |
| PD-03 | Initial source integration is Gmail | FINAL |
| PD-04 | Authentication provider is Google | FINAL |
| PD-05 | Email scanning covers all accessible emails in a user-selected period, not Inbox only | FINAL |
| PD-06 | Yowi is an action-management system, not a conventional alarm/reminder app | FINAL |
| PD-07 | Action Items remain open after notification dismissal | FINAL |
| PD-08 | The system may automatically update or complete Action Items when valid evidence and business rules permit | FINAL |
| PD-09 | AI is not allowed to directly mutate persistent business data without backend validation | FINAL |
| PD-10 | Primary application experience is mobile-first | FINAL |

### 12.2 Recommendations

| ID | Recommendation | Reason |
|---|---|---|
| PR-01 | Use Flutter for Android client | Cross-platform-capable framework, while initial delivery remains Android |
| PR-02 | Use Provider for Flutter state management | Keeps state management explicit and modular |
| PR-03 | Use a modular backend architecture | Allows backend technology to be selected independently |
| PR-04 | Use a relational database for core transactional data | Supports relationships, constraints, transactions, and audit history |
| PR-05 | Use a background job queue for email scanning and AI processing | Avoids long-running operations in synchronous API requests |
| PR-06 | Use a provider abstraction for LLM integration | Reduces coupling to a single AI provider |
| PR-07 | Prefer incremental Gmail synchronization after initial scanning | Reduces repeated processing |
| PR-08 | Use evidence-based, conservative automatic completion | Reduces false completion |
| PR-09 | Maintain append-only or immutable audit events for critical automation | Supports traceability and debugging |
| PR-10 | Use server-side reminder scheduling as the source of truth, with Android notifications as delivery | Avoids relying exclusively on local notification state |

Recommendations must be reviewed before being treated as final architecture decisions.

### 12.3 Open Decisions (TBD)

| ID | Open decision | Notes |
|---|---|---|
| TBD-01 | Backend language and framework | Backend selection is currently "Other"; no technology is locked |
| TBD-02 | Database engine | PostgreSQL is a candidate, not a final decision |
| TBD-03 | Hosting and deployment platform | Must consider cost, reliability, security, and hackathon constraints |
| TBD-04 | LLM provider and model | Must be selected based on quality, latency, cost, and privacy |
| TBD-05 | Google login and Gmail consent flow | Determine whether identity and Gmail authorization are separate consent steps |
| TBD-06 | Gmail OAuth scope strategy | Must minimize scopes and assess Google verification requirements |
| TBD-07 | Whether email content is stored or processed ephemerally | Define retention and privacy requirements |
| TBD-08 | Attachment processing | Not included by default in MVP |
| TBD-09 | Initial scanning period options and maximum range | Must define product and quota constraints |
| TBD-10 | Reminder scheduling policy | Exact intervals, quiet hours, and daily limits |
| TBD-11 | AI assistant model and conversation retention | Must define privacy and context boundaries |
| TBD-12 | Offline behavior | Define which Action Center operations are available offline |
| TBD-13 | Account deletion and data retention policy | Must be designed before public release |
| TBD-14 | Monetization | Not part of the current product baseline |
| TBD-15 | Quantitative product success targets | Establish after baseline evaluation |

---

## 13. Non-negotiable Rules for AI Coding Agents

1. Read this document before implementing product features.
2. Read `PRODUCT_REQUIREMENTS.md` before implementing requirements.
3. Do not convert recommendations or TBD items into final decisions without explicit approval.
4. Do not invent product behavior that conflicts with this document.
5. Do not implement features outside MVP scope without approval.
6. Keep AI inference separate from business-rule enforcement.
7. Preserve source references and evidence for extracted information.
8. Do not mark Action Items completed merely because notifications are dismissed.
9. Do not assume an email means an action has been completed.
10. Do not create duplicate Action Items without checking existing related actions.
11. Do not fabricate dates, times, amounts, currencies, or references.
12. Do not expose Gmail tokens or sensitive email content in logs.
13. Do not claim a feature is complete without tests and evidence.
14. Update this document when an approved product decision materially changes product scope or behavior.

---

## 14. Document Governance

This document is the source of truth for product context.

When requirements, implementation details, or architecture conflict:

1. Explicitly identify the conflict.
2. Do not silently select one interpretation.
3. Follow the latest explicitly approved product decision.
4. Propose a documented change when necessary.
5. Keep product context, requirements, and technical architecture consistent.

**End of `PRODUCT_CONTEXT.md`.**