#!/usr/bin/env bash
# 署名付きリリースAPKをビルドする（CI・ローカル共通）。
# app/build.gradle.kts は変更しない。
#   - 署名：AGP の android.injected.signing.* プロパティで指定
#     鍵は環境変数で渡す：KEYSTORE_BASE64・KEYSTORE_PASSWORD・KEY_ALIAS（CI では GitHub Secrets）。
#     鍵ファイルは PKCS12 なので、鍵のパスワードはファイルのパスワードと同じ。リポジトリの中の鍵は読まない。
#     自動アップデートは同じ鍵で署名した APK しか入れられないので、鍵を切り替えると、
#     それまでに入れた端末は自動では更新できなくなる。
#   - バージョン：環境変数 OCAPTURE_VERSION_CODE / OCAPTURE_VERSION_NAME（任意）を init スクリプトで反映
#   - 自動アップデート：環境変数 OCAPTURE_UPDATE_BASE_URL（任意）を app/build.gradle.kts が BuildConfig に入れる
#   - クラッシュ報告：環境変数 SENTRY_DSN（任意）を app/build.gradle.kts がマニフェストに入れる
# 追加の Gradle 引数・タスクはそのまま渡す（例：.github/ci/build-release.sh test）。
set -euo pipefail
cd "$(dirname "$0")/../.."

: "${KEYSTORE_BASE64:?KEYSTORE_BASE64 is required (see docs/RELEASE.md)}"
: "${KEYSTORE_PASSWORD:?KEYSTORE_PASSWORD is required (see docs/RELEASE.md)}"
: "${KEY_ALIAS:?KEY_ALIAS is required (see docs/RELEASE.md)}"
keystore="$(mktemp "${RUNNER_TEMP:-/tmp}/release-XXXXXX.jks")"
trap 'rm -f "$keystore"' EXIT
# 改行や空白が混ざっていても読めるようにする
tr -d '[:space:]' <<<"$KEYSTORE_BASE64" | base64 -d > "$keystore"

# exec だと trap が動かず一時鍵が残るので、子プロセスとして実行する
./gradlew --init-script .github/ci/release.init.gradle \
  -Pandroid.injected.signing.store.file="$keystore" \
  -Pandroid.injected.signing.store.password="$KEYSTORE_PASSWORD" \
  -Pandroid.injected.signing.key.alias="$KEY_ALIAS" \
  -Pandroid.injected.signing.key.password="$KEYSTORE_PASSWORD" \
  "$@" :app:assembleRelease
