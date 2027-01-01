# R1 Charm

**R1 Charm** は、[Dave356w/Gemini-Charm-R1](https://github.com/Dave356w/Gemini-Charm-R1)（v12.0 / GPL-3.0）をベースに、**Rabbit R1（480×640・スクロールホイール・サイドボタン 1 個・Android 15 / CipherOS 6 等）** の日常使いに特化してカスタマイズした軽量オープンソースランチャーです。

**R1 Charm** is a customized, privacy-first Rabbit R1 launcher forked from [Dave356w/Gemini-Charm-R1](https://github.com/Dave356w/Gemini-Charm-R1) (v12.0, GPL-3.0), featuring a 3×3 square icon Home, drag-and-drop reordering with layout lock, external JSON theme import/export, custom app icons, hold+wheel hardware chords, and full Japanese + English localization.

- **インターネット権限なし（Zero `INTERNET` permission）** — 完全ローカル動作・クラウド通信なし
- **root 不要・キーレイアウト改変不要** — CipherOS 6 の `KEYCODE_PAIRING` / `och1970_holl_key` にそのまま対応

---

## スクリーンショット / Screenshots

| Rabbit Orange (Dark) | Clean Light | 2-Level Settings | External JSON Themes |
| :---: | :---: | :---: | :---: |
| ![Home Rabbit Orange](docs/images/home-rabbit-orange.png) | ![Home Light](docs/images/home-light.png) | ![Settings Menu](docs/images/settings-menu.png) | ![Theme Picker](docs/images/theme-picker.png) |

---

## 主な機能 / Key Features

### ホーム画面 / Home Screen (480×640)
- **3×3 正方形アイコン＋時計横お気に入り枠**: 文字を絞ったアイコン重視設計。時計横の最優先スロットは 3×3 右列の縦ラインに整列し、アクセントリング付き。
- **長押しドラッグ＆ドロップ並び替え＋誤操作防止ロック**: ホームアイコンを長押しでつまんで入れ替え可能（破線ガイド表示）。同じ場所で離すとアプリ変更画面を開き、設定の「ホーム配置ロック」で誤操作を完全防止。
- **下部 5 ボタン・アウトラインドック**: 音量サイドバー呼出 / R1 Charm 設定 / 通知（未読バッジ付き） / Android 設定 / 大きめアプリ一覧ボタン。
- **デュアルウェイト時計＋充電色変化バッテリー％**: 太字「時」＋テーマ色コロン `:` ＋細字「分」。

### サイドボタン＆ホイール / Side Button & Scroll Wheel
- **短押し（従来維持）**: ホームでスリープ、他アプリでホーム、カメラ起動中はシャッター。
- **離した瞬間に長押し判定（ON/OFF・既定 ON）**: 判定時間到達時に確認バイブが鳴り、離した瞬間に起動（既定：公式 Muse、任意アプリや Gemini Live に変更可能）。
- **長押し＋ホイール上下（2 方向個別割り当て）**: サイドボタンを押しながらホイールを回すと長押し単体をキャンセルして別機能を発火（既定：上＝**スクリーンショット**、下＝**最近のアプリ**）。1 回の長押しにつき 1 回だけ発火して連写誤爆を防止。
- **ダブル／トリプル押し＆判定時間・振動強度調整**: すべて設定画面から変更可能（振動：`弱 / 標準 / 強 / OFF`）。
- **他アプリでのホイール音量ボタン化**: ランチャー外ではホイールをハードウェア音量キーとして透過（Open Camera 等のアプリ側音量ボタン割り当てがそのまま動作）。従来のスクロール操作への切替も可能。

### カスタマイズ＆アプリ一覧 / Customization & App Deck
- **5 つの内蔵テーマ＋外部 JSON テーマ読込／書出**:
  - 内蔵：`ダーク` / `ライト` / `ミッドナイト` / `ウォーム` / `ラビットオレンジ`
  - 外部：JSON ファイルを Android 標準ピッカーから読み込み・現在テーマのテンプレート書き出し・長押し削除に対応。
- **カスタムアプリアイコン**: ギャラリーやスクショの画像を選び、自動で中央正方形クロップ＋角丸・ヘアライン枠加工して任意のアプリに設定（長押しで元に戻す）。
- **ホイール式アプリ一覧**: 最近使った順／名前順切替、推しアプリ（★ピン留め）、非表示アプリ、長押し設定中バッジ。
- **Android 標準カメラ起動 & Gemini Live 自動起動改善**: `STILL_IMAGE_CAMERA` 優先で Open Camera 等のデフォルトカメラを起動。Gemini Live 自動タップの誤検知対策済み。

---

## インストール / Installation

[Releases](https://github.com/Haru-desu/R1-Charm/releases) から最新の APK をダウンロードし、`adb` でインストールしてください（USB デバッグ有効時）：

```bash
adb install -r r1-charm-v12-ext-themes.apk
```

インストール後、Android の「設定 → ユーザー補助（アクセシビリティ）」で **R1 Charm** を有効にすると、サイドボタン・ホイール・スクリーンショット機能が動作します（通知バッジ表示には「通知へのアクセス」も許可してください）。

---

## 外部テーマ（JSON）の作成と共有 / External JSON Themes

`R1 Charm 設定` → `ホーム・見た目` → `テーマカラー` → **`JSONテーマを読み込む`** から `.json` ファイルを読み込めます。  
サンプル 4 種を [`themes/`](themes/) に同梱しています：

- [`themes/sakura.json`](themes/sakura.json)（サクラ）
- [`themes/matcha.json`](themes/matcha.json)（抹茶）
- [`themes/cyberpunk.json`](themes/cyberpunk.json)（サイバーパンク）
- [`themes/retro-cream.json`](themes/retro-cream.json)（レトロクリーム）

最小構成（`name`・`bg`・`primary` の 3 項目のみ）でも、背景輝度からライト／ダーク判定とコントラスト色を自動補完します：

```json
{
  "name": "サクラ",
  "light": true,
  "bg": "#FFF5F7",
  "tile": "#FFFFFF",
  "tileHigh": "#FFE6EE",
  "border": "#F2C6D4",
  "primary": "#E04878",
  "text": "#2B1820",
  "textSub": "#735260"
}
```

設定画面の **`現在のテーマを書き出し`** を使うと、全カラーキー入りのテンプレート JSON をそのまま出力できます。

---

## テスト＆ビルド / Tests & Build

Android SDK 34（`aapt2`, `d8`, `zipalign`, `apksigner`）と JDK 17 があればローカルでビルドできます。純 Java ロジックの単体テスト（全 97 アサーション）はホスト JVM だけで実行できます：

```bash
cd android-launcher
mkdir -p /tmp/r1charm-tests
javac -encoding UTF-8 -d /tmp/r1charm-tests \
  src/com/charm/launcher/WheelPolicy.java \
  src/com/charm/launcher/AppOrdering.java \
  src/com/charm/launcher/SideButtonPolicy.java \
  src/com/charm/launcher/ThemeSpec.java \
  tests/WheelPolicyTest.java \
  tests/AppOrderingTest.java \
  tests/SideButtonPolicyTest.java \
  tests/ThemeSpecTest.java

java -ea -cp /tmp/r1charm-tests com.charm.launcher.WheelPolicyTest
java -ea -cp /tmp/r1charm-tests com.charm.launcher.AppOrderingTest
java -ea -cp /tmp/r1charm-tests com.charm.launcher.SideButtonPolicyTest
java -ea -cp /tmp/r1charm-tests com.charm.launcher.ThemeSpecTest
```

---

## ライセンスとクレジット / License & Credits

- **License**: [GNU General Public License v3.0 (GPL-3.0)](LICENSE)
- **Original Project**: [Dave356w/Gemini-Charm-R1](https://github.com/Dave356w/Gemini-Charm-R1) — 原作者 Dave356w 氏に感謝します。
- 本リポジトリは GPL-3.0 に従い、原作者の著作権表示およびライセンスを保持したうえでソースコードを公開しています。
