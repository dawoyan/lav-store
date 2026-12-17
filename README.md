# Lav Store

Lav Store is an Android catalog application under development. This initial implementation supports configuring an HTTPS `raw.githubusercontent.com` catalog URL, loading and caching its enabled entries, conditional refresh with ETag, search, opening a listing's GitHub repository, and viewing public GitHub release history and APK asset download counts. See `catalog/apps.example.json` for the current preliminary format. The example is not loaded automatically.

Open this folder in Android Studio or run `./gradlew :app:assembleDebug` with Android SDK 36 installed. In the app, choose Profile → Configure catalog and enter the raw URL of your public JSON file.

This project is incomplete and is not a production app store. Downloads, installation, private authentication, update checks, administration, feedback, SDK, release automation, localization, and the other features in the requested plan are not yet implemented. Do not use it to distribute applications until those features and security checks are implemented and tested. No GitHub repository or release destination is configured.
