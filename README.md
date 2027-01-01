# Daybook · Distributed Appointment Booking

Two clients can request the same appointment at once. Daybook uses a conditional update in DynamoDB Local to select one winner and saves a receipt in the same transaction so a retry can recover the outcome.

[Implementation](src/main/java/slots/Store.java) · [Tests](src/test/java/slots/BookingTest.java) · [Architecture](ARCHITECTURE.md) · [Benchmark](BENCHMARK.md) · [CI runs](https://github.com/MohitDesabathina/distributed-appointment-booking/actions/workflows/ci.yml)

[Regression test](https://github.com/MohitDesabathina/distributed-appointment-booking/blob/5aa72a371942c6e7e32bcdeb8cd5c3876b56e1fb/src/test/java/slots/BookingTest.java#L64) · Retrying a hold after confirmation returns the original receipt. Reusing that key for a cancellation fails.

The [contention test](src/test/java/slots/BookingTest.java#L81) submits 48 attempts to book one slot through a 16-thread pool. It expects one confirmation and a 409 conflict for each failed hold.

> **Project history.** Published on GitHub in December 2026. The commit history includes reconstructed milestones. [Development notes](STATUS.md) explain the dates and the scope of the tests.

Synthetic data for a trusted local workstation. Keep the database and API private. No user authentication.

## Local workflow
Use Temurin 21.0.13.1+2 via JAVA_HOME or .runtime/jdk. On Windows run setup.bat, verify.bat fast, verify.bat full, then run.bat. Open the loopback port printed by Tomcat. Stop with Ctrl+C. The first setup fetches Maven 3.9.11 and locked dependencies from Maven Central. Supply offline to setup with the verified .runtime/m.zip and .runtime/repo caches. The Maven wrapper always works offline. For a failed checksum, preserve the suspect cache and build from a fresh copy.
On macOS use sh setup.sh, sh verify.sh fast, sh verify.sh full and sh run.sh. macOS not runtime-verified. Native platform coverage depends on the locked database binaries. Windows Lite is the target platform. Docker support is unverified.

The embedded server uses .runtime/data. Back up the directory after shutdown. Preserve the original if startup fails. Check for another instance and restore a known good copy separately. Never force a lock open. Test databases are separate. Reproduce Windows packaging with pwsh -NoProfile -File release.ps1 from a Git working tree with JAVA_HOME set, Git, Edge and PowerShell 7 available. The source archives omit runtime and private logs.

## Try the repeated hour
The example opens in New York at 01:30 on 7 November 2032. Pick the UTC offset to choose which occurrence. Hold a visit for Ana, then switch to Bo and join the waitlist. Return to Ana and confirm or cancel. Cancellation or the first read after expiry gives Bo a new 120-second hold. Refresh to observe another window. Pick a later date if the example has passed.

## HTTP
POST JSON with X-Lab set to local. Send the slot object to /api/view for owner, status, queue, expiry (Unix seconds, zero for no active timer) and version. POST this envelope to /api/act.

    {"slot":{"provider":"Avery","local":"2032-11-07T01:30","zone":"America/New_York","offset":"-05:00"},"actor":"Ana","action":"hold","id":"visit-7"}

Providers are Avery and Kai. Use 1–24 ASCII letters for a synthetic guest. Actions are hold, join, confirm and cancel. For retries reuse the original 1–48 character alphanumeric or hyphen ID within that provider and UTC instant. Success returns the stored receipt with its original version. Use a new ID for a new intent. Invalid slot or fields return 400. Conflicts including key reuse for another intent return 409. A waitlist accepts 128 guests. Extra joins return 429. Pass expectedVersion from the view to reject stale edits. Retry a temporary 503 with the same request ID. Resolve uncertain results by replaying the same request or refreshing before acting again.

DynamoDB Local 3.3.2 runs embedded with telemetry disabled and no AWS account. Run one instance per data directory. No user identity protection or distributed clock guarantees. task.json is a local ECS configuration exercise with a placeholder image and a loopback service. No AWS validation or deployment. Production needs a shared database, authenticated principals, an image, network policy, clock discipline and capacity planning.

## Calendar queries and provider availability
POST /api/day with the same X-Lab header and {"date":"2032-11-07","provider":"Avery","zone":"America/New_York"}. Times are ordered by instant. Both repeated hours are shown. Select Next open or filter the schedule. Export day includes guest names. Save to calendar exports the selected confirmed visit. Retry recovers an uncertain command using its original ID within the browser session. Holds end by visit start. Past visits cannot be changed.
