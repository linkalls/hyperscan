# Build and release

## Build locally

Both the local Linux builder and GitHub Actions use SDK/Build Tools 36, ZXing
3.5.4 and R8 8.10.24. The download script uses official URLs and pinned
SHA-256 checksums. A local build needs JDK 21, Bash, curl, zip and unzip.

```sh
scripts/fetch-build-sdk.sh "$PWD/sdk"
SDK="$PWD/sdk" KEYSTORE=/private/path/hyperscan.p12 \
  KEY_PASS_FILE=/private/path/password.txt OUT_DIR="$PWD/out" ./build-apk.sh
```

By default, this builds the separate Design preview
(`jp.poteto.hyperscan.designpreview`). To produce the stable offline APK
locally, set `APP_ID=jp.poteto.hyperscan` and use the stable signing key.
In Android Studio, with JDK 17+ and Gradle 8.11.1, use
`:app:assembleDesignDebug` for a preview or `:app:assembleGoogleDebug`
for the opt-in Google comparison app.

## One-time release setup

Create the [GitHub Actions environment](https://github.com/linkalls/hyperscan/settings/environments)
`release`. If the repository settings allow, limit deployments to `main`.
The workflow checks that branch separately. Do not commit a key or send it
in chat. Use the same private key for every stable update and keep an
encrypted, offline backup of the key and password.

If no stable version has been distributed under this application ID, create
a new dedicated PKCS#12 key on your own machine. The alias is `hyperscan`.
If you already distributed stable APKs, reuse their original key instead.

```sh
# Only for a new release key. Do not regenerate it for future releases.
umask 077
keytool -genkeypair -storetype PKCS12 -keystore "$HOME/hyperscan-release.p12" \
  -alias hyperscan -keyalg RSA -keysize 3072 -validity 10000 \
  -dname 'CN=HyperScan Release'
```

Set these in the **release environment**, not in repository files:

| Type | Name | Value |
| :--- | :--- | :--- |
| Secret | `HYPERSCAN_KEYSTORE_BASE64` | Base64 of the stable PKCS#12 file. |
| Secret | `HYPERSCAN_KEYSTORE_PASSWORD` | Its password. |
| Variable | `HYPERSCAN_CERT_SHA256` | SHA-256 fingerprint printed by `keytool -list -v -storetype PKCS12 -keystore PATH -alias hyperscan`. Colons are accepted. |

You can stream the key directly into GitHub CLI from an authenticated
terminal rather than printing it. Use the owner’s terminal with `gh auth
login` already completed, and do not paste its output into chat:

```sh
base64 < "$HOME/hyperscan-release.p12" | tr -d '\n' | \
  gh secret set HYPERSCAN_KEYSTORE_BASE64 --env release --repo linkalls/hyperscan
gh secret set HYPERSCAN_KEYSTORE_PASSWORD --env release --repo linkalls/hyperscan
```

## Cut a release

1. Increase both `versionName` and `versionCode` in `app/build.gradle`.
   Wait for Android CI to pass on `main`.
2. Open [Signed Android release](https://github.com/linkalls/hyperscan/actions/workflows/release.yml),
   choose **Run workflow** on `main` and leave **publish** unchecked for the first run.
3. The workflow checks the package, version, certificate and ZIP alignment. Review
   the signed APK and its `SHA256SUMS.txt` on the draft, then publish it when
   ready. Checking **publish** creates a public release immediately instead.
   An existing tag or release of that version is never replaced.

All variants display **HyperScan** in Android. The separate comparison builds
keep their existing app IDs and filename suffixes so they do not overwrite
the stable install. Design previews and standalone stable releases use different app IDs.
Old previews can stay installed. If an older build already uses the stable
app ID with a different certificate, Android cannot update it in place.
PR CI uses a disposable signer that must never be used for releases.
