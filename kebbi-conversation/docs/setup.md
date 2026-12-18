# セットアップ

## Kebbi本体でFastAPIを動かす

実機版の会話アプリと、Termux内のPythonサーバーを同じKebbiで動かします。
両者は `http://127.0.0.1:8000` で通信します。会話中にPC、USB、`adb reverse` は不要です。
NUWAのクラウド音声認識と外部LLMにはインターネット接続が必要です。まずはテキスト入力とモック応答で端末内の通信を確認します。

### 1. 初回の導入

1. [実機版APKをビルド](#androidビルド)し、Kebbiにインストールします。以前のPC転送が残っている場合はPCで `adb reverse --remove tcp:8000` を実行します。
2. Kebbiに[Termuxの公式配布版](https://github.com/termux/termux-app#installation)を導入して開きます。外部APKの導入とTermuxの実行が許可されている端末が前提です。
3. **KebbiのTermux** で以下を実行します。リポジトリはTermuxのホームに置きます。共有ストレージへのアクセス権限は不要です。

```bash
cd ~
pkg update
pkg install git proot-distro nano
git clone --depth 1 https://github.com/ojima-lab/kebbi-conversation.git
cd ~/kebbi-conversation/kebbi-conversation
bash scripts/kebbi-backend.sh setup
grep '^BACKEND_TOKEN=' backend/.env
bash scripts/kebbi-backend.sh start
```

`setup` は [PRoot-Distro](https://github.com/termux/proot-distro) のOCIイメージ対応版（5系）で `python:3.11-slim-bookworm` を取得し、`kebbi-fastapi` という環境に依存パッケージを入れます。初回はダウンロードに時間がかかります。
`backend/.env` がなければモック設定とランダムな共有トークンを作ります。既存ファイルは保持するため、`BACKEND_TOKEN` が空なら自分で値を設定してください。

### 2. アプリから接続する

1. `Uvicorn running on http://127.0.0.1:8000` が表示されたら、Termuxのセッションを残したまま会話アプリに切り替えます。
2. 「設定」で「Kebbi本体のFastAPIに切り替える」を押します。実機版の新規インストールでは最初から本体URLです。更新時は以前のURLが引き継がれます。
3. 先ほど表示した `BACKEND_TOKEN=` の右側だけを「バックエンドの共有トークン」に入力し、言語を日本語にして「保存」を押します。LLMのAPIキーは入力しません。
4. 「接続を確認 / SDK再接続」を押し、バックエンドが「接続済み (mock)」になることを確認します。「こんにちは」を「テキストで会話」で送ると「こんにちは！会えてうれしいな。」と返ります。

### 3. 外部LLMで会話する

Termuxで `Ctrl+C` を押してFastAPIを停止し、同じディレクトリで `nano backend/.env` を開きます。
`LLM_PROVIDER=openai` に変更し、`LLM_API_KEY`、`LLM_MODEL`、`LLM_BASE_URL` を利用先に合わせて設定します。既定のURLは `https://api.openai.com/v1` です。
アプリで選ぶ返答モデルと、`LLM_MODEL` で指定する動作選択モデルの両方が接続先で使えるか確認します。共有トークンは変更せずに保存し、FastAPIを再起動します。
「接続済み (openai)」はFastAPIの応答を示します。外部LLMまでの疎通は実際に一言送って確認してください。

APIキーはKebbiのTermux内に残ります。端末の利用者と権限を管理し、`.env` やトークンをGit、共有ストレージ、画面写真に含めないでください。

[実験用の事前分類表](experiments.md)を配信する場合は、Termux内の `backend/motion-mapping.json` に置き、`backend/.env` に `MOTION_MAPPING_FILE=motion-mapping.json` を追記して再起動します。PRoot内では `backend/` が作業ディレクトリ `/mnt` になります。

### 通常の起動・停止・更新

Kebbiを再起動したときやAndroidがTermuxを終了したときは、Termuxで以下を実行してからアプリを開きます。自動起動は行いません。

```bash
bash ~/kebbi-conversation/kebbi-conversation/scripts/kebbi-backend.sh start
```

- 停止は `Ctrl+C`。プロセスが終了すると会話履歴は消えます。設定と共有トークンは残ります。
- 接続できない場合は、Termuxの別セッションで `bash ~/kebbi-conversation/kebbi-conversation/scripts/kebbi-backend.sh check` を実行します。401なら共有トークンを確認します。ポート使用中なら既に起動中のFastAPIや以前のADB転送を確認します。
- 更新時はFastAPIを停止し、`cd ~/kebbi-conversation/kebbi-conversation`、`git pull --ff-only`、`bash scripts/kebbi-backend.sh setup`、`bash scripts/kebbi-backend.sh start` の順に実行します。Android側の変更は別途APKを更新してください。

## 開発用のCodespaces

親リポジトリのdevcontainerはPython 3.12・Node.js 22・Java 17・Gradle 8.7・Android SDKを用意します。
既存のCodespaceでは `git pull --ff-only` 後、`bash kebbi-conversation/scripts/setup.sh` を実行してください。
新規環境ではpostCreateCommandがバックエンドの仮想環境と依存関係も準備します。

実機版APKはGitHub Actionsの「Build Kebbi real APK」から手動ビルドできます。
成果物 `kebbi-real-debug` をダウンロードして展開します（保持期間1日）。
Codespacesが起動できない場合も、MacへAndroid SDKやエミュレータを入れずにAPKを用意できます。
Macは実機へのUSB接続にADBを使用します。Androidのビルド環境はクラウド側に置きます。
LLM比較実験用の軽量バックエンドだけをMacで一時実行する手順は [実験手順](experiments.md) を参照してください。

## 開発用にPCでバックエンドを動かす場合

```bash
cd kebbi-conversation/backend
python3 -m venv .venv
.venv/bin/python -m pip install -r requirements-dev.txt
cp .env.example .env
.venv/bin/python -m uvicorn app.main:app --host 127.0.0.1 --port 8000 --no-access-log
```

APIキーなしでは `LLM_PROVIDER=mock` のまま利用します。
実際のモデルを利用するときはサーバーの `.env` に `LLM_PROVIDER=openai`、`LLM_API_KEY`、`LLM_MODEL`、`LLM_BASE_URL` を設定します。
ベースURLは `/v1` 等までを指定し、クライアントが `/chat/completions` を付加します。
モデル名は接続先で利用可能なものを明示指定します。キーやモデルがないlive設定は起動時にエラーになります。
既定では候補をenumにした厳密なJSON Schema出力を使います。Structured Outputs非対応の互換サービスは `LLM_JSON_MODE=false` にし、アプリ側の応答検証を継続します。
上流への `store:false` を送りますが、サービス側の保持方針を上書きする保証ではありません。

`BACKEND_TOKEN` を指定した場合はアプリの設定に同じ共有トークンを入力してください。LLM APIキーとは別の値です。
`LOG_ENABLED=true` / `LOG_CONTENT=false` が初期値です。本文保存は明示的に有効にした場合だけ行います。
サーバー再起動、期限経過後の次の要求、セッション削除で履歴を破棄します。

## 開発用の接続先

PCへ転送する場合は、先にKebbi上のFastAPIを停止してください。端末内で再び起動する前に `adb reverse --remove tcp:8000` で転送を解除します。

- 同じPCのAndroidエミュレータ: `http://10.0.2.2:8000`
- USB接続したKebbiと手元PCのバックエンド: `adb reverse tcp:8000 tcp:8000` 後、アプリURLは `http://127.0.0.1:8000`
- LAN接続: 手元PCのLANアドレスを設定。バックエンドを0.0.0.0で待ち受けます。
- Codespacesのバックエンド: 手元PCでGitHub CLIにログインし、`gh codespace ports forward 8000:18000 -c <codespace名>` を起動したままにします。次に `adb reverse tcp:8000 tcp:18000` を設定し、アプリURLを `http://127.0.0.1:8000` にします。

Codespacesのポートを公開設定へ変更する必要はありません。プライベートな転送先URLはAndroidからそのままアクセスできません。
実機へのUSBインストールと `adb reverse` は手元PCから実行します。クラウドから手元のUSBは直接見えません。
debug版では開発用のHTTPを許可しています。realReleaseでは `127.0.0.1` に限ってHTTPを許可し、それ以外はHTTPSを使用します。

## Androidビルド

リポジトリ直下で実行します。実機版をビルドする前に `bash scripts/download-nuwa-sdk.sh` でSDKを準備してください。

```bash
cd kebbi-conversation/android-app
./gradlew :app:assembleMockDebug
./gradlew :app:assembleRealDebug
```

realビルドは親リポジトリの `sdk/nuwa` を参照します。別のAARは `-PnuwaSdk=/絶対パス/sdk.aar` で指定します。
`app/libs` に置く場合も同プロパティでファイルを指定してください。
mock版のビルドにはAARは不要です。SDKによる権限や依存関係もmockへ入りません。
Android StudioのBuild VariantもmockDebug/realDebugで切り替えます。

APKのインストール:

```bash
adb install -r app/build/outputs/apk/real/debug/app-real-debug.apk
```

更新時に署名が異なると上書きできません。既存の設定やモーション割り当てを残すには、導入済みAPKと同じ署名鍵でビルドしてください。以前の版にURLと共有トークンの設定欄がある場合は、そのまま本体のFastAPIに接続することもできます。

mock版のアプリIDは `jp.ojimalab.kebbi.conversation.mock`、real版は `jp.ojimalab.kebbi.conversation` です。
SDK・OSの互換性を優先してtargetSdkは28、minSdkは26にしています。ストア公開向けのターゲット設定ではありません。
