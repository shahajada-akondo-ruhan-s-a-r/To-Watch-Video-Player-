# Permanent 1,000-Year Release Signing & Release-Only APK Plan

Automatically generates one permanent 1,000-year (`365,000`-day) Release Keystore in the build environment using your chosen Secrets passwords, keeps all signing credentials isolated from compiled app code, and builds only the signed Release APK in the project root.

## User Review & Critical Decisions

> [!IMPORTANT]
> You do **not** need an existing keystore file. First enter only **`STORE_PASSWORD`** and **`KEY_PASSWORD`** (at least 6 characters each) in the AI Studio **Secrets** panel, then click **Proceed**. Once generated, you will paste the resulting **`RELEASE_KEYSTORE_BASE64`** value into Secrets so your keystore is permanently preserved across resets.

- **Variable 1 — `STORE_PASSWORD`**: Secret password (6+ characters) you choose to protect the keystore container.
- **Variable 2 — `KEY_PASSWORD`**: Secret password (6+ characters) you choose for the `upload` signing key (recommended: same password as `STORE_PASSWORD`).
- **Variable 3 — `RELEASE_KEYSTORE_BASE64`**: Base64-encoded text of the generated JKS keystore file (auto-generated after Step 1 so future snapshot resets restore the exact same signing key).
- **Release-Only Build**: Only the Release APK is built, signed, verified, and saved to the project root; no Debug APK build will be executed.

## 1. Overview & Core Concept

- **What It Does**: Eliminates manual keystore handling by generating one permanent RSA-2048 upload keystore (`365,000`-day validity) directly from your Secrets passwords, then signing and verifying the Release APK in place.
- **Target Audience / Persona**: App owner who needs reliable, one-time release signing setup without prior keystore files and seamless future app updates without signature mismatches.
- **Key Value**: One permanent identity for every future Release APK update, zero secrets exposed inside compiled binaries, and automatic snapshot recovery via `RELEASE_KEYSTORE_BASE64`.

## 2. User Experience & Step-by-Step Flow

1. **Enter Passwords in Secrets (Before Proceeding)**:
   - Open AI Studio **Secrets** and add `STORE_PASSWORD` and `KEY_PASSWORD` (both 6+ characters).
2. **Automatic Keystore Generation & Release Build (On Proceed)**:
   - Verify `STORE_PASSWORD` and `KEY_PASSWORD` are present in the environment.
   - Generate a single permanent RSA-2048 keystore (`upload` alias, `365,000`-day / ~1,000-year validity).
   - Build, minify, sign, and verify **only** the Release APK (no Debug APK).
   - Update the saved Release APK in the project root and build outputs directory.
3. **Save Keystore Backup Secret (Final Lock-In)**:
   - Copy the generated Base64 output into `RELEASE_KEYSTORE_BASE64` inside AI Studio **Secrets** (and optionally download the `.jks` file once for safekeeping).

## 3. Key Product Decisions & Trade-Offs

- **Decision 1 — `RELEASE_KEYSTORE_BASE64` (Base64 JKS) vs. File Path**
  - *Chosen Approach*: Store the encoded JKS binary text in `RELEASE_KEYSTORE_BASE64` inside AI Studio **Secrets** rather than relying on a local file path alone.
  - *Why*: Local ignored keystore files disappear on snapshot restores, whereas a Base64 Secret automatically recreates the identical `.jks` file before release signing.
  - *Alternatives Considered*: Keeping only a local path (fails whenever the workspace resets).
- **Decision 2 — Secret Isolation & Protected Signing Config**
  - *Chosen Approach*: Exclude all signing variables (`STORE_PASSWORD`, `KEY_PASSWORD`, `KEYSTORE_PATH`, `RELEASE_KEYSTORE_BASE64`) from `BuildConfig` while keeping existing Gradle signing definitions intact.
  - *Why*: Ensures credentials are never embedded into APK bytecode and preserves compatibility with AI Studio APK/AAB export.
  - *Alternatives Considered*: Reading credentials through app `BuildConfig` constants (exposes private signing passwords inside decompiled APKs).

## 4. Technical Architecture & Data Strategy *(Technical Reference)*

```
┌──────────────────────────────────────────────────────────┐
│ Step 1: User enters STORE_PASSWORD & KEY_PASSWORD        │
│         in AI Studio Secrets (no existing JKS needed)    │
└────────────────────────────┬─────────────────────────────┘
                             ▼
┌──────────────────────────────────────────────────────────┐
│ Step 2: Environment validates secrets (ignored from APK) │
│         Generates permanent 1,000-year upload JKS once   │
└────────────────────────────┬─────────────────────────────┘
                             ▼
┌──────────────────────────────────────────────────────────┐
│ Step 3: Release-only R8 build + v2/v3 signing + sync     │
│         Updates project root Release APK + apksigner OK  │
└────────────────────────────┬─────────────────────────────┘
                             ▼
┌──────────────────────────────────────────────────────────┐
│ Step 4: User saves generated RELEASE_KEYSTORE_BASE64     │
│         in Secrets -> future resets auto-restore JKS     │
└──────────────────────────────────────────────────────────┘
```

- **State & Safety Guarantees**:
  - Fails fast without creating throwaway keys if `STORE_PASSWORD` or `KEY_PASSWORD` is missing or shorter than 6 characters.
  - Never touches Debug APK tasks (`assembleDebug` is skipped completely).
  - Verifies the final root Release APK signature and certificate SHA-256 fingerprint using `apksigner`.
