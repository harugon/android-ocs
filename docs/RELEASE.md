# リリース手順（CI）

GitHub Actions で署名付きリリースAPKをビルドし、GitHub Releases に公開します。

## ワークフロー

| ワークフロー | きっかけ | 内容 |
|---|---|---|
| `CI`（`.github/workflows/ci.yml`） | `main` への push、pull request、手動実行 | `assembleDebug` / `test` / `lintDebug` |
| `Release`（`.github/workflows/release.yml`） | `main` への push（プルリクエストのマージ） | 単体テスト → 署名付きリリースAPK → 正式リリース。番号は自動（例：`0.6.9`）。`docs/` と `.md` だけの変更では動かない |
| 〃 | `v*` タグの push | 単体テスト → 署名付きリリースAPK → 正式リリース（タグ名がそのまま versionName。例：`v0.3.0` → `0.3.0`） |
| 〃 | 手動実行（Actions 画面の「Run workflow」）で版の番号を入力 | 同じ流れの正式リリース。タグ（`v0.6.0` など）も自動で付く。`main` からだけ作れる |
| 〃 | 手動実行で番号を空にする | 同上をプレリリースとして公開。タグは `ci-<versionName>-<実行番号>`、versionName は `<versionName>-ci.<実行番号>` |

- versionCode は `1000 + 実行番号` です。手元のビルド（versionCode 1）より常に大きいため、CI の APK で手元のビルドを上書きインストールできます。
- 手動実行で作るタグは `ci-` で始まるため、手元で付ける `v*` タグとは衝突しません。
- リリースには APK・`SHA256SUMS.txt` を添付し、R8 の `mapping.txt` はワークフローのアーティファクト（30日保存）に残します。`v1.2.3` 形式のタグでは自動アップデート用の `update.json` も添付します（下の「自動アップデート」）。
- ビルドの前に、公開済みの最新リリースより versionCode が大きいことを確かめます。小さければ失敗します。
- リリースは下書きで作り、添付がそろってから公開します。途中で失敗したら下書きのまま残るので、確認して削除してください。
- リリースは同時に1本しか走りません（`concurrency: release`）。

### 自動で公開する（ふだんはこれ）

プルリクエストを `main` にマージするだけです。番号は「`app/build.gradle.kts` の versionName の上2つ」＋「Release ワークフローの実行番号」で決まり、自動アップデートが入っている端末に届きます。
上2つを変えたいとき（例：0.6 → 0.7）は、versionName を変えるか、下の方法で `0.7.0` を公開します。次からは 0.7 に続きます。

### スマホやブラウザから番号を決めて公開する

1. GitHub の **Actions** → **Release** → **Run workflow** を開く（スマホの GitHub アプリに出ないときはブラウザで開く）。
2. ブランチは `main` のまま、版の番号に `0.6.0` のように入れて **Run workflow** を押す。
3. 終わると GitHub Releases に出る。自動アップデートが入っている端末には、次の確認のときに届く。

番号が今までの版より大きくないとき、同じ番号がもうあるときは、何も作らずに止まります。

### タグの push で公開する

```bash
git tag v0.3.0
```

```bash
git push origin v0.3.0
```

## Secrets と署名鍵

リリースの署名鍵は GitHub Secrets から受け取ります。リポジトリの中の鍵ファイルは使いません。Settings → Secrets and variables → Actions → **Secrets** に登録します。

| 名前 | 要るか | 中身 |
|---|---|---|
| `KEYSTORE_BASE64` | 必須 | 鍵ファイル（PKCS12 形式）を base64 にした文字列 |
| `KEYSTORE_PASSWORD` | 必須 | 鍵ファイルのパスワード |
| `KEY_ALIAS` | 必須 | 鍵の別名 |
| `SENTRY_DSN` | 任意 | クラッシュ・エラー報告の送信先。無ければ報告を送らないアプリになる |

- 必須のものが足りないと、`Release` はビルドの前に止まり、足りない名前を表示します。`CI`（ビルド・テスト・lint）は Secrets が無くても動きます。
- ビルドが終わると、鍵の一時ファイルは消します。
- 鍵を変えると、既にインストール済みのアプリは上書きできなくなります（アンインストールが必要です）。自動アップデートも同じ鍵で署名した APK しか入れられません。鍵ファイルとパスワードは、別の場所にも控えてください。

### 新しい鍵を作る（Windows）

Git for Windows が入っていれば、PowerShell に次をまとめて貼り付けると、`ユーザーフォルダー\ocapture-signing` に鍵ができます。登録する値は順にクリップボードに入ります。

```powershell
& {
  $ErrorActionPreference = 'Stop'
  $ssl = @("$env:ProgramFiles\Git\mingw64\bin\openssl.exe", "$env:ProgramFiles\Git\usr\bin\openssl.exe",
           "$env:LOCALAPPDATA\Programs\Git\mingw64\bin\openssl.exe", "$env:LOCALAPPDATA\Programs\Git\usr\bin\openssl.exe") |
         Where-Object { Test-Path $_ } | Select-Object -First 1
  if (-not $ssl) { throw 'Git for Windows が見つかりません' }
  $dir = Join-Path $env:USERPROFILE 'ocapture-signing'
  if (Test-Path $dir) { throw "$dir がもうあります。上書きしないで止めました" }
  New-Item -ItemType Directory $dir | Out-Null
  $env:OPENSSL_CONF = "$dir\req.cnf"
  Set-Content $env:OPENSSL_CONF '[req]', 'distinguished_name=dn', 'prompt=no', '[dn]', 'CN=OCapture Studio' -Encoding ascii
  $env:OCS_PW = (& $ssl rand -hex 24).Trim()
  & $ssl req -x509 -newkey rsa:4096 -sha256 -days 10000 -nodes -keyout "$dir\key.pem" -out "$dir\cert.pem"
  if ($LASTEXITCODE) { throw '鍵を作れませんでした' }
  & $ssl pkcs12 -export -name ocapture -inkey "$dir\key.pem" -in "$dir\cert.pem" -out "$dir\release.jks" -passout env:OCS_PW
  if ($LASTEXITCODE) { throw '鍵ファイルを作れませんでした' }
  Set-Content "$dir\password.txt" $env:OCS_PW -Encoding ascii
  Remove-Item "$dir\key.pem", "$dir\cert.pem", "$dir\req.cnf"
  Remove-Item Env:OCS_PW, Env:OPENSSL_CONF
  [Convert]::ToBase64String([IO.File]::ReadAllBytes("$dir\release.jks")) | Set-Clipboard
  Read-Host 'KEYSTORE_BASE64 をコピーしました。GitHub に貼ったら Enter'
  Get-Content "$dir\password.txt" | Set-Clipboard
  Read-Host 'KEYSTORE_PASSWORD をコピーしました。GitHub に貼ったら Enter'
  Set-Clipboard ' '
  "KEY_ALIAS には ocapture と入れてください。鍵とパスワードは $dir にあります"
}
```

## 既存のビルド設定との関係

- 署名は AGP の `android.injected.signing.*` プロパティで渡します。`app/build.gradle.kts` に `signingConfig` は追加していません。
- versionCode / versionName は `.github/ci/release.init.gradle`（Gradle の init スクリプト）が、環境変数 `OCAPTURE_VERSION_CODE` / `OCAPTURE_VERSION_NAME` があるときだけ差し替えます。
- 通常の `./gradlew assembleRelease` の動作（未署名）は変わりません。
- デバッグビルドは applicationId が `com.harugon.ocapture.debug` なので、リリース版と同じ端末に共存できます。

## 手元で同じリリースAPKを作る

署名鍵を環境変数で渡します。

```bash
export KEYSTORE_BASE64="$(base64 -w0 path/to/release.jks)" KEYSTORE_PASSWORD=... KEY_ALIAS=...
```

```bash
.github/ci/build-release.sh
```

バージョンを指定する場合：

```bash
OCAPTURE_VERSION_CODE=1001 OCAPTURE_VERSION_NAME=0.2.0-local .github/ci/build-release.sh
```

出力先は `app/build/outputs/apk/release/app-release.apk` です。

## 自動アップデート

配信は、このリポジトリとは別の Cloudflare Worker が行います。
Worker はこのリポジトリの GitHub Releases を読んで中継するだけで、ビルドはしません。アプリ側は `updater/` モジュールが次の2つだけを呼びます。

- `GET {ベースURL}/ocapture.json` … 最新の正式リリースの情報（`versionCode`・`versionName`・`sha256`・`signingCertificateSha256`・`minSdk`・`downloadUrl`・`releaseNotes` など）
- `GET {ベースURL}/ocapture.apk` … 最新の正式リリースの APK（JSON の `downloadUrl`）

Worker は `releases/latest` を見るので、下書き・プレリリース（`ci-` タグの手動実行ビルド）は配信されません。
`versionCode`・`sha256`・署名証明書は、リリースに添付する `update.json` から取ります。`update.json` が無いリリースが最新のあいだは、アプリは更新なしとして扱います。
`update.json` の項目（`appId`・`packageName`・`versionCode`・`versionName`・`releaseTag`・`assetName`・`sizeBytes`・`sha256`・`signingCertificateSha256`・`minSdk`・`targetSdk`・`releaseNotes` ほか）は Worker の検証と合っています（`packageName`・`assetName`・`sizeBytes` が食い違うと Worker は配信しません）。

### 有効にする

1. 配信 Worker をデプロイし、`APP_MAP` に `ocapture`（`OCaptureStudio-*.apk`）があり、見に行くリポジトリがこのリポジトリになっていることを確かめる。
2. このリポジトリの Settings → Secrets and variables → Actions → **Variables** に `OCAPTURE_UPDATE_BASE_URL`（Worker のベース URL。例：`https://updates.example.com`、末尾の `/` と `/api/v1` は付けない）を入れる。
3. 前の版と違う鍵で署名した APK は、公開する前に止まります（公開済みの最新リリースの `update.json` にある証明書の SHA-256 と比べます）。比べる値を自分で決めるときだけ、Variables に `OCAPTURE_SIGNING_CERT_SHA256` を入れます。
4. 正式リリースを作る（Run workflow で版の番号を入れるか、`v1.2.3` 形式のタグを push する）。APK と一緒に `update.json` が公開されます。

`OCAPTURE_UPDATE_BASE_URL` が空のままビルドした APK には自動アップデートが入りません（設定画面にも出ず、通信もしません）。正式リリースは、これが空だとビルドの前に止まります。
手元で試すときは `./gradlew -Pocapture.updateBaseUrl=https://... assembleRelease` でも渡せます。

### 動き

- Release ビルドだけが更新します。Debug ビルド（`com.harugon.ocapture.debug`）は別アプリなので、更新の対象になりません。
- 起動時（前回から15分以上空いたとき）と、6時間ごとのバックグラウンドで新しいバージョンを確かめます。設定画面の「アップデート」からも確かめられます。
- ダウンロードした APK は SHA-256・署名証明書・パッケージ名・versionCode・minSdk を確かめてからインストールします。
- Worker に `ACCESS_TOKEN` を設定して URL を絞ったときだけ、設定画面の「アクセストークン（任意）」で登録します（Android Keystore で暗号化して保存し、`Authorization: Bearer` で送ります）。
- 「確認なしでインストール」は、このアプリが前回自分でインストールしたときだけ使えます。最初の1回（手で入れた APK からの更新）は Android の確認画面が出ます。
- 公開済みの最新リリースに `update.json` が無いあいだ（この仕組みを入れる前のリリースが最新のあいだ）は、更新なしとして扱います。
