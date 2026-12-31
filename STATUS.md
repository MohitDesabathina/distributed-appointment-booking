# Development notes

GitHub records December 30, 2026 (UTC) as the creation date of this repository. Earlier commit dates include reconstructed milestones and cannot establish the original development timeline. For example, the [version of STATUS.md recorded on 2022-11-14](https://github.com/MohitDesabathina/distributed-appointment-booking/blob/9db394bdd7a1b59ddaa9558a5acbf9f9f101dd21/STATUS.md) contains a reference to 2026-12-30.

Earlier work logs refer to “Agent 2.” The [documentation change](https://github.com/MohitDesabathina/distributed-appointment-booking/commit/d20b786b1c297a929d180c314d3254f0fcb07fb7) preserves the original wording in its diff. That label does not identify the author of individual code changes.

OpenAI Codex assisted with documentation and CI configuration. See the [workflow](.github/workflows/ci.yml) for the checks it runs and [GitHub Actions](https://github.com/MohitDesabathina/distributed-appointment-booking/actions/workflows/ci.yml) for results by commit. The [benchmark notes](BENCHMARK.md) describe the available measurements.

## Historical log

The entries below retain the original build notes. Pending tasks, local paths and packaging results reflect those runs. Some referenced files are outside this repository. Follow the [README](README.md) for current instructions.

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
