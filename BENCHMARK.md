# Hot slot read
Windows x64, Core i5-12500T, Temurin 21.0.13.1+2. Run verify.bat full to regenerate target/hot.csv. A single caller repeatedly reads a confirmed slot with two receipts. Includes consistent GetItem, JSON decoding and expiry check in the JVM. Excludes HTTP, startup, key construction and 50 warmups. The separate race test checks correctness only. No hosted DynamoDB inference.
Raw samples in evidence/hot.csv (elapsed nanoseconds). Sorted nearest ranks for 500 samples give p50 1.4849 ms, p95 3.1302 ms and p99 5.623 ms. Single shared workstation run, local services only.
