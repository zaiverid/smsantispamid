# SMSANTISPAMID

![Version](https://img.shields.io/badge/version-1.0%20Beta-blue)
![Platform](https://img.shields.io/badge/platform-Android%207.0%2B-green)
![License](https://img.shields.io/badge/license-MIT-lightgrey)
![Languages](https://img.shields.io/badge/languages-EN%20%7C%20ID%20%7C%20RU%20%7C%20MS%20%7C%20AR-orange)

**Download APK:** https://smsantispamid.web.id

> **English:** Block SMS spam. Peace without interruption.  
> **Bahasa Indonesia:** Blokir SMS spam. Tenang tanpa gangguan.  
> **Русский:** Блокируйте спам-СМС. Спокойствие без помех.

---

## 🇬🇧 English Documentation

### Overview
**SMSANTISPAMID** (`com.smsantispamid`) is a privacy-first, open-source Android SMS anti-spam and anti-SMS-masking protection app. It filters spam using manual rules, an on-device offline TensorFlow Lite classifier, smart whitelisting, and a transparent Background IP Tracker that inspects suspicious URLs inside SMS messages to warn users about bank spoofing and phishing links.

No SMS content, phone numbers, or personal data are ever uploaded to external servers. All AI inference, rules, logs, and GeoIP lookups run locally on your device.

### Key Features
- **Blocking & Filtering**
  - Acts as Android's Default SMS App (`RoleManager` / `SMS_DELIVER_ACTION`) to block spam cleanly without root.
  - Fallback `SMS_RECEIVED` filter mode when not set as default SMS app.
  - Manual rules: exact phone number, prefix wildcard (e.g. `+62812*`), keyword, regular expression (Regex), and aggressive unknown-sender blocking.
- **On-Device AI Detection**
  - Offline TensorFlow Lite model (`spam_classifier.tflite`) scoring incoming SMS from `0–100` using 16 behavioral and lexical features.
  - Configurable spam threshold slider (default `70`).
- **Background IP Tracker & Anti-SMS-Masking**
  - Extracts URLs (`http`, `https`, shorteners like `bit.ly`, `tinyurl.com`, `s.id`) from SMS bodies.
  - Resolves domain → IP via encrypted DNS-over-HTTPS (Cloudflare `1.1.1.1` / Google `8.8.8.8`) or offline cache; **only the domain name is queried**.
  - Enriches resolved IPs locally using bundled MaxMind `GeoLite2-City.mmdb` (country, city, ISP/ASN).
  - Heuristic `MaskingDetector` checks claimed bank/e-wallet brands (BCA, BRI, Mandiri, BNI, OVO, DANA, GoPay, DJP, Sberbank) against official shortcodes, official domains, OTP/PIN requests, and suspicious VPS hosting IPs.
  - Explains every warning clearly in `DetailMaskingActivity` and dispatches a high-priority heads-up notification.
- **Whitelist & Spam Log**
  - Auto-whitelist replied recipients, device contacts, and official bank domains.
  - Transparent Spam Log with Restore ("Not Spam"), Permanent Delete, CSV export, and JSON rule backup.
- **Multi-Language & RTL**
  - In-app language switcher (`AppCompatDelegate.setApplicationLocales`) supporting **English**, **Bahasa Indonesia**, **Русский**, **Bahasa Melayu**, and **العربية (RTL)**.

### Screenshots
```text
[ Inbox / Spam / Masking Tabs ]   [ Rules & Whitelist ]   [ Masking Detail Analysis ]
       (Placeholder)                  (Placeholder)             (Placeholder)
```

### Installation
1. **Download APK:** Visit https://smsantispamid.web.id
2. **Build from Source:**
   ```bash
   git clone https://github.com/smsantispamid/smsantispamid.git
   cd smsantispamid
   gradle :app:assembleDebug
   ```
   > **Note:** Set **SMSANTISPAMID** as your **Default SMS App** during onboarding for full blocking capability.

### How to Use
- **Set Default SMS App:** Open app → Onboarding → *Set as Default SMS App* (or Android Settings → Apps → Default apps → SMS app → SMSANTISPAMID).
- **Change Language:** *Settings → Language* → pick English / Bahasa Indonesia / Русский / Bahasa Melayu / العربية.
- **Enable IP Tracker:** *Settings → Background IP Tracker → ON*, select scan interval (`6h` / `12h` / `24h`) and DNS resolver (`Cloudflare DoH`, `Google DoH`, or `Offline Only`).
- **Add Blocking Rule:** Open *Rules* from top toolbar → tap `+` → choose Number, Prefix, Keyword, or Regex.
- **Adjust AI Threshold:** *Settings → AI Spam Threshold* slider (`0–100`).
- **Manage Whitelist:** *Rules & Whitelist → Whitelist tab* → tap `+` to add trusted numbers or official domains.
- **Review Spam Log:** *Toolbar → Spam Log* (or Spam tab) → tap *Restore* or *Delete Permanently*.
- **Inspect Masking Alert:** Tap the orange heads-up notification or *View Details* on a flagged card to open `DetailMaskingActivity`.

### Tech Stack
- **Language:** Kotlin (Android SDK min 24 / target 36)
- **UI:** Classic Android XML Layouts + Material Design 2 (`MaterialComponents`)
- **Database:** Room (SQLite) + DataStore Preferences
- **AI/ML:** TensorFlow Lite (`spam_classifier.tflite`, quantized/lightweight on-device)
- **Background Jobs:** WorkManager (`IpTrackerWorker`)
- **Networking / GeoIP:** OkHttp DNS-over-HTTPS + bundled MaxMind `GeoLite2-City.mmdb`

### Project Structure
```text
app/src/main/
├── assets/
│   ├── spam_classifier.tflite
│   └── GeoLite2-City.mmdb
├── java/com/smsantispamid/
│   ├── ai/         (SpamClassifier)
│   ├── data/       (AppDatabase, DAOs, SettingsPreferences)
│   ├── masking/    (UrlExtractor, DnsResolver, GeoIpLookup, MaskingDetector)
│   ├── model/      (SmsMessage, SpamRule, WhitelistEntry, SpamLog, UrlInfo, IpLookupResult, MaskingAnalysis, TrackerLog)
│   ├── service/    (IpTrackerWorker, SpamNotificationHelper, BootReceiver)
│   ├── sms/        (SmsReceiver, MmsReceiver, SmsSendService, SmsRepository, RuleEngine, WhitelistManager, DefaultSmsHelper)
│   ├── ui/         (MainActivity, OnboardingActivity, RulesActivity, SpamLogActivity, DetailMaskingActivity, IpTrackerLogActivity, SettingsActivity, LanguageActivity, ComposeSmsActivity)
│   └── utils/      (LocaleHelper, FormatUtils, DummyDataSeeder)
└── res/
    ├── values/strings.xml      (English)
    ├── values-in/strings.xml   (Indonesia)
    ├── values-ru/strings.xml   (Russian)
    ├── values-ms/strings.xml   (Malay)
    └── values-ar/strings.xml   (Arabic RTL)
```

### Requirements
- Android 7.0 (API 24) or higher
- 1 GB+ RAM
- ~60 MB free storage

### Known Limitations (Honest Disclosure)
- **Default SMS App Required for Full Blocking:** Android restricts deleting/hiding incoming SMS exclusively to the system's Default SMS App (`SMS_DELIVER_ACTION`). Without default status, fallback mode (`SMS_RECEIVED`) can only classify and alert.
- **AI False Positives/Negatives:** On-device AI heuristics may occasionally misclassify messages; always whitelist critical banks and OTP senders.
- **OEM ROM Restrictions:** Some Android skins (MIUI, ColorOS, OneUI battery optimizers) may restrict background receivers or `WorkManager` unless autostart/battery exemption is granted.
- **IP Tracker Scope:** SMS protocols (SS7/SMPP) do **not** expose the original SMS sender's IP address to mobile apps. **IP Tracker inspects the IP address of URLs/domains found inside the SMS body**, not the carrier SS7 sender IP.
- **Heuristic, Not Forensics:** Anti-masking detection is a **heuristic risk indicator**, not legal forensic evidence. Always verify suspicious alerts directly with your bank's official call center or OJK/authorities.

### Roadmap
- **v1.0 Beta:** Core Default SMS handler, RuleEngine, TFLite classifier, Background IP Tracker, Anti-Masking Detail UI, 5 languages.
- **v1.0 Stable:** Expanded Indonesian/Russian phishing datasets, interactive thread conversation view, automated rule import/restore.
- **v2.0:** Community-verified offline bank shortcode packs & enhanced multilingual NLP model.

### Contributing & License
- **Translations:** Contribute or improve strings in [`app/src/main/res/values/strings.xml`](app/src/main/res/values/strings.xml), [`values-in/strings.xml`](app/src/main/res/values-in/strings.xml), [`values-ru/strings.xml`](app/src/main/res/values-ru/strings.xml), [`values-ms/strings.xml`](app/src/main/res/values-ms/strings.xml), and [`values-ar/strings.xml`](app/src/main/res/values-ar/strings.xml).
- **License:** MIT License.

### Disclaimer
Do not enable aggressive unknown-number blocking without checking your Spam Log regularly. On-device AI and IP Tracker are assistive safeguards and not replacements for official digital forensics. All SMS data remain local on your device (except anonymous domain-only DoH lookups when IP Tracker is enabled).

---

## 🇮🇩 Dokumentasi Bahasa Indonesia

### Ringkasan
**SMSANTISPAMID** adalah aplikasi SMS anti-spam dan anti-SMS-masking yang mengutamakan privasi. Pemblokiran bekerja secara lokal tanpa root dan tanpa mengirim isi SMS ke server. Fitur **Background IP Tracker** memeriksa URL mencurigakan di dalam SMS melalui DNS-over-HTTPS (hanya nama domain yang dicek) serta database GeoIP offline (`GeoLite2-City.mmdb`) untuk mendeteksi indikasi spoofing/penipuan yang mengatasnamakan bank atau instansi.

### Cara Pakai Singkat
1. Unduh APK di **https://smsantispamid.web.id** lalu pasang.
2. Pada halaman Onboarding, ketuk **Jadikan Aplikasi SMS Default** dan izinkan akses SMS/Notifikasi.
3. Aktifkan **Background IP Tracker** (dapat dimatikan kapan saja di *Pengaturan*).
4. Untuk mengganti bahasa: buka *Pengaturan → Bahasa* lalu pilih English, Bahasa Indonesia, Русский, Bahasa Melayu, atau العربية.
5. Ketuk notifikasi peringatan oranye atau tombol *Lihat Detail* untuk memeriksa IP server, wilayah, ISP/ASN, dan alasan deteksi masking.

### Keterbatasan & Disclaimer
- Aplikasi **wajib** dijadikan aplikasi SMS default agar dapat menyaring dan menahan SMS spam sepenuhnya.
- **IP Tracker tidak melacak IP pengirim SMS asli di jaringan operator (SS7)** karena protokol seluler tidak membuka IP pengirim ke aplikasi. Yang dilacak adalah **IP dari domain/URL yang tertulis di dalam SMS**.
- Deteksi anti-masking bersifat **heuristik** (indikator risiko awal), bukan bukti forensik resmi. Untuk pelaporan resmi ke bank atau OJK, lakukan verifikasi manual melalui kanal resmi bank terkait.
- Selalu periksa *Log Spam* secara berkala dan tambahkan nomor bank/OTP penting ke *Daftar Putih*.

---

## 🇷🇺 Документация на русском языке

### Краткое описание
**SMSANTISPAMID** — это приложение для защиты от спам-СМС и спуфинга (маскировки отправителя) с приоритетом конфиденциальности. Фильтрация выполняется локально на устройстве с помощью ручных правил, оффлайн-модели TensorFlow Lite и белого списка. Встроенный **IP-трекер** извлекает ссылки из подозрительных сообщений и проверяет их домены через DNS-over-HTTPS и локальную базу GeoIP (`GeoLite2-City.mmdb`), выявляя фишинг под видом банков.

### Установка и использование
1. Скачайте APK на сайте **https://smsantispamid.web.id**.
2. В мастере настройки выберите **SMSANTISPAMID** приложением для СМС по умолчанию и предоставьте разрешения.
3. Для смены языка перейдите в *Настройки → Язык* (English / Indonesia / Русский / Melayu / العربية).
4. Нажмите на оранжевое предупреждение о маскировке, чтобы открыть экран анализа (`DetailMaskingActivity`) с IP-адресом сервера, регионом, провайдером и объяснением причин.

### Ограничения и дисклеймер
- Для полноценной блокировки приложение должно быть установлено как СМС-клиент по умолчанию.
- **IP-трекер не отслеживает реальный IP отправителя СМС в сети оператора (SS7)** — он определяет только IP-адрес доменов из ссылок внутри текста СМС.
- Обнаружение маскировки является эвристической проверкой, а не криминалистическим доказательством.
- Регулярно проверяйте *Журнал спама* и добавляйте важные номера банков в *Белый список*.

---

**Official Website & Download:** https://smsantispamid.web.id
