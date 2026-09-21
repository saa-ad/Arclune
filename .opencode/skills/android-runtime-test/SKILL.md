# ANDROID RUNTIME TEST WORKFLOW

Use for bugs involving actual Android behavior.

1. Inspect git state first.
2. Build the current APK.
3. Verify ADB device availability.
4. Install the current APK rather than assuming an old build is installed.
5. Launch the application.
6. Exercise the exact failing feature on-device.
7. Capture logcat when behavior is incorrect.
8. Verify lifecycle/background behavior when relevant.
9. Repeat after the fix.
10. Do not call a runtime issue fixed from unit tests alone.
11. Report exactly what was physically verified and what remains unverified.
