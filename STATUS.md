> **Historical development log.** Checkpoints, pending tasks and artifact paths refer to the local builds described below. Files mentioned here may be absent from this checkout. See the [README](README.md) for usage instructions and notes on reconstructed dates.

# IMPLEMENTING | New app. Approval row inspected. Next verify core workflow.
Bootstrap exit 0. Embedded DynamoDB Local telemetry disabled. Verify conditional writes, contention, DST, expiry, ECS shape and replay.
Maven -Dfull=true verify exit 0 22.384s, 7 tests. 48 contenders, one confirmation. OSV 218 JARs 3 flagged. Testing locked online setup.
Correction 1 online-fde31/online.log exit 1 missing Ion range metadata. Pin tested Ion 1.12.3 with dependencyManagement.
Online setup .runtime/online-90f77/online.log exit 0 55.780s verified 696. probe.ps1 -Capture target exit 0 8.289s and 16.050s. Both screenshots showed available second offset. Repeat with second offset booked.
Second offset confirmed Ana, Bo queued. probe.ps1 -Capture target exit 0 21.927s and 31.421s. cache-test.ps1 rejected missing and modified artifacts. setup.bat offline exit 0. Both themes visually inspected. node ../../.tools-reverse/keyboard21.cjs exit 0 evidence/key.log. Next clean release.
 
## VERIFYING | independent audit pending
Fast 5 passed, 2 full-only tests skipped. Full 7 passed. Confirmed booking, waitlist and replay survived restart. ZIP contents checked. No independent audit.
Windows Lite via pwsh -NoProfile -File release.ps1 in .release/8a3c8d5/Test é. Live STATUS updated after packaging. See FAANG-REVIEW-DRAFT.md for limitations.
setup .\setup.bat offline exit=0 seconds=32.3672544
fast .\verify.bat fast exit=0 seconds=12.5611278
full .\verify.bat full exit=0 seconds=18.0434247
launcher powershell -NoProfile -ExecutionPolicy Bypass -File probe.ps1 -Capture target exit=0 seconds=22.3703404
Both ZIPs SHA-256 93FF0B0AEF52C6BF52467CF0BAFCE1F231720E010EAD18CC5F4430B30B6B07BF
Unchanged source manifest SHA-256 17C605B6CF4CD1E00C4E4D8330E5C4FA68BE322412D0113197B02F54ECE43C1E
12 tests passed. The original ZIP predates the calendar update.
