# Move Alarm

## Working agreements

- Always use Conventional Commits. Write an imperative summary with an optional scope, e.g. `fix(camera): restore zoom per exercise` or `feat(alarm): skip one occurrence`. Use the same style for PR titles and squash commits.
- Keep changes focused. Preserve existing alarms, settings, audio grants and in-place updates. Check migration from the previous version when changing storage.
- Keep the README short. Update the Moat guides, demo, screenshots and Open Graph preview when their content changes. Use the existing Oddship and Doordarshan visual language, modern Indian settings and accurate exercise poses.

## Product decisions

- Movement is central. Completing the challenge is the normal dismissal path. Keep **Alarm help** accessible even without camera access. Emergency stop requires a five-second hold and release or typing STOP. Never add a one-tap dismissal to a ringing alarm.
- The seven-minute routine is optional, after successful dismissal. Silence the alarm first. Keep practice quiet, test alarms separate and queued alarms ahead of the routine.
- Design for sleepy users at a distance. Use large text, minimal Material controls, a full-screen preview and a toggleable pose overlay. Offer guided setup when the alarm list is empty and keep manual entry available.
- Real rooms have limited space. Show actual lens capabilities on screen. Remember lens and zoom by exercise, support front and side push-ups and avoid claiming 0.5× on unsupported cameras. Check live framing against the detector crop.
- Preserve multiple alarms, weekday selection, name and description on the ringing screen, vibration, built-in audio, phone default and custom files. Keep a fallback tone for unavailable files.
- Keep camera frames on device and discard them after analysis. Scheduling, ringing and emergency dismissal must work offline without generative AI. Keep personal labels and audio URIs out of Direct Boot storage.

## Verification and releases

- Use JDK 17 and Android SDK 35. Run `sh scripts/test-timing.sh` and `./gradlew :app:lintDebug :app:assembleDebug`. Check GitHub Actions for the latest commit. A successful build alone cannot validate a lock-screen or camera interaction.
- For alarm changes, check a locked 30-second test, muted volume, denied permissions, simultaneous alarms, skip and undo, reboot before first unlock, time-zone changes, timeout and emergency stop. For movement changes, check low light, both lenses, rotation or recreation, and the transition into and out of the routine.
- For site changes, follow `.github/workflows/pages.yml`. Check the rendered mobile guide, real demo assets, share card and download links. The release-link script resolves published APKs. Verify Pages deployment separately from the docs build.
- Follow `docs/RELEASE.md` for requested releases. Match version name and tag, increase the version code and preserve signing identity, certificate verification and SHA-256 checksums. Release branches and tags trigger publishing.

## On-device features and history

- Check Gemini Nano availability at runtime. Keep prompts optional and local, with no automatic model downloads. Validate generated values against supported exercises and limits. Require review before saving alarms or starting a suggested routine.
- Count real challenge completions and finished routines by local date. Exclude practice, tests, emergency stops and skipped movement intervals. Keep daily counts in credential-protected storage.
- Label sample calendar data and simulated model availability in screenshots. A menu screenshot does not verify model inference.
- Camera coach sessions are practice only. Voice is opt-in, remembered across alarms, practice, Mirror Match and routines, and requires an offline voice. Mirror match validates a six-step sequence from five pose IDs and resets a hold on tracking loss. Keep pose decisions local and independent of model output.
