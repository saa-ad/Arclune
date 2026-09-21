# ARCLUNE RELEASE CHECK

Use for release validation.

./gradlew testDebugUnitTest
./gradlew assembleDebug
./gradlew assembleRelease
./gradlew bundleRelease
git diff --check

Verify versionCode/versionName, applicationId, permissions, signing configuration, APK/AAB outputs, and git cleanliness.
Never commit signing keys or credentials.
