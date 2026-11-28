# Streamlined Language & About, Silent Update Source & Donate Polish

This update connects To Watch's update checker invisibly to your repository, removes the **App**, **Privacy**, and visible repository configuration rows from **Language & About**, and adds the requested visual polish, quick-dial Nagad shortcut, and updated signed APKs.

---

## User Review & Critical Decisions

> [!IMPORTANT] All key product and UX decisions from your feedback have been locked in below and will be executed once you click **Proceed**.

- **Hidden Repository Source**: `shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-` is bound internally inside the update service and never shown in cards, dialogs, or error messages.
- **Removed Sections**: The **App** card, **Privacy** card, and **GitHub release source** row (plus its edit dialog) are completely removed from **Language & About**.
- **Empty Release Tag Handling (404)**: If no GitHub release tag is published yet, **Check for updates** cleanly reports **You're up to date** without errors or repository hints.
- **Confirmed Improvements**: Silent auto-check on opening **Language & About**, richer release notes dialog when an update is available, cleaner icon badges and spacing across Donate cards, a **Dial `*167#`** Nagad shortcut button, and a subtle centered version footer at the bottom of the page.
- **Persistent Signing & APK Refresh**: Both Debug and Release APKs will be bumped to `v1.5 (Build 6)` and signed with the same persistent upload key so updates install smoothly over `v1.4`.

---

## 1. Overview & Core Concept

- **What It Does**: Transforms **Settings → Language & About** into a focused three-part page (**Language & Region**, **Updates**, and **Donate & Support**) backed by an invisible, pre-configured release feed and a refined Nagad + multi-gateway donation showcase.
- **Target Audience**: Everyday To Watch users checking for newer builds or supporting development, with zero developer jargon or technical clutter exposed in the UI.
- **Key Value**: Cleaner visual hierarchy inspired by modern Material 3 cards, zero exposed repository links, instant background update status, and one-tap **Copy** or **Dial `*167#`** support via Nagad.

---

## 2. User Experience & Visual Design

- **Key User Flows**:
  1. **Silent Update Status & Manual Refresh**: Entering **Language & About** automatically triggers a quiet background check against the internal release feed if no check has run yet in the session. The **Updates** card displays **Installed version** (`1.5 (Build 6)`), **Latest version** (`Up to date` or highlighted `vX.Y available`), a full-width pill **Check for updates** button, and the verification caption—matching the clean layout in your reference screenshot.
  2. **Rich Release Notes Dialog**: Tapping **Check for updates** refreshes the status and opens a clean Material 3 dialog. When up to date (or when no release tag is published yet), it displays **You're up to date**. When a newer release exists, it displays the version badge, formatted release highlights card, and a **Download APK** button that opens the release asset directly in the browser.
  3. **Nagad Spotlight & Upcoming Gateways**: The **Donate & Support** section leads with an accented **Nagad (Bangladesh)** card featuring the `Active` pill, monospace number (`01967154779`), pill **Copy** button with animated checkmark confirmation, a **Dial `*167#`** USSD quick-launch button (`ACTION_DIAL`, requiring zero phone permissions), and the 3-step **Send Money** guide. Below it sit two cleanly spaced grouped cards for **Bangladesh Mobile Wallets** (`bKash`, `Rocket`, `Upay & Others`) and **International Gateways** (`PayPal`, `Stripe`, `Binance Pay`, `UPI & More`), each with tinted circular/rounded icon badges and crisp `Future Coming` chips.
  4. **Subtle Version Footer**: After removing the heavy **App** and **Privacy** cards, a quiet, centered monospace caption (`To Watch • v1.5 (Build 6)`) anchors the bottom of the scroll list above the navigation inset.
- **Visual Identity & Theme**:
  - *Aesthetic Direction*: Calm, glass-tinted Material 3 Expressive with generous breathing room and zero technical boilerplate.
  - *Color Palette & Mood*: Inherits To Watch's dynamic/plum M3 tokens (`surfaceContainer`, `surfaceContainerHigh`, `primaryContainer`, `primary`) with subtle `1.dp` translucent borders on the active Nagad card and neutral `outlineVariant` borders elsewhere.
  - *Typography & Hierarchy*: Clear `headlineSmall` section headers (`Language & Region`, `Updates`, `Donate & Support`), `bodyMedium` descriptive subtitles, and `JetBrains Mono` strictly reserved for version numbers and the `01967154779` wallet number.
- **Interactive Feedback & Motion**:
  - Crisp 120Hz spring press scale (`applePressScale`) and subtle haptic ticks on language, update, copy, and `*167#` dial actions; smooth `AnimatedContent` crossfades on the `Latest version` status text; respects **Reduced Motion** preferences.

---

## 3. Key Product Decisions & Trade-Offs

- **Internal Hardcoded Repository Binding**:
  - *Chosen Approach*: Store `shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-` as an internal constant inside the update checker and remove the repository picker UI, preference field exposure, and GitHub-mentioning strings.
  - *Why*: Guarantees the repository URL is never visible to end users while keeping one-tap APK update checks working seamlessly.
  - *Alternatives Considered*: Keeping an editable hidden/developer toggle — rejected because any visible entry point conflicts with keeping the repository hidden from the app UI.
- **404 Mapped to Clean Up-to-Date State**:
  - *Chosen Approach*: Treat an HTTP `404` (repository exists without a published release tag yet) as `UpToDate` without surfacing repository paths or error alerts.
  - *Why*: Prevents confusing error popups before your first tagged GitHub Release is published.
- **Zero-Permission `*167#` Dial Shortcut**:
  - *Chosen Approach*: Use Android's `Intent.ACTION_DIAL` with `tel:*167%23` to pre-fill the system dialer rather than placing a direct call.
  - *Why*: Opens the Nagad USSD code instantly while remaining 100% compliant with Google Play permissions (requires no `CALL_PHONE` permission).

---

## 4. Technical Architecture & Data Strategy *(Technical Reference)*

- **Architecture & Component Diagram**:

```text
┌───────────────────────────────────────────────────────────────────────────┐
│                      Settings Screen (Language & About)                   │
│                                                                           │
│  ┌──────────────────────┐  ┌──────────────────────┐  ┌─────────────────┐  │
│  │  Language & Region   │  │     Updates Card     │  │ Donate & Support│  │
│  │  • App Language      │  │  • Installed / Latest│  │ • Nagad Active  │  │
│  └──────────┬───────────┘  │  • Check for updates │  │   Copy + *167#  │  │
│             │              │    (No Repo Row)     │  │ • BD & Intl     │  │
│             │              └──────────┬───────────┘  │   Coming Soon   │  │
│             │                         │              └─────────────────┘  │
│             │                         ▼              ┌─────────────────┐  │
│             │              ┌──────────────────────┐  │ Subtle Version  │  │
│             │              │  Rich Update Dialog  │  │ Footer Caption  │  │
│             │              │  (Notes + APK Link)  │  └─────────────────┘  │
└─────────────┼─────────────────────────┼───────────────────────────────────┘
              │                         │
              ▼                         ▼
┌───────────────────────────────────────────────────────────────────────────┐
│                            ToWatchViewModel                               │
│  • Silent auto-check on screen entry (when Idle) + manual refresh         │
│  • Holds AppUpdateState (Idle / Checking / UpToDate / UpdateAvailable)    │
└───────────────────────────────────────┬───────────────────────────────────┘
                                        │
                                        ▼
┌───────────────────────────────────────────────────────────────────────────┐
│                      Internal Update Checker Service                      │
│  • Fixed internal target: shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-
│  • Parses GitHub Release tag, release notes, and .apk asset URL           │
│  • Maps HTTP 404 (no published tag) -> UpToDate cleanly                   │
└───────────────────────────────────────────────────────────────────────────┘
```

- **State & Interaction Mapping**:
  - Entering **Language & About** triggers a one-shot silent check in `ToWatchViewModel` if `updateState` is `Idle`, updating the **Latest version** label silently without opening a modal.
  - Tapping **Check for updates** invokes a fresh check and opens the result modal once complete (`UpToDate` or `UpdateAvailable` with release notes and **Download APK**, or friendly offline error if network is unavailable—never mentioning GitHub or the repository URL).
  - Tapping **Copy** copies `01967154779` to clipboard with haptic confirmation; tapping **Dial `*167#`** launches `ACTION_DIAL` (`tel:*167%23`) with a safe toast fallback if no dialer app is present.
  - Automated Robolectric UI and unit tests will verify that the **App**, **Privacy**, and repository source rows are absent, **You're up to date** handles 404 cleanly, and the updated Nagad/Donate layout and version footer render properly before rebuilding signed Debug and Release APKs (`v1.5`, Build `6`).
