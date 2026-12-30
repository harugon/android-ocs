<div align="center">

<img src="docs/assets/ocapture-icon.svg" width="112" alt="OCapture Studio のアイコン">

# OCapture Studio

**同じ撮り方で、きれいにそろう。**

商品の写真を、毎回同じ位置・同じ角度・同じ明るさで撮るための Android カメラアプリです。

[ダウンロード](https://github.com/harugon/android-ocs/releases/latest)　・　[使い方ガイド](docs/USAGE-ja.md)　・　[仕様書](docs/SPEC.md)

</div>

<br>

<p align="center">
  <img src="docs/assets/screens/intro.png" width="23%" alt="はじめの案内">
  <img src="docs/assets/screens/styles.png" width="23%" alt="撮り方の一覧">
  <img src="docs/assets/screens/guide.png" width="23%" alt="点線に合わせて撮る画面">
  <img src="docs/assets/screens/list.png" width="23%" alt="撮影リスト">
</p>

<p align="center"><sub>エミュレータの画面です。部屋とマグカップは見本の絵です。</sub></p>

## できること

- **点線に合わせて撮る**：正面・背面・真横・斜め45°・真上などを選ぶと、商品を置く場所が点線で出ます。
- **前の写真に重ねる**：参考画像をうすく重ねて、「右へ 12 mm」のような案内を見ながら同じ位置で撮り直せます。
- **そろったら自動で撮る**：位置・角度・ピントなどがそろうと、自動でシャッターを切れます。
- **撮るものを一覧で管理する**：撮影リストで、撮り終えた数と残りが分かります。
- **見比べて選ぶ**：2枚を並べたり重ねたりして比べ、「採用」「再撮影」の印を付けられます。
- **細かく決める**：露出・色温度・ピントの固定、RAW、連写、深度合成、マーカーを使ったミリ単位の位置合わせもできます。

撮影と解析は端末の中で行い、アプリが写真を外へ送ることはありません。

## 入れ方

Android 17 以上の端末（arm64）で使えます。

1. [最新のリリース](https://github.com/harugon/android-ocs/releases/latest)から `OCaptureStudio-<版>.apk` をダウンロードします。
2. ファイルを開いてインストールします。確認が出たら、ブラウザなどに「不明なアプリのインストール」を許可してください。

次の版からは、アプリの ☰ →「設定」→「アップデート」で更新できます。

## 3ステップで撮る

1. 右下の「**撮り方**」を選ぶ
2. 商品を点線の枠に合わせる
3. 白い丸を押す（音量ボタンでも撮れます）

くわしくは[使い方ガイド](docs/USAGE-ja.md)をどうぞ。

## 開発

JDK 21 と Android SDK（Platform 37.2、Build-Tools 37.0.0）が必要です。

```bash
./gradlew assembleDebug
```

```bash
./gradlew test lintDebug
```

デバッグ版の APK は `app/build/outputs/apk/debug/app-debug.apk` にできます。リリースの出し方と Secrets は[リリース手順](docs/RELEASE.md)にあります。

<details>
<summary>モジュールの構成</summary>

| モジュール | 役割 |
|---|---|
| `:app` | 画面と ViewModel（`feature.*` に画面ごとのパッケージ） |
| `:core:model` | データモデルと判定（Android に依存しない） |
| `:core:camera` | Camera2 の制御と端末の性能診断 |
| `:core:vision` | OpenCV による照合・姿勢推定・画像解析・合成 |
| `:core:calibration` | カメラ校正 |
| `:core:sensor` | 傾きと揺れのセンサー |
| `:core:database` | 撮影記録・撮り方・撮影リストの保存（Room） |
| `:core:storage` | 写真の保存・設定・書き出しと読み込み |
| `:core:designsystem` | テーマと共通の部品 |
| `:updater` | アプリ内の更新 |

</details>

Kotlin / Jetpack Compose（Material 3 Expressive）/ Camera2 / OpenCV / Room

## 外との通信

アプリが通信するのは次の2つだけです。どちらも、送信先を指定してビルドした版だけで動きます。

- **エラー報告（Sentry）**：エラーの内容、端末の機種、OS とアプリの版を送ります。写真、メモ、ファイル名は送りません。
- **更新の確認**：新しい版があるかを配信サーバーに問い合わせます。
