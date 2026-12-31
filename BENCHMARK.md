# Hot slot read

Windows x64, Core i5-12500T, Temurin 21.0.13.1+2. A single caller repeatedly reads a confirmed slot with two receipts. Includes consistent GetItem, JSON decoding and expiry check in the JVM. Excludes HTTP, startup, key construction and 50 warmups. The separate race test checks correctness only. No hosted DynamoDB inference.

New runs write samples to `target/hot.csv` (elapsed nanoseconds). Sorted nearest ranks for 500 samples give p50 1.4849 ms, p95 3.1302 ms and p99 5.623 ms. Single shared workstation run, local services only.

## Reproduce locally

After setup, run `verify.bat full` in the project root on Windows. The CSV is generated locally. The original run’s `evidence/hot.csv` is absent from this checkout, so the reported figures are historical and cannot be recomputed from the repository alone. To check a new run, sort the nanoseconds, select one-based ranks `ceil(n × p / 100)` for p = 50, 95 and 99, and divide by 1,000,000 for milliseconds.
