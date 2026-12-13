# ChatX

ChatX হলো একটি modern, secure messaging ও communication Android application, যা WhatsApp ও Telegram-এর ধারণা থেকে অনুপ্রাণিত। পরিকল্পনায় থাকছে private messaging, groups, channels, status, voice/video call এবং SIP calling।

> **Package name:** `com.chatx.app`
> **Platform:** Android (Kotlin, Jetpack Compose, Material 3)
> **Backend:** Supabase (Auth, PostgreSQL, Realtime), পরে Cloudflare Workers

---

## বর্তমান অবস্থা

### ✅ কোড লেখা সম্পন্ন (v0.23.0)

**Phase 1: Project Foundation**
- Android project setup, Gradle (version catalog), GitHub Actions-এ unit test ও debug APK build
- Material 3 theme (light/dark), bottom navigation, Hilt DI, `BaseViewModel`

**Phase 2: Authentication ও Profiles**
- Email + password sign up, email OTP verification, login, logout, forgot password (OTP)
- Session অনুযায়ী routing; session Android Keystore-এর AES-256-GCM key দিয়ে এনক্রিপ্ট হয়ে সংরক্ষিত (`SecureStore`)
- Profile (display name, bio) ও unique `@username` (validation সহ)
- Username search: database function `search_profiles` দিয়ে (prefix, ৩–২০ অক্ষর, সর্বোচ্চ ২০ ফলাফল)
- RLS: নিজের ও chat-partner-এর profile ছাড়া অন্যের profile সরাসরি পড়া যায় না

**Phase 3: Personal Messaging (১-টু-১)**
- Conversation তৈরি/খোঁজা (race-free), realtime messaging (server-side filter সহ)
- Subscribe আগে, history load পরে, ফলে মাঝখানে মেসেজ হারায় না
- নতুন ২০০-র বদলে সর্বশেষ ৫০টি মেসেজ, "Load older messages" দিয়ে পেছনের মেসেজ
- **On-device history (Room + SQLCipher):** চ্যাট খুললেই সংরক্ষিত মেসেজ সাথে সাথে দেখা যায়; স্ক্রিনের মেসেজ সবসময় লোকাল DB থেকে আসে, নেটওয়ার্ক শুধু DB-তে লেখে
- Database passphrase: random ২৫৬-বিট, Keystore-ভিত্তিক encrypted storage-এ; secure storage না পেলে history শুধু memory-তে থাকে, ফাইলে নয়
- প্রতি কনভার্সেশনে sync cursor: অ্যাপ বন্ধ থাকলেও ফিরে এসে মাঝখানের মেসেজ ক্রমান্বয়ে নামে, history-তে ফাঁক পড়ে না
- প্রতিটি লোকাল সারি নির্দিষ্ট অ্যাকাউন্টের (`ownerId`), একই ফোনে অন্য অ্যাকাউন্ট দেখতে পায় না
- Optimistic send: পাঠানোর সাথে সাথেই মেসেজ দেখা যায় ("Sending…"), ব্যর্থ হলে Retry/Delete
- Chat list খোলা অবস্থায় নতুন মেসেজে realtime আপডেট, স্ক্রিনে ফিরলেও refresh
- ব্যবহারকারীকে raw server error নয়, পরিষ্কার বার্তা দেখানো হয়

**Phase 3 (সম্পন্ন অংশ): মেসেজ অ্যাকশন ও নির্ভরযোগ্যতা (v0.9 – v0.21)**
- Reply, edit, delete for everyone (সার্ভার RPC; ছবির ফাইলও মোছে), forward (টেক্সট ও ছবি), pin, reactions
- Sent / Delivered / Read রিসিপ্ট, last seen (Settings থেকে বন্ধ করা যায়)
- ছবি পাঠানো (সাইজ কমিয়ে, EXIF ঘোরানো মেনে, JPEG), private bucket, signed URL (মেয়াদ শেষের আগে নবায়ন)
- Idempotent send: অ্যাপ নিজে message id বানায়, retry-তে duplicate হয় না; অপেক্ষমাণ মেসেজ ডিস্কে থাকে ও অ্যাপ বন্ধ হলেও পরে যায়
- Realtime বিচ্ছিন্ন হলে নিজে reconnect ও মিস হওয়া মেসেজ catch-up; অফলাইন cold start-এ লগইন স্ক্রিনে ফেলে না
- Chat list: শেষ মেসেজের preview (ছবি/ডিলিট সহ), সময়, unread সংখ্যা; তালিকা ডিভাইসে সংরক্ষিত, তাই অফলাইনেও চ্যাট খোলে
- প্রোফাইল ছবি: Settings থেকে বদলানো যায় (private bucket `avatars`, migration `0014`); চ্যাটের হেডারে নামের আগে ছবি, ছবি বা নামে চাপলে সেই ব্যক্তির প্রোফাইল পেজ (ছবি, নাম, @username, bio, last seen)
- Block, report, পাঠানোর গতিসীমা (১০ সেকেন্ডে ২০টি), খালি মেসেজ ও অনুমোদিত ফাইল ধরনের সীমা (সার্ভারে)

### 🟡 পরীক্ষা বাকি
- আসল Supabase project-এ পুরো flow (sign up → OTP → chat) এবং migration `0004` যাচাই
- Custom SMTP (Brevo) পরীক্ষা

### ⬜ বাকি রয়েছে

> **ক্রম পরিবর্তন:** Phase 8 (E2EE) এখন Phase 4-এর পরে করা হবে। নতুন ক্রম: Phase 4 → Phase 8 → Phase 5 → Phase 6 → Phase 7 → Phase 9 → Phase 10।

**Phase 4: Media Sharing (ছবি সম্পন্ন)**
- Supabase Storage (private bucket `attachments`, migration `0005`, `0013` থেকে শুধু JPEG, সর্বোচ্চ ১০ MB)
- video, document (PDF, Word, Excel, text), audio ও voice message: পাঠানো ও দেখা (v0.24, migration `0015`)
- বাকি: পরীক্ষা (ভিডিও ও বড় ফাইল, ব্যাটারি/অনুমতি), thumbnail
- ⚠️ এই ধাপে ফাইল প্রথমে **plaintext** হিসেবে সংরক্ষিত হবে। Phase 8-এ এনক্রিপশন চালু হলে নতুন ফাইল encrypt হবে; আগের ফাইলগুলো migrate বা মুছতে হবে।

**Phase 8: Encryption ও Message Lifecycle**
- End-to-End Encryption (E2EE): Signal Protocol (libsignal), device identity, key management
- Delivery acknowledgment ও server-side payload deletion (নিচে "Encryption ও Retention নীতি" দেখুন)

**Phase 5: Groups** ও **Phase 6: Channels**

**Phase 7: Status ও Privacy**
- 24-hour status, privacy controls, blocking ও reporting, two-step verification

**Phase 9: Calling ও SIP**
- WebRTC signaling, STUN/TURN, voice/video call
- PJSIP integration, SIP account management

**Phase 10: Testing ও Release**
- Unit ও integration test, security test, release signing, Play Store preparation

---

## Encryption ও Retention নীতি (সিদ্ধান্ত)

লক্ষ্য: সব টেক্সট, ডকুমেন্ট, ছবি, ভিডিও, অডিও ও ভয়েস end-to-end encrypted; সার্ভারে কনটেন্ট স্থায়ীভাবে থাকবে না।

- **সার্ভারে কী থাকে:** শুধু ciphertext (অপেক্ষমাণ মেসেজ ও এনক্রিপ্টেড ফাইল), অ্যাকাউন্ট, username, public key ও prekey, এবং metadata (কে কাকে কখন)।
- **Retention:** ডেলিভারি না হলে ciphertext **সর্বোচ্চ ৩০ দিন** থাকে, তারপর স্বয়ংক্রিয়ভাবে মুছে যায়। প্রাপকের ডিভাইস লোকালি সংরক্ষণ করার পর সার্ভারের কপি **আগেই** মুছে ফেলা হয়।
- **History:** ডিভাইসে, Room + SQLCipher (encrypted local DB)-তে। ফোন হারালে history ফেরত আসে না (পরে ঐচ্ছিক encrypted backup)।
- **ফাইল:** Supabase Storage-এর private bucket `attachments`, পাথ `<conversation_id>/<uuid>`। ফাইল encrypt হয় ডিভাইসে random key দিয়ে; key পাঠানো হয় E2EE মেসেজের ভেতরে।
- **সীমা:** Supabase Free plan-এ প্রতি ফাইল ৫০ MB, মোট storage ১ GB। বড় ভিডিওর জন্য পরে plan বা সংকোচন দরকার।
- **৩০ দিনের মোছা কীভাবে হবে:** `pg_cron` দিয়ে `messages`-এর পুরনো সারি মোছা যায়। Storage-এর ফাইল কিন্তু SQL দিয়ে মুছলে আসল ফাইল থেকে যায় (শুধু metadata যায়), তাই ফাইল মুছতে হবে Storage API দিয়ে, অর্থাৎ একটি scheduled Edge Function দিয়ে। এটি লোকাল history চালু হওয়ার সাথে একসাথে যোগ হবে, কারণ এখন history সার্ভার থেকেই লোড হয় এবং আগেভাগে মুছলে ব্যবহারকারী পুরনো মেসেজ হারাবেন।

**বাস্তবায়নের ক্রম:** (১) Room + SQLCipher লোকাল history → (২) libsignal দিয়ে ১-টু-১ টেক্সট E2EE + ডেলিভারির পর মোছা + ৩০ দিনের purge → (৩) এনক্রিপ্টেড মিডিয়া/ভয়েস → (৪) গ্রুপ (Sender Keys) → (৫) কল (WebRTC, signaling-only সার্ভার)।

---

## প্রযুক্তি স্ট্যাক

| বিষয় | ব্যবহৃত প্রযুক্তি |
|---|---|
| Language | Kotlin 2.0.21 |
| UI | Jetpack Compose (BOM 2024.09.00), Material 3 |
| Architecture | MVVM, Repository pattern |
| Navigation | Navigation Compose 2.8.2 |
| Dependency Injection | Hilt 2.52 (KSP দিয়ে) |
| Backend | Supabase Kotlin SDK 3.0.3 (Auth, Postgrest, Realtime) |
| Network engine | Ktor 3.0.1 (Android) |
| Build | AGP 8.7.3, Gradle 8.9, JDK 17, compileSdk 35, minSdk 24 |
| Session ও key storage | Android Keystore (AES-256-GCM), `SecureStore`; পুরনো `security-crypto` শুধু আগের ডেটা সরাতে (পরে বাদ যাবে) |
| Local history | Room 2.6.1 + SQLCipher 4.5.6 (encrypted SQLite) |
| Test | JUnit 4 (unit test) |
| CI | GitHub Actions (unit test + debug APK build) |

---

## প্রজেক্ট কাঠামো

```
app/src/main/java/com/chatx/app/
├── ChatXApp.kt                    # Hilt Application class
├── MainActivity.kt                # Entry point (config না থাকলে ConfigErrorScreen)
├── data/
│   ├── auth/                      # AuthRepository, EncryptedSessionManager
│   ├── profile/                   # ProfileRepository, Profile, validation
│   ├── chat/                      # ChatRepository (সার্ভার), models
│   ├── local/                     # Room + SQLCipher: ChatDatabase, LocalMessageStore, DatabaseKeyStore
│   └── security/                  # SecureStore (Keystore AES-GCM), LegacySecurePrefs (শুধু migration)
├── di/SupabaseModule.kt           # SupabaseClient provider
├── navigation/                    # ChatXRoot, AuthNavHost, ChatXNavHost, SessionViewModel
└── ui/
    ├── base/                      # BaseViewModel, ErrorMessages (error -> friendly message)
    ├── components/                # Auth UI components, validation, ConfigErrorScreen
    ├── screens/                   # auth, chats, chat, profile, groups, channels, calls, settings
    └── theme/

app/src/test/                      # Unit test (chat logic, validation, error messages)
supabase/migrations/               # 0001 ... 0014 (ক্রমানুসারে চালাতে হবে)
gradle/libs.versions.toml          # সব dependency version এক জায়গায়
```

---

## Setup

### ১. Supabase

1. [supabase.com](https://supabase.com)-এ একটি project তৈরি করুন (region: Southeast Asia / Singapore)।
2. **Authentication → Sign In / Providers → Email**: Email provider চালু রাখুন এবং **Confirm email** চালু রাখুন।
3. **Authentication → Email Templates**:
   - **Confirm signup** ও **Reset password** template-এ `{{ .ConfirmationURL }}` সরিয়ে `{{ .Token }}` ব্যবহার করুন।
4. **Authentication → Sign In / Providers → Email → Minimum password length**: `8` করুন (অ্যাপও ৮ অক্ষর চায়, সার্ভারেও একই নিয়ম থাকা ভালো)।
5. **SQL Editor**-এ `supabase/migrations/` ফোল্ডারের ফাইলগুলো **ক্রমানুসারে** চালান: `0001` → `0002` → `0003` → `0004` → `0005`। প্রতিটি আবার চালানো নিরাপদ।
6. **Database → Replication**-এ `messages` টেবিলের realtime চালু আছে কিনা দেখুন (migration-এ করা আছে)।
7. (ঐচ্ছিক) **Authentication → Emails → SMTP Settings**: Custom SMTP যোগ করুন। Free plan-এ built-in email-এর সীমা কম।

### ২. Configuration

Supabase-এর **Project URL** ও **anon public key** দিয়ে configure করতে হবে। উদাহরণ `.env.example`-এ আছে।

- **CI (GitHub Actions):** Repository → Settings → Secrets and variables → Actions-এ `SUPABASE_URL` ও `SUPABASE_ANON_KEY` যোগ করুন।
- **Local build:** `.env.example`-কে `.env` নামে কপি করে মান বসান, তারপর terminal-এ export করুন:

```bash
export SUPABASE_URL="https://your-project-ref.supabase.co"
export SUPABASE_ANON_KEY="your-anon-public-key"
./gradlew assembleDebug
```

> Gradle wrapper এই repo-তে নেই। একবার `gradle wrapper --gradle-version 8.9` চালিয়ে `gradlew`, `gradlew.bat` ও `gradle/wrapper/` commit করুন, তারপর `./gradlew` কাজ করবে।
>
> Release build-এ `SUPABASE_URL`/`SUPABASE_ANON_KEY` না থাকলে build ব্যর্থ হয়। Debug build-এ না থাকলে অ্যাপ "not configured" স্ক্রিন দেখায়।
>
> `.env` ফাইল নিজে থেকে Gradle পড়ে না। উপরের মতো environment variable হিসেবে সেট করতে হয়। `.env` ফাইল git-ignored।

### ৩. Test ও Build

- Unit test: `./gradlew testDebugUnitTest` (CI-তেও চলে)
- **Gradle wrapper:** `gradlew` ও `gradle-wrapper.jar` এই ZIP-এ নেই। একবার GitHub **Actions → Generate Gradle wrapper → Run workflow** চালান, artifact `gradle-wrapper-files` নামিয়ে ফাইলগুলো repo-তে commit করুন। এরপর Android Studio ও `./gradlew` লোকালিও কাজ করবে। (CI এর আগেও চলে, কারণ সেটা নিজে Gradle 8.9 বসায়।)
- Room schema `app/schemas/`-এ তৈরি হয়; ফাইলগুলো commit করে রাখুন, ভবিষ্যতে migration টেস্টে লাগবে।

- GitHub-এ `main` branch-এ push করলে **Actions** tab-এ `Android Debug Build` workflow চলবে।
- সফল হলে `chatx-debug-apk` artifact download করে ফোনে install করুন।

---

## নিরাপত্তা নীতি

- **Anon key** APK-তে থাকে। এটি public key হিসেবে ডিজাইন করা, এবং আসল সুরক্ষা আসবে Row Level Security (RLS) থেকে।
- **`service_role` key** কখনো app, repository, chat বা কোনো log-এ যাবে না। এটি শুধু trusted server-side কোডে ব্যবহার হবে।
- Auth session (token) Keystore-ভিত্তিক encrypted storage-এ থাকে; `allowBackup` বন্ধ।
- Encrypted storage খোলা না গেলে session সংরক্ষিত হয় না (plain-text-এ নামে না)।
- Error-এর raw বার্তা UI বা log-এ যায় না, log-এ শুধু exception-এর ধরন থাকে।
- Keystore, `.env`, SMTP password ও অন্য সব secret git-এ commit করা যাবে না।
- Message payload, plaintext ও private key server log বা analytics-এ যাবে না।

---

## পরবর্তী ধাপ

1. **Phase 4 (মিডিয়া, plaintext-first):** ছবি, ভিডিও, ফাইল ও ভয়েস পাঠানো।
2. **Phase 8 (E2EE টেক্সট ও মিডিয়া):** libsignal দিয়ে ১-টু-১ এনক্রিপশন; সার্ভারে শুধু ciphertext; প্রাপক লোকালি সংরক্ষণ করলে সার্ভারের কপি মোছা; ৩০ দিনের purge (`pg_cron`); এনক্রিপ্টেড মিডিয়ায় আগের plaintext ফাইল migrate।
3. **Phase 5 (গ্রুপ, Sender Keys)**, তারপর **Phase 6 (চ্যানেল)**।
4. Push notification (FCM): এখন নতুন মেসেজ শুধু অ্যাপ খোলা থাকলে আসে, তাই "Delivered" আসলে "অ্যাপে চ্যাট খোলা হয়েছে" বোঝায়।
5. Release signing ও minify (Phase 10)। এখন release বিল্ডে R8 বন্ধ ও signing নেই।
6. `security-crypto` dependency বাদ দেওয়া: পুরনো ইনস্টলগুলো আপডেট হয়ে গেলে `LegacySecurePrefs` ও dependency মুছে ফেলুন।

> **বর্তমান সীমাবদ্ধতা (সৎভাবে):** এখনো E2EE নেই। মেসেজ ও ছবি সার্ভারে সাধারণ (plaintext) ডেটা হিসেবে থাকে, শুধু RLS দিয়ে সুরক্ষিত। অ্যাপে বা প্রচারে "end-to-end encrypted" বলা যাবে না, Phase 8 শেষ না হওয়া পর্যন্ত।

> **নোট ১:** v0.8.0 থেকে history ডিভাইসে জমা হয়। সার্ভার থেকে মোছা চালু করার আগে নিশ্চিত হতে হবে যে সব অপেক্ষমাণ মেসেজ ডিভাইসে নেমে গেছে (ধাপ ২-এ ডেলিভারি-ack দিয়ে করা হবে)। এর আগে purge চালালে যেসব মেসেজ এখনো কোনো ডিভাইসে নামেনি সেগুলো হারাবে।
>
> **নোট ২:** অ্যাপ আনইনস্টল করলে বা ফোন হারালে লোকাল history ফেরত আসে না (backup বন্ধ, key ডিভাইসেই)।

## ডাটাবেস মাইগ্রেশন (Supabase SQL Editor-এ ক্রমানুসারে চালান)

`supabase/migrations/` ফোল্ডারের ফাইলগুলো `0001` থেকে `0018` পর্যন্ত একে একে চালাতে হবে।
v0.20 এর জন্য `0012` (সত্যিকারের delete-for-everyone, idempotent send) এবং
v0.21 এর জন্য `0013` (চ্যাট লিস্ট unread/preview, block/report, rate limit, last-seen সেটিং,
Storage সীমা) এবং
v0.23 এর জন্য `0014` (প্রোফাইল ছবির bucket) লাগবে। অ্যাপ আপডেটের আগে SQL চালিয়ে নিন।

v0.40 এর জন্য `0018` (E2EE key hardening) লাগবে: reinstall করলে পুরনো one-time key মোছা, শুধু chat-partner বান্ডিল পায়,
claim-এ rate limit, `peer_identity_key` ও `my_prekey_count`। **অ্যাপ আপডেটের আগে `0018` চালান।**

### E2EE অবস্থা (v0.40)
- টেক্সট মেসেজ Signal protocol (libsignal) দিয়ে এনক্রিপ্ট হয়। ছবি, ভয়েস ও ফাইল এখনো plaintext।
- সব encrypt/decrypt একটি app-wide lock-এর ভেতরে চলে (ratchet state নষ্ট হওয়া ঠেকাতে)।
- পিয়ারের edit এখন প্রাপকের ফোনে দেখা যায় (নতুন ciphertext decrypt হয়)।
- পিয়ার reinstall করলে পুরনো session বাদ দিয়ে নতুন key দিয়ে session হয়, চ্যাটে "security code changed" নোটিশ আসে।
- One-time pre-key কমে গেলে (১০-এর নিচে) অ্যাপ নিজে নতুন ৫০টি publish করে।
- বাকি: safety number যাচাই, signed pre-key rotation, মিডিয়া এনক্রিপশন, একাধিক ডিভাইস।

### v0.41: E2EE state এখন এনক্রিপ্টেড ডাটাবেসে
- Signal session, one-time pre-key ও কন্টাক্টের identity এখন Room + SQLCipher ডাটাবেসে (আগে SharedPreferences-এ প্রতি মেসেজে পুরো ফাইল লেখা হতো)। ডাটাবেস ভার্সন ৯ (`MIGRATION_8_9`)।
- প্রাইভেট identity, registration id ও signed pre-key আগের মতোই Keystore-ভিত্তিক `SecureStore`-এ।
- পুরনো ইনস্টলের ডেটা প্রথম চালুতে নিজে থেকে ডাটাবেসে কপি হয় (`LegacySignalMigration`), তারপর পুরনো এন্ট্রি মোছা হয়।
- মেসেজ decrypt করার পর plaintext সেভ ও key আপডেট **একই ট্রানজ্যাকশনে**। মাঝখানে অ্যাপ বন্ধ হলে দুটোই বাতিল হয়, পরের sync-এ আবার decrypt হয়, ফলে মেসেজ হারায় না।
- সুরক্ষিত স্থায়ী স্টোরেজ না থাকলে (ডাটাবেস শুধু মেমরিতে) এনক্রিপশন চালুই হয় না, যাতে restart-এ session হারিয়ে চ্যাট না ভাঙে।
- `SecureStore.getString` মেইন থ্রেডে আর অপেক্ষা (sleep) করে না।
- নতুন JVM test: `E2eeRoundTripTest` (দুই ফোনের মেসেজ আদান-প্রদান, উল্টো ক্রম, দ্বিতীয়বার decrypt না হওয়া, rollback, reinstall) ও `LegacySignalMigrationTest`। JVM-এ libsignal native লাইব্রেরি না খুললে এগুলো skip হয়, fail করে না।

### v0.42: আইকন ও এনিমেশন
- **আইকন:** Back তীর, মেসেজ মেনুতে (Reply, Forward, Pin, Copy, Edit, Delete), Block/Report মেনু ও ডায়ালগ, পিন করা ও reply বারে আইকন, ডেলিভারি টিক (✓ sent, ✓✓ delivered, নীল ✓✓ read), "Sending…/Not sent" আইকন, Forwarded চিহ্ন, লগইন/সাইন-আপ ফিল্ডে আইকন (ইমেইল, পাসওয়ার্ড, নাম, কোড), সার্চে Search ও মুছে ফেলার বাটন, চ্যাট লিস্টে ছবি/ডিলিট আইকন, নিচের ট্যাবে সিলেক্ট হলে ভরাট আইকন, প্রোফাইল ছবিতে ক্যামেরা ব্যাজ, Settings-এ আইকন।
- **এনিমেশন:** চ্যাট বা প্রোফাইল খুললে পাশ থেকে স্লাইড (ট্যাবগুলো fade), নিচের ট্যাব বার স্লাইড করে সরে যায়; নতুন মেসেজ fade-in হয় ও জায়গা বদলালে গড়িয়ে যায়; reaction pop করে; error/info/reply/pinned/রেকর্ডিং বার খুলে-বন্ধ হয়; পাঠানো বাটন ও মাইক্রোফোন বাটন একে অপরের জায়গায় বদলায়; রেকর্ডিংয়ের সময় লাল ডট স্পন্দিত হয়; উপরে স্ক্রল করলে "নিচে যান" বাটন আসে; ছবি ও প্রোফাইল ছবি লোড হলে ধীরে ফুটে ওঠে; unread ব্যাজ pop করে; চ্যাট লিস্টের সারি নতুন মেসেজে উপরে উঠে আসে; খালি অবস্থার আইকন fade-in হয়।
- নতুন SQL লাগে না।

### v0.43: নতুন ডিজাইন সিস্টেম (UI/UX)
- **থিম:** পরিমার্জিত রঙের স্তর (surface container), নতুন টাইপ স্কেল (শিরোনাম, বডি, লেবেল), ডার্ক মোডে সাদা ঝলক বন্ধ (window background রঙ), চ্যাট-নির্দিষ্ট রঙ `MaterialTheme.chatX` (বাবল, চ্যাটের পটভূমি, read টিক)।
- **লগইন/সাইন-আপ:** রঙের ঢালু হেডার, অ্যাপ মার্ক, ফর্ম একটি উঁচু কার্ডে (সর্বোচ্চ ৪৪০dp), নতুন ফিল্ড ও বাটন, error/info পিল।
- **চ্যাট লিস্ট:** বড় "Chats" শিরোনাম, গোল সার্চ পিল, বড় ছবি ও পাতলা বিভাজক রেখা, unread হলে নাম বোল্ড ও গোল ব্যাজ।
- **চ্যাট:** ওঠানো হেডার, হালকা রঙের পটভূমি, নীল গ্রেডিয়েন্ট নিজের বাবল ও সাদা/গাঢ় আসা বাবল, একই ব্যক্তির পরপর মেসেজ গ্রুপ (কোণ ও ফাঁক বদলায়), সময়-টিক বাবলের ভেতরে, গোল reaction, ইনপুট একটি গোল পিলে (ফাইল ও ছবির বাটন ভেতরে) ও পাশে গোল Send/মাইক্রোফোন বাটন, তারিখ পিল, লং-প্রেস ও Send-এ হালকা কম্পন (haptic)।
- **সেটিংস:** কার্ডে ভাগ করা (Profile, Privacy, Account), লাল রেখার Log out, নিচে অ্যাপ ভার্সন।
- **অন্যের প্রোফাইল:** রঙের হেডারে বড় ছবি, last seen পিল ও About কার্ড।
- নতুন SQL লাগে না।

### v0.43.1: ডিক্রিপ্ট না হওয়া মেসেজ
- যে এনক্রিপ্টেড মেসেজ এই ফোন ডিক্রিপ্ট করতে পারেনি (`Message.isUndecryptable`), সেটা ডিলিট করা মেসেজের মতো আচরণ করে: শুধু "🔒 Can't decrypt this message" দেখায়, চাপ/লং-প্রেস/সোয়াইপ কাজ করে না। তাই reply, forward, copy, pin, reaction, edit-এর কিছুই হয় না এবং ciphertext কপি হওয়ার সুযোগ নেই।
- ViewModel-ও reply, forward ও pin এ ধরনের মেসেজে আটকে দেয়, যাতে ভবিষ্যতে অন্য কোনো স্ক্রিন থেকেও ডাকলে কাজ না করে।

### v0.43.2: মেসেজ পপআপ
- মেসেজে ট্যাপ করলে শুধু ইমোজির সারি, লং-প্রেস করলে শুধু অ্যাকশনের তালিকা আসে। উপরের শিরোনাম ("React", "Message") ও নিচের বাটন ("Close", "Cancel") নেই। বাইরে ট্যাপ করলে বন্ধ হয়।
