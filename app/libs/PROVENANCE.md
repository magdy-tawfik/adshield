# Vendored dependency provenance

## wireguard-tunnel-1.0.20260102.aar

- Artifact: `com.wireguard.android:tunnel:1.0.20260102`
- Published at: https://repo1.maven.org/maven2/com/wireguard/android/tunnel/1.0.20260102/tunnel-1.0.20260102.aar
- Upstream project: https://www.wireguard.com/ , source at https://git.zx2c4.com/wireguard-android
- Size: 5,830,762 bytes
- SHA-256: `2b9c16db026496123e4db695d26d03d1958a201096c7c4c89b21077dc70f3119`
- Licence: Apache License 2.0 (declared in the published POM as "The Apache Software License, Version 2.0"; full text kept next to this file as `LICENSE-wireguard-Apache-2.0.txt`)
- The library bundles wireguard-go, which is MIT licensed.

Why it is vendored: the emulator workflow failed four times in a row with HTTP 429 from
`repo.maven.apache.org` while resolving this artifact, which stopped verification. Vendoring removes
that registry from the build path.

Integrity check, run on 2026-12-14: the file in this directory was compared byte for byte with the
artifact published on Maven Central. Both the size and the SHA-256 above match the published file
exactly, downloaded independently from both `repo1.maven.org` and `repo.maven.apache.org`.
To repeat it:

    curl -sLO https://repo1.maven.org/maven2/com/wireguard/android/tunnel/1.0.20260102/tunnel-1.0.20260102.aar
    sha256sum tunnel-1.0.20260102.aar   # must print 2b9c16db…f3119
