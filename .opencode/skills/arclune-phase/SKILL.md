# ARCLUNE PHASE WORKFLOW

Use this skill for implementation phases and slices.

1. Inspect git status and recent history.
2. Read AGENTS.md and the relevant design contract.
3. Identify the exact scope and exclusions.
4. Trace existing architecture before editing.
5. Implement the smallest correct change.
6. Add/update focused tests.
7. Run focused tests.
8. Run ./gradlew testDebugUnitTest.
9. Run ./gradlew assembleDebug.
10. Run git diff --check.
11. Inspect the complete diff.
12. Report files changed, tests, build result, runtime status, and remaining observations.
13. Commit only when explicitly requested or when the task contract requires it.
