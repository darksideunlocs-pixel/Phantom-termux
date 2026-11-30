# v0.2 validation

Run locally:

```bash
python3 scripts/validate_catalog.py
./gradlew testCoreDebugUnitTest testFullDebugUnitTest
./gradlew assembleCoreDebug assembleFullDebug
```

Device acceptance checklist:
- Install alongside official Termux without replacing it.
- Launch PHANTOM and confirm its private prefix is PHANTOM-specific.
- Run package update and install a harmless package.
- Confirm CORE has no assistant launcher entry.
- Confirm FULL voice recognition only proposes commands and requires a deliberate user action to copy/run.
- Lock/unlock the vault; test process death, invalid authentication, and recovery.
- Verify update manifest signature and reject modified APK/hash.
- Export/import user data and verify backup integrity.
- Confirm remote sessions require explicit pairing and per-action approval.

Do not mark the independent-install test passed until a real Android device test is recorded.
