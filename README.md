<p align="center">
  <img src="docs/hero.svg" width="840" alt="HyperScan · Point. Read. Decide what to open." />
</p>

<p align="center">
  <a href="https://github.com/linkalls/hyperscan/actions/workflows/ci.yml"><img alt="Android CI" src="https://github.com/linkalls/hyperscan/actions/workflows/ci.yml/badge.svg" /></a>
  · <a href="https://github.com/linkalls/hyperscan/releases">Releases</a>
  · <a href="#english">English</a>
</p>

**HyperOS標準のQRリーダーの代わりに。** アプリやクイック設定タイルからすぐに開き、読み取りは端末内で。リンクは勝手に開かず、結果を見てから操作できます。

| | できること |
| :--- | :--- |
| **スキャン** | QR専用。ライトは手動。標準タイルを置き換えず、HyperScanのタイルを追加。 |
| **結果** | URLを開くかコピー。テキストは結果から直接コピー、または全文表示。 |
| **パスキー** | `FIDO:/` を対応する認証アプリへ。コード自体はコピー・表示しない。 |
| **設定** | 角丸のパネルで日本語／英語を切り替え。標準版はインターネット権限なし。 |

**実機情報：** Xiaomi 17T Proでデバイス間のパスキー認証に成功した報告あり。すべての端末・認証アプリの組み合わせを保証するものではありません。

### リンクをきれいにする

QRの読み取り結果から開けます。Androidの共有メニューには追加しません。元のリンクと除去後のリンクを別々にコピーできます。
対象は `utm_*`・`gclid`・`fbclid` などの既知の追跡パラメータと、一部のAmazon商品URLの `tag`・`linkCode`。
自動適用は既定でオフです。署名・ログイン・決済と判別したリンクや既知の経由リンクは変更しません。
短縮URLの展開は行わず、通信も必要ありません。

### インストール

公開版は [Releases](https://github.com/linkalls/hyperscan/releases) に置きます。まだ公開されていない場合、ActionsのAPKは検証用で、毎回異なる鍵を使います。公開版の上書き更新には使わないでください。Android 11以上に対応。

### 開発・配布

- **検証**：プッシュとPRで `Android CI` が動作。署名、代表的なQR、コピーの振り分け、署名の不一致で止まることを確認します。
- **配布**：`Signed Android release` を `main` から実行。固定した証明書のSHA-256を照合し、同じ署名鍵でReleaseを作成。既定は下書きです。
- [ローカルビルド・署名鍵の最初の登録手順](docs/build-and-release.md)
- [旧版と比較した合成フレーム1,080枚の検証](tests/qr-only-equivalence.txt)。APK容量は端末上の起動速度とは別です。

---

## English

**A lightweight alternative to the stock HyperOS QR reader.** Scan on-device, open or copy web links, and inspect or copy plain text without opening another app. For `FIDO:/` codes, tap once to hand off to a compatible installed authenticator. Passkey QR data is not displayed or copied. A Xiaomi 17T Pro user reported a successful cross-device passkey sign-in.

Clean known tracking parameters and select Amazon affiliate tags from QR results. HyperScan does not register as an Android share target. Copy the original or cleaned URL. Automatic use after scanning is off by default. It does not expand short links.

The offline release has no Internet permission, scan history, or background scanner. Add HyperScan’s own Quick Settings tile, or open the app directly. Settings support English and Japanese. The optional Google comparison flavor uses Google Play services' UI and may show its own notice; it is not part of the offline release.

[Build and release instructions](docs/build-and-release.md) · [Google Code Scanner API](https://developers.google.com/ml-kit/vision/barcode-scanning/code-scanner) · [ZXing notices](app/src/main/assets/licenses/ZXing-LICENSE.txt)
