# ChatX

ChatX হলো একটি modern, secure messaging ও communication Android application, যা WhatsApp ও Telegram-এর ধারণা থেকে অনুপ্রাণিত। পরিকল্পনায় থাকছে private messaging, groups, channels, status, voice/video call এবং SIP calling।

> **Package name:** `com.chatx.app`
> **Platform:** Android (Kotlin, Jetpack Compose, Material 3)
> **Backend:** Supabase (Auth, PostgreSQL, Realtime), পরে Cloudflare Workers

---

## বর্তমান অবস্থা

### ✅ সম্পন্ন (যাচাই করা হয়েছে)

**Phase 1: Project Foundation**
- Android project setup, Gradle, GitHub Actions দিয়ে debug APK build
- Material 3 theme (light ও dark mode), typography, rounded shapes
- Bottom navigation: Chats, Groups, Channels, Calls, Settings
- Hilt dependency injection (`ChatXApp`, `@AndroidEntryPoint`, `@HiltViewModel`)
- Base ViewModel (`BaseViewModel`) এবং প্রথম ViewModel (`ChatsViewModel`)
- Chats tab সফলভাবে কাজ করছে

### 🟡 চলমান (কোড লেখা হয়েছে, পরীক্ষা বাকি)

**Phase 2: Authentication ও Profiles**
- Supabase project তৈরি ও Kotlin client যোগ
- GitHub Secrets দিয়ে build-time configuration
- Email + password দিয়ে sign up, email OTP verification, login, logout
- Forgot password (OTP দিয়ে reset)
- Session অনুযায়ী routing (login থাকলে main app, না থাকলে auth flow)
- Custom SMTP: Brevo (এই মুহূর্তে Brevo সার্ভিসে সমস্যা থাকায় পরীক্ষা স্থগিত)
- INTERNET permission যোগ করা হয়েছে, তবে সফল sign up এখনো নিশ্চিত হয়নি

### ⬜ বাকি রয়েছে

**Phase 2 (বাকি অংশ)**
- User profile (display name, avatar, bio)
- Unique `@username` ও username validation
- User search by username
- Row Level Security (RLS) policy ও database schema (`profiles`, `usernames`)

**Phase 3: Personal Messaging**
- Conversation management, realtime messaging
- Local Room database, message history
- Message actions (reply, edit, delete, forward, reactions)
- Delivery ও read receipts

**Phase 4: Media Sharing**
- Cloudinary integration, image ও video upload
- Document sharing, voice messages

**Phase 5: Groups** ও **Phase 6: Channels**

**Phase 7: Status ও Privacy**
- 24-hour status, privacy controls, blocking ও reporting, two-step verification

**Phase 8: Encryption ও Message Lifecycle**
- End-to-End Encryption (E2EE), device identity, key management
- Delivery acknowledgment ও server-side payload deletion

**Phase 9: Calling ও SIP**
- WebRTC signaling, STUN/TURN, voice/video call
- PJSIP integration, SIP account management

**Phase 10: Testing ও Release**
- Unit ও integration test, security test, release signing, Play Store preparation

---

## প্রযুক্তি স্ট্যাক

| বিষয় | ব্যবহৃত প্রযুক্তি |
|---|---|
| Language | Kotlin 2.0.21 |
| UI | Jetpack Compose (BOM 2024.09.00), Material 3 |
| Architecture | MVVM, Repository pattern |
| Navigation | Navigation Compose 2.8.2 |
| Dependency Injection | Hilt 2.52 (KSP দিয়ে) |
| Backend | Supabase Kotlin SDK 3.0.3 (Auth, Postgrest) |
| Network engine | Ktor 3.0.1 (Android) |
| Build | AGP 8.5.2, Gradle 8.9, JDK 17, compileSdk 35, minSdk 24 |
| CI | GitHub Actions (debug APK build) |

---

## প্রজেক্ট কাঠামো

```
app/src/main/java/com/chatx/app/
├── ChatXApp.kt                 # Hilt Application class
├── MainActivity.kt             # Entry point, ChatXRoot দেখায়
├── data/
│   └── auth/AuthRepository.kt  # Supabase Auth-এর একমাত্র প্রবেশপথ
├── di/
│   └── SupabaseModule.kt       # SupabaseClient provider
├── navigation/
│   ├── ChatXRoot.kt            # Session অনুযায়ী auth বা main flow বাছাই
│   ├── AuthNavHost.kt          # Login, sign up, OTP, forgot password
│   ├── ChatXNavHost.kt         # Bottom navigation (main app)
│   ├── BottomNavItem.kt        # Bottom nav tab-এর সংজ্ঞা
│   └── SessionViewModel.kt
└── ui/
    ├── base/BaseViewModel.kt
    ├── components/             # EmptyState, AuthScaffold, AuthTextField, AuthButton, validation
    ├── screens/
    │   ├── auth/               # Login, SignUp, Otp, ForgotPassword, NewPassword, AuthViewModel
    │   ├── chats/, groups/, channels/, calls/, settings/
    └── theme/                  # Color, Shape, Type, Theme
```

---

## Setup

### ১. Supabase

1. [supabase.com](https://supabase.com)-এ একটি project তৈরি করুন (region: Southeast Asia / Singapore)।
2. **Authentication → Sign In / Providers → Email**: Email provider চালু রাখুন এবং **Confirm email** চালু রাখুন।
3. **Authentication → Email Templates**:
   - **Confirm signup** ও **Reset password** template-এ `{{ .ConfirmationURL }}` সরিয়ে `{{ .Token }}` ব্যবহার করুন।
4. (ঐচ্ছিক) **Authentication → Emails → SMTP Settings**: Custom SMTP যোগ করুন। Free plan-এ built-in email-এর সীমা কম।

### ২. Configuration

Supabase-এর **Project URL** ও **anon public key** দিয়ে configure করতে হবে। উদাহরণ `.env.example`-এ আছে।

- **CI (GitHub Actions):** Repository → Settings → Secrets and variables → Actions-এ `SUPABASE_URL` ও `SUPABASE_ANON_KEY` যোগ করুন।
- **Local build:** `.env.example`-কে `.env` নামে কপি করে মান বসান, তারপর terminal-এ export করুন:

```bash
export SUPABASE_URL="https://your-project-ref.supabase.co"
export SUPABASE_ANON_KEY="your-anon-public-key"
./gradlew assembleDebug
```

> `.env` ফাইল নিজে থেকে Gradle পড়ে না। উপরের মতো environment variable হিসেবে সেট করতে হয়। `.env` ফাইল git-ignored।

### ৩. Build

- GitHub-এ `main` branch-এ push করলে **Actions** tab-এ `Android Debug Build` workflow চলবে।
- সফল হলে `chatx-debug-apk` artifact download করে ফোনে install করুন।

---

## নিরাপত্তা নীতি

- **Anon key** APK-তে থাকে। এটি public key হিসেবে ডিজাইন করা, এবং আসল সুরক্ষা আসবে Row Level Security (RLS) থেকে।
- **`service_role` key** কখনো app, repository, chat বা কোনো log-এ যাবে না। এটি শুধু trusted server-side কোডে ব্যবহার হবে।
- Keystore, `.env`, SMTP password ও অন্য সব secret git-এ commit করা যাবে না।
- Message payload, plaintext ও private key server log বা analytics-এ যাবে না।

---

## পরবর্তী ধাপ

1. Sign up → OTP → login → logout → forgot password পুরো flow পরীক্ষা করে নিশ্চিত করা।
2. Offline অবস্থার জন্য "No connection / Retry" screen।
3. Profile ও unique username (Phase 2 শেষ করা)।
4. Supabase database schema ও RLS policy লেখা।
