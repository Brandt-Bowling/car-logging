# Firebase App Distribution Guide

This document outlines how to distribute new test builds of **Car Logger** to Firebase App Distribution for internal testing.

## App Configuration
- **Firebase Project ID**: `car-logger-track`
- **Release Android App ID** (`com.example.car_logger`): `1:28790911573:android:0e08bfb1f94d5b29b6dadc`
- **Beta Android App ID** (`com.example.car_logger.debug`): `1:28790911573:android:e14380627cd278ebb6dadc`

Both apps can be installed **side-by-side** on the same device via Firebase App Tester (`Garage Journal` and `Garage Journal (Beta)`).

---

## 🚀 Quick Local Distribution (Recommended)

You can push a build in seconds directly from your terminal using the helper script in `scripts/distribute.sh`.

### Prerequisites
1. **Firebase CLI**: Make sure `firebase-tools` is installed on your system.
   ```bash
   npm install -g firebase-tools
   ```
2. **Log In**: Ensure you are authenticated with Firebase.
   ```bash
   firebase login
   ```

### Command Usage

#### 1. Standard Release (Builds Release APK + Deploys with latest Git commit message)
```bash
./scripts/distribute.sh
```

#### 2. Beta Release (Builds `com.example.car_logger.debug` Beta APK + Deploys side-by-side)
```bash
./scripts/distribute.sh --beta
./scripts/distribute.sh --beta "Testing new charging insights"
```

#### 3. Custom Release Notes
```bash
./scripts/distribute.sh "Added tire pressure tracking module and bug fixes"
# OR using the --notes flag:
./scripts/distribute.sh --notes "Fix braking calculation issue"
```

#### 4. Specify Tester Emails or Tester Groups
```bash
./scripts/distribute.sh --testers "tester1@example.com,tester2@example.com"
./scripts/distribute.sh --groups "qa-team,beta-testers"
```

#### 5. Fast Upload (Skip Rebuilding APK)
If you already built the APK (`./gradlew assembleRelease` or `./gradlew assembleDebug`), you can skip the compilation step:
```bash
./scripts/distribute.sh --skip-build "Quick re-upload"
./scripts/distribute.sh --beta --skip-build "Quick beta re-upload"
```

---

## 🤖 GitHub Actions CI/CD Deployment

### Production Release Workflow
Configured at `.github/workflows/firebase_app_distribution.yml`:

1. Every push to the `main` branch automatically triggers unit tests and an Android release build (`./gradlew testDebugUnitTest assembleRelease`) and uploads it to Firebase App Distribution.
2. The release build number (`versionCode`) strictly increments by 1 on every workflow run using `github.run_number` with an offset (`BUILD_OFFSET=86`) to maintain sequential numbering from existing releases.
3. You can also manually trigger builds from the **Actions** tab in GitHub using the **Run workflow** button (which lets you input custom release notes).

### Beta Pre-Merge Workflow
Configured at `.github/workflows/firebase_beta_distribution.yml`:

1. **Manual trigger (`workflow_dispatch`)**: Run from the **Actions** tab (pick any branch) or via `gh workflow run firebase_beta_distribution.yml --ref <branch>`.
2. **PR label trigger (`deploy-beta`)**: Adding the `deploy-beta` label to a pull request automatically builds `./gradlew testDebugUnitTest assembleDebug` and uploads `app-debug.apk` to the Beta Firebase App (`1:28790911573:android:e14380627cd278ebb6dadc`) on label, reopen, or new commits while the label is present.
3. Beta builds use the beta workflow's own `github.run_number`, so they never affect the production release `versionCode` sequence.

### Setup Required on GitHub Repository:
1. Generate a Service Account JSON key in [Google Cloud Console / Firebase Console](https://console.firebase.google.com/project/car-logger-track/settings/serviceaccounts/adminsdk) with **Firebase App Distribution Admin** permissions.
2. Add the JSON key content to your GitHub repository secret named `FIREBASE_SERVICE_ACCOUNT` under **Settings > Secrets and variables > Actions**.
3. Keep the `GOOGLE_SERVICES_JSON` GitHub Actions secret synced (base64-encoded) with `app/google-services.json` so CI uses the registered `.debug` app entry (`1:28790911573:android:e14380627cd278ebb6dadc`).
