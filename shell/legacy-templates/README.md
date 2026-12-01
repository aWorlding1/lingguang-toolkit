# Legacy binary templates — fallback reference only

These are the prebuilt template APKs the packager used before v1.12.0
(apktool-rebuilt from the `SQ.apk` / `H.apk` binaries in
`lingguang-APK-toolbox/apk_template/` by
`tools/build_template_variants.py`). They are kept here as a fallback
reference so the old behaviour can still be diffed or restored; they
are NOT under `app/src/main/assets/` and are NOT shipped in the app
APK.

- `template-sq.apk` — targetSdk 28, portrait (the original SQ template)
- `template-h.apk` — targetSdk 28, landscape (H template; differs
  from SQ only in the `whole`/`level` manifest meta-data)
- `template-34/35/36.apk`, `template-h-34/35/36.apk` — the
  per-target variants (exported flags, FLAG_IMMUTABLE,
  registerReceiver 3-arg rewrite, BackCallback for 36)

SHA-256 (2026-11-30, at move time):

- template-sq.apk   84dda1ecbc7b1b53465f315051eb3682b8f4d4288345906ee566e34cca904292
- template-h.apk    4d4061d45f1b6b9577b7802d110e7f5ed21d5746f38587eeb354b106c7ee47a5
- template-34.apk   3b0ec5ccb1d4b3621a2d855dbac7ab9be252949a2638a766cc95b0e656d9e8d1
- template-35.apk   c2cd65fe5b7afe4dd32d518e0eca6b1dd112f2e39ce8ff2c445387050b467425
- template-36.apk   706bf0b6136dcc0c941087991c85edd18836de2ef1ed52d79dab7d9fc390f8b7
- template-h-34.apk f9a683b0c3f8d5b55e192a65b66f2d65cac6b84701d62a8b2c7bb6ed335589c1
- template-h-35.apk 3d898fc7f8f3bbcf810ed2effc318272e00a42999d7394d714da079a5ef71e9e
- template-h-36.apk f788cf4ba16079a9c3f2c583a8891d9ccf29647a089d57138fabfd2f228a80db

The live templates are the source-built shell APKs in
`app/src/main/assets/` (`template-sq.apk`, `template-34/35/36.apk`),
rebuilt by `./build.sh build-shell-templates`. See
`docs/shell-spec.md` for the inspection findings and the contract.
