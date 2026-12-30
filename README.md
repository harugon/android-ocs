# OCapture Studio

**Capture precisely. Repeat reliably.**

撮影位置・角度・距離・倍率・露出・色・構図を再現可能にする、Android向けの物撮り・規格撮影カメラアプリです。

| 項目 | 値 |
|---|---|
| 正式名称 | OCapture Studio |
| 短縮名称 | OCapture |
| applicationId | `com.harugon.ocapture` |
| 最低対応OS | Android 17（minSdk 37） |
| 優先検証端末 | Galaxy S25 Ultra / S26 Ultra |
| ステータス | 初期実装（実機未検証） |

## ドキュメント

- [使い方ガイド](docs/USAGE-ja.md)
- [仕様書](docs/SPEC.md)
- [実装状況](docs/SPEC.md#21-実装状況)

## ビルド

必要環境：JDK 21（動作確認済み）、Android SDK（Platform 37.2 / Build-Tools）。ネットワークは依存ライブラリの取得時のみ必要です（アプリは撮影・解析を端末内で行い、ネットワークは、送信先を指定してビルドしたときのクラッシュ・エラー報告（Sentry）と、配信先を指定してビルドしたときの自動アップデートにのみ使います）。

```bash
./gradlew assembleDebug
```

```bash
./gradlew test
```

```bash
./gradlew lintDebug
```

デバッグAPKは `app/build/outputs/apk/debug/app-debug.apk` に出力されます（arm64-v8a のみ）。

## 構成

| モジュール | 役割 |
|---|---|
| `:app` | アプリ本体（画面・ViewModel・DI。`feature.*` パッケージに各画面） |
| `:core:model` | データモデル・判定ロジック（Android非依存） |
| `:core:camera` | Camera2 エンジン・端末性能診断・ストリーム実測 |
| `:core:vision` | OpenCV による特徴点照合・マーカー姿勢推定・画像解析・合成処理 |
| `:core:calibration` | チェッカーボード / ChArUco 校正 |
| `:core:sensor` | 姿勢・角速度センサー |
| `:core:database` | Room（撮影記録・プリセット・セッション等） |
| `:core:storage` | MediaStore 保存・DataStore 設定・書き出し |
| `:core:designsystem` | テーマ・共通UI部品 |
| `:updater` | 自動アップデート（配信用の Cloudflare Worker に問い合わせる。URL を渡したビルドだけで動く） |

主な技術：Kotlin 2.4 / Jetpack Compose（Material 3 Expressive）/ Camera2 / OpenCV 4.12 / Room / DataStore / Kotlinx Serialization。

