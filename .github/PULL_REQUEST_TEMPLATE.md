## Summary

<!-- Briefly describe what this PR changes and why. -->

## Changes
- 

## Checklist
- [ ] Tested on Android TV / emulator with D-pad remote navigation (no focus traps, no left/right clipping)
- [ ] If `engine/` changed: ran `blood check`, `blood lint`, `blood test --engine vm`, and rebuilt `launcher_engine.wasm` with `-mno-simd128` (`BLOOD_CPU=generic`)
- [ ] Verified `cd app && gradle assembleDebug --no-daemon` builds cleanly
- [ ] If data providers changed: updated **System → Data Sources & Transparency** and `README.md` / `AGENTS.md`
- [ ] No API keys, keystores, OAuth secrets, or personal data included in the diff
