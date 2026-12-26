# BHSHAI Connect for Android and iPhone · 3.6.2

BHSHAI Connect combines multilingual AI chat, text and voice translation, document questions and direct messaging with optional automatic translation and one-to-one voice calls. Each app connects to Supabase for verified accounts, history, friends and live search.

[Open on iPhone or web](https://sushantmishra2002.github.io/BHASHAI/) · [Download the Android APK](https://vnbewutmzvillddbehyf.supabase.co/functions/v1/download/BHSHAI-Connect.apk?v=3.6.2) · [Build instructions](#build-and-verify) · [Public download service](cloud/DOWNLOAD.md)

<p>
  <img src="cloud/checks/screens/home-360.webp" width="23%" alt="Home and quick actions">
  <img src="cloud/checks/screens/09b-find.png" width="23%" alt="Friends and search">
  <img src="cloud/checks/screens/voice-360.webp" width="23%" alt="Voice translation">
  <img src="cloud/checks/screens/home-dark.webp" width="23%" alt="Home in dark mode">
</p>

## Getting around

- **Home** has shortcuts to Messages, Add friends, Voice and History. Tap the bell for notifications or your avatar for Profile.
- **AI Chat** opens your assistant. Tap the heading on Android to change the answer language and chat options.
- **Translate** has Text and Voice modes. On Android, expand Voice settings for playback speed, speech recognition and two-person conversation.
- **Friends** groups messages, followers and following. Tap Add friends to search. Direct conversations use the full screen. On Android, the three-dot menu contains additional actions such as blocking.
- **Profile** groups account actions and settings. On Android, use Language, appearance & voice to choose the theme. The web app follows the device theme.

## iPhone and web

Open [BHSHAI Connect](https://sushantmishra2002.github.io/BHASHAI/) in Safari, tap Share, choose Add to Home Screen and select Add. Enable Open as Web App if offered. Launch the icon, then sign in with your existing username or email. You can also register with email verification. A browser and its Home Screen app may require separate sign-ins.

The web client provides AI chat, text and voice translation, photos and text-based documents, shared history, profile editing, friends, direct messages and foreground calls. Give the microphone permission only when recording or placing or answering a call. Keep the app open during a call. See below for optional background alerts. Web recordings are limited to 12 seconds. PDFs require selectable text and are limited to 30 pages. Scanned pages can be attached separately as photos. On-device models and Android background call services are Android features.

Web access uses a saved browser session on this GitHub Pages origin. Sign out on shared devices. The service worker caches only the public interface. Online features need internet. The app passes AI prompts, selected attachments and voice clips through Supabase to free Kilo models. Web search uses the same protected search route as Android. PDF.js and fflate load on demand from jsDelivr with integrity checks. No API key goes in the web client.

## Notifications

Tap the bell on Home to view up to 100 recent messages, missed calls and new follower events. The badge counts unread events. Tap an event to open a conversation or the follower list. Opening a conversation marks its existing message alerts read. Mark all as read acknowledges only events through the newest one shown. Notifications sync by account and do not contain a copy of the message body.

An unanswered call becomes missed when the caller hangs up or the 45-second invitation expires and the next call or notification check runs. Answering or explicitly declining a call prevents a missed-call alert. The inbox works when you return after being offline. Background alerts are optional for incoming calls. Messages, missed calls and new followers still appear in the in-app inbox.

### Enable incoming calls while closed

- **Android** — Open Home → bell → Incoming call alerts and allow notifications. A persistent call availability notification shows that the listener is running. The app can be swiped away. Tap an incoming notification to open the app, then Answer. Use the same switch or the status notification to turn alerts off. The listener uses battery and mobile data. Force stop, a reboot, restricted background activity, Doze or a lost connection can interrupt it. Reopen the app to restart the listener. Check Android notification settings for the Incoming voice calls channel if silent.
- **iPhone** — Open the installed Home Screen app on a device with Web Push support. Tap Home → bell → Enable incoming call alerts and allow notifications. Tap a notification to open the app and check the current call. An alert can remain after the caller hangs up. Safari tabs alone may lack Web Push.
- **Privacy** — The Android service uses a per-session Supabase Realtime topic and receives an empty wake event. The signed-in API checks for a live invitation before showing the caller. The web app stores a browser push endpoint per session in the private database and sends an empty, short-lived Web Push request. Signing keys are generated on the server. Signing out revokes the subscription record with the session. A call alert never starts the microphone.

## Repository guide

| Directory | Contents |
| --- | --- |
| [web](web) | Installable web app published from the root of the gh-pages branch |
| [android](android) | Kotlin and Java app, resources, Gradle wrapper and tests |
| [cloud/supabase](cloud/supabase) | PostgreSQL migrations, API and read-only APK download function |
| [cloud/tests](cloud/tests) | Database, account, messaging, search and service checks |
| [cloud/checks](cloud/checks) | Test reports, rendered screens and release verification |

Use the existing hosted app for normal use. For an independent deployment, create a separate Supabase project, apply the migrations in timestamp order, each in a transaction, configure the two provider secrets below, deploy the functions and change `bhshaiProject` in [android/gradle.properties](android/gradle.properties) before building. The public project reference is part of the client. Keep private keys, local Android configuration, account data and generated binaries outside source control.

For a web deployment, publish only the contents of `web/` at a secure origin. Set the API base, Realtime host and content security policy in `app.js`, `relay.js` and `index.html`, and allow that specific origin in `cloud/supabase/functions/bhshai/browser.js`. Bump the cache name in `sw.js` when changing the shell. Keep the origin restricted to trusted apps because browser storage is shared by origin.

## Install and sign in on Android

Download BHSHAI-Connect.apk completely (60,314,470 bytes). Android 9 or later on a 64-bit ARM phone is required. Check the size and the SHA-256 hash in cloud/checks before installing. Keep Play Protect enabled. The app called BHSHAI Connect uses package app.bhshai.connect and version code 18. This is a signed debug test build. This build uses the same signing certificate as BHSHAI Connect 3.2.0, 3.3.0, 3.3.1, 3.4.0, 3.4.1, 3.5.0, 3.6.0 and 3.6.1. Install the update on both phones for voice calls. The older BHSHAI package remains separate. Tap Open after installation and use the Connect icon thereafter.

Keep the old installation until you check your data. If you signed up on the 3.1 Supabase service, tap Log in with those credentials. You will need to sign in once on the new installation. Accounts on older servers and phone-only data do not move automatically. Export phone history before you remove an older installation.

The app sends registration, password recovery, login, profile, saved activity, follow and message requests to the [Supabase backend](https://vnbewutmzvillddbehyf.supabase.co/functions/v1/bhshai/v1/health) in Mumbai. No local server is required. An older installed version will continue using its previous service until you update it. The previous Friends database had no registered accounts when checked during migration. The earlier private study library remains separate.

1. New users should tap Sign up. Request a new six-digit code with your email address and enter the code in the app that requested it. An earlier test email cannot finish signup. The code expires in ten minutes. Each code allows five attempts and there is a one-minute cooldown between requests. Once verified, choose a unique username and password within the next ten minutes.
2. When you reopen the app, it restores your session without a fingerprint prompt. Go to Profile → Switch account to return to Log in and Sign up. Sign out on shared phones. Screenshots are enabled, so hide passwords, personal information and verification codes before sharing. Use Forgot password to recover access through your verified email.
3. If you have an older account export, open Profile → Privacy and security → Import phone history with private mode off. This copies supported saved activity, including saved document text, to your account. It skips duplicate request IDs. Keep your original files private.

## Find people and chat

1. Share your username privately with a friend. Tap Add friends on Home or go to Friends → Add friends and type the first two or more characters of their username. Tap Follow. Signed-in people can see your username and profile photo before following you. Email and profile details stay private. Change or remove your photo in Profile. Blocked accounts cannot request your photo. A new version identifier on each change lets clients refresh the image in an open conversation.
2. Open Profile → Followers or Following to see your lists. A person who follows you can receive your first message. They can reply once you send it. To let either person start, open Followers and tap Follow back. Tap Message beside the username.
3. Open Friends → Messages for conversations and unread counts. While connected, open chats check for new messages about 1.4 seconds after each response. The inbox checks about every 5.5 seconds. Network latency adds to these times. Message alerts appear in the app.
4. You can unfollow, remove a follower or block someone. Blocking removes both follows and hides the thread. Unblocking does not restore follows. Messages are stored on the server without end-to-end encryption. Private mode only applies to study activity. Account deletion removes messages for both participants.

## Read messages in your language

Open Friends or any conversation and tap **Read messages in**. Search the 39 language and script choices by name or language code. Select a language or tap **Original messages** to turn translation off. The setting is saved for this account on this device. It applies to incoming message bubbles and inbox previews. Your friend can choose a different language independently.

With translation on, reopen **Read messages in** inside a conversation and tap **Friend writes in** to correct auto-detection for that person. Choose **Auto-detect** again if they switch languages. For messages written in Bodo or Kashmiri, set the source explicitly.

Opting in sends incoming text to Google Translate. Choosing Bodo or Kashmiri as the source or destination also enables Wikimedia MinT for those translations, with English as an intermediate language. If you used one of these choices in a previous build, select it again to enable MinT. The phone converts Manipuri to Bengali script and Kashmiri and Sindhi to Devanagari locally when selected. These script conversions are approximate, especially where short vowels are omitted.

The original stays in the conversation. Tap **Show original** or **Show translation** to switch views. Your own messages stay in the language you typed. If a translation fails, the original is still readable and you can retry. Translation quality and availability vary by language. Turning off online tools pauses translation.

<p><img src="cloud/checks/screens/09c-translated.png" width="28%" alt="A translated Hindi message in a conversation"><img src="cloud/checks/screens/09d-original.png" width="28%" alt="The original Japanese message in the same conversation"></p>

## Voice calls

Opening BHSHAI shows the new launch artwork for five seconds. Incoming call notifications bypass the launch screen. Android stops its ring tone before opening the microphone, waits for the permission result and a resumed activity, and accepts each invitation once. Audio device setup runs off the UI thread. If the system refuses the microphone service, keep the app open during the call.

1. Both people should update BHSHAI Connect and follow each other. Enable incoming call alerts on each phone if you want calls while the app is closed. The app checks for invitations on every signed-in screen while visible.
2. Open a conversation, tap the phone icon beside the friend's name, then grant microphone access. The other person can answer or decline. An invitation expires after 45 seconds.
3. Once connected, use Mute or End call. Android also offers Speaker and a microphone foreground service for ongoing calls. An answered invitation is remembered on the device, so reopening BHSHAI skips that same invitation. Removing a follow, blocking or signing out removes the server call. The peer disconnects on its next check.
4. Android uses AudioRecord and AudioTrack without an embedded browser. Audio capture starts after acceptance. Calls involving Android use Supabase Realtime Broadcast, which also provides a fallback when two updated browsers cannot connect directly. Browser calls first try WebRTC with Google and Cloudflare STUN. Direct peers may learn each other’s network address. Voice conversations are not translated.
5. Relay packets carry 120 ms of 16 kHz mono speech using µ-law. The two accepted sessions receive a per-call key from the backend. AES-GCM protects packet contents. Each receiver checks direction and sequence before playback. The server knows the key, so this design requires trust in the backend. The app does not record calls or store audio packets in Postgres. Ending the call removes its session and key.
6. The relay uses the project's existing Realtime message and bandwidth quotas. Each side sends roughly 8.3 packets per second. Quota exhaustion or restricted WebSockets can interrupt calls. No paid fallback is enabled. For the best test, update both phones, then make a call in each direction.

### Check an update on two phones

Choose any two languages, such as Tamil and Nepali, then exchange messages in both directions. Change the reading language in an open chat and verify the translated message updates. Confirm the original message reappears when requested. Check both inboxes. Try calling before and after following back. While connected, speak in both directions, then test mute, speaker, backgrounding an active call and ending the call. Verify that a blocked user cannot reconnect.

## Hosting and verification mail

The [Supabase project](https://supabase.com/dashboard/project/vnbewutmzvillddbehyf) uses the Free plan. Supabase can pause it after a week of inactivity. Use the project dashboard to restore a paused project. The [pricing page](https://supabase.com/pricing) describes free limits. The app does not activate paid plans.

The hosted function uses the existing [DDS email gateway](https://email.droomdazlean.com/) for verification and password resets. DDS receives the destination address and code. Provider rate limits or outages may interrupt delivery. Manage the approved key under [Edge Function Secrets](https://supabase.com/dashboard/project/vnbewutmzvillddbehyf/functions/secrets) as DDS_API_KEY. Never include it in the Android app, source control, chat or logs. The health endpoint reports whether a secret is present. Inbox delivery requires a separate test.

### Live web search

TAVILY_API_KEY is stored in the same Supabase Secrets panel. The app calls POST /v1/web-search with an active session. The server checks the reported free allowance, then requests a basic search only when the account passes the free plan and usage checks. Keep pay-as-you-go and automatic upgrades off. The client falls back to Google News and Wikipedia if there are no results or Tavily is unavailable. Anonymous search is rejected. Never put provider keys in the APK.

## Backend source and tests

The cloud directory contains the deployed PostgreSQL migrations, both Edge Functions, and tests. All four migrations have already run on the production project. The database uses a private schema and row-level security. The app authenticates with its own server-issued session token. The edge gateway allows registration requests without a Supabase JWT. The function itself checks authorization on private requests. Keep SUPABASE_DB_URL server-side. The Android project uses the public project reference in android/gradle.properties.

From cloud, install the development dependency with `npm ci` and run `npm test`. The tests use an isolated PostgreSQL environment and simulated email. Run node tests/health.mjs vnbewutmzvillddbehyf to check the hosted deployment without sending an email. The checks directory includes Android test results, database test results, live checks and the APK signature and hash.

## Study tools


1. Open Chat, type a question and send. Read the online disclosure and tap Allow online if you agree. Change this in Profile → Privacy and security. Choosing Offline affects all three tools. Optional offline tools need compatible downloads.
2. Tap + inside Chat and choose the documents or photos together. The name appears in Chat automatically. Ask your question, then send. Tap the name to review or export text. Changing the selected files replaces the current set. Remove the attachment to ask a general question. Reattach photos or scans after reopening a saved chat.
3. Choose Translate for text. Leave From on Auto-detect, choose the target and tap Translate. The online path processes a normal paragraph in one request. It splits longer passages in order, with up to three requests in flight. Short results are cached in memory outside private mode.
4. Choose Voice for audio. Select a target, leave the source on Auto-detect, tap Start recording, grant microphone access and speak. Pause naturally or tap Stop. Check the transcript before relying on it. If online recognition is busy, switch off Online voice detection to use Android speech. Set a specific source language if your phone cannot auto-detect. Read-aloud requires an installed voice.

## Network and limits

- Ask “What is the date today?” or “What time is it in Japan?” directly in Chat. For supported calendar questions the app reads the phone clock, even offline. Set automatic date and time and the correct time zone on your phone. Current weather for a named city uses [Open-Meteo](https://open-meteo.com/) geocoding and current conditions when available. Check that the returned location matches your city.
- Online chat uses anonymous free models on Kilo Gateway with an OVHcloud fallback. The Android client sends recent turns and active attachments to the model. For time-sensitive questions it first searches for sources. You can also select Search. For questions with sources, it checks reference numbers before showing generated text. If the references are missing or invalid, it shows excerpts. Reference checks cannot guarantee the truth of a claim or that a source supports it. Open the source links to verify important facts. Web searches send the query to search providers. No local model is required in online mode.
- The client sends full extracted body text for supported text files, DOC, DOCX and unlocked PDFs. JPEG, PNG and WebP images are resized for vision. Scans and PDF pages with detected bitmap images are rendered for vision. Complex drawings, formatting, embedded Office objects, headers, handwriting and tiny print can be missed. Six files, 12 MiB combined, 30 pages, 80,000 characters and under 10 million encoded image characters are client limits. Providers can impose smaller context or image limits. Long output may require a narrower question.
- Translation uses Google's public web translation endpoint. This is an unofficial integration with no service guarantee. The Android client calls it directly over HTTPS. Voice sends up to one minute of in-memory WAV audio to a free speech-capable model through Kilo, then translates the transcript. Android speech uses the selected system service.
- Free services can change, reject requests, limit language support or become unavailable. No paid credentials or automatic paid fallback are configured. They can process or retain submissions. Use non-sensitive examples. Private mode skips activity saves, while online requests still leave the device. In hosted mode text attachments can sync as documents when selected.
- Kilo Gateway [anonymous access](https://kilo.ai/docs/gateway/authentication). For current behavior inspect Online.kt, Media.kt and Model.kt.

## Build and verify

Use JDK 21, Android platform 35 and Build Tools 35.0.0. Set JAVA_HOME and ANDROID_HOME. From the project root run

    chmod +x android/gradlew
    ./android/gradlew -p android :app:assembleDebug :app:testDebugUnitTest

On Windows use android\gradlew.bat -p android :app:assembleDebug :app:testDebugUnitTest. The Gradle wrapper downloads build dependencies. The APK appears under android/app/build/outputs/apk/debug. Robolectric uses API 35. Rendered screens appear under android/app/build/screens. No model-preparation command is needed. The source excludes caches and signing keys. Android requires a matching key for in-place updates.
