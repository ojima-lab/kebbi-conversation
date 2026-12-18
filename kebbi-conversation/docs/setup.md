# セットアップ

## Kebbiで会話を始める

0.10.0以降はKebbi上で「Kebbi Conversation」を起動します。Termux、Python、FastAPI、PCとの常時接続は不要です。

1. [Androidビルド](#androidビルド)の手順で実機用APKを導入し、アプリを開きます。旧版のバックエンドURLと共有トークンは使いません。
2. 「SDK: 接続済み」と「応答処理: アプリ内モック」を確認し、`Hello, Kebbi!` を入力して「テキストで会話」を押します。固定の返答で発声を試せます。
3. 実機では「モーション管理・単独再生」で動作を確認します。カテゴリ経由を使う場合は動作を割り当てるか、下記の分類表を読み込みます。割り当てがないカテゴリでは発声だけを行います。ID直接選択ではSDKの一覧を使います。
4. 「会話を開始」を押してマイクの使用を許可します。認識にはNUWAのクラウドASRへの接続が必要です。継続会話は「会話を終了 / 停止」で止めます。

## 外部LLMで自由会話をする

1. 「設定」で「外部LLMを使う」をオンにします。信頼できる接続先を確認し、HTTPSのベースURL（初期値 `https://api.openai.com/v1`）を指定します。アプリは末尾に `/chat/completions` を追加します。
2. 動作選択モデル（初期値 `gpt-4.1-mini-2025-04-14`）とAPIキーを入力し「保存」を押します。返答生成モデルはメイン画面で選びます。接続先で利用でき、Chat CompletionsのJSON Schema出力に対応するモデルを使ってください。
3. 「テキストで会話」で応答を確認してから、音声で試します。保存時には通信せず、最初の会話時に接続します。通信失敗時はエラーを表示し、モックへは切り替えません。

APIキーはViewModelのメモリにだけ保持します。同じURLで他の設定を変える場合はキー欄を空にできます。接続先の変更時とアプリ終了後は再入力してください。アプリ内モックへ切り替えて保存するとキーを破棄します。旧FastAPIの共有トークンは利用できません。

外部LLMには認識後のテキストと直近の会話、返答文、候補の動作名・説明が必要に応じて送信されます。音声はNUWA側で認識します。研究用端末での利用を想定しています。共有キーをAPKやリポジトリに含めず、実験後はモックに戻してください。通信先の保持方針や利用料金も確認してください。

| 画面の表示 | 確認箇所 |
| --- | --- |
| 外部LLM（設定待ち） | 設定画面でキーを再入力するか、外部LLMをオフにします。 |
| `llm_http_401` / `llm_http_403` | キーと利用権限を確認します。 |
| `llm_http_400` / `llm_http_404` | ベースURL、モデル名、JSON Schema対応、入力サイズを確認します。 |
| `llm_network_error` / `llm_timeout` | ネットワークとHTTPS接続を確認します。 |
| `invalid_llm_response` | 言語、文数、候補番号などの検証に失敗しました。 |

## 事前分類表を読み込む

[事前分類スクリプト](../scripts/prepare-motion-catalog.py)の出力 `motion-mapping.json` または `gesture_mapping.json` 形式のファイルをKebbiにコピーします。USB接続時の例です。

```bash
adb push motion-mapping.json /sdcard/Download/
```

「事前分類表をJSONから読み込む」からファイルを選びます。SDKの一覧と照合し、全件が有効な場合に現在の割り当てを置き換えます。空の表、4 MiB超、未登録の動作IDを含む表は適用しません。適用後の表は再起動後も保持します。

## Androidビルド

手元のPCで作業します。以下はmacOS・Linuxのターミナルでの例です。

1. JDK 17とAndroid SDKを用意します。Android StudioのSDK Managerを使う場合はAndroid SDK Platform 35、Build Tools 34.0.0、Platform Toolsを選びます。
2. `JAVA_HOME` をJDK 17、`ANDROID_HOME` をAndroid SDKのディレクトリに設定し、`$ANDROID_HOME/platform-tools` を `PATH` に追加します。`java -version` と `adb version` で確認できます。
3. [リポジトリを取得](../../README.md#手元のpcで開発する)し、リポジトリ直下で実行します。Gradleは同梱の `gradlew` を使います。

```bash
bash scripts/download-nuwa-sdk.sh
cd kebbi-conversation/android-app
./gradlew :app:assembleRealDebug
```

実機版はリポジトリ直下の `sdk/nuwa` を参照します。別のAARは `-PnuwaSdk=/絶対パス/sdk.aar` で指定します。
`app/libs` に置く場合も同プロパティでファイルを指定してください。
モック版だけを作る場合はNUWA SDKの取得を省き、`kebbi-conversation/android-app` で `./gradlew :app:assembleMockDebug` を実行します。
Android StudioのBuild VariantもmockDebug/realDebugで切り替えます。

USBデバッグを有効にしたKebbiを接続し、同じディレクトリから実機版APKをインストールします。

```bash
adb install -r app/build/outputs/apk/real/debug/app-real-debug.apk
```

更新時に署名が異なると上書きできません。既存の設定やモーション割り当てを残すには、導入済みAPKと同じ署名鍵でビルドしてください。

mock版のアプリIDは `jp.ojimalab.kebbi.conversation.mock`、real版は `jp.ojimalab.kebbi.conversation` です。
SDK・OSの互換性を優先してtargetSdkは28、minSdkは26にしています。ストア公開向けのターゲット設定ではありません。

## 比較実験用のPython版

旧版の再現と全体テスト用です。Androidアプリからは呼び出しません。全体テストには下記の最初のコマンドだけで環境を用意できます。

手元のPCでPython 3.11〜3.13を `python3` として使えるようにし、リポジトリ直下から実行します。初回はモック応答で試せます。

```bash
bash kebbi-conversation/scripts/setup.sh
cd kebbi-conversation/backend
.venv/bin/python -m uvicorn app.main:app --host 127.0.0.1 --port 8000 --no-access-log
```

APIキーなしでは `LLM_PROVIDER=mock` のまま利用します。
実際のモデルを利用するときは、`.env` がなければ `cp .env.example .env` で作成し、`.env` に `LLM_PROVIDER=openai`、`LLM_API_KEY`、`LLM_MODEL`、`LLM_BASE_URL` を設定します。
ベースURLは `/v1` 等までを指定し、クライアントが `/chat/completions` を付加します。
モデル名は接続先で利用可能なものを明示指定します。キーやモデルがないlive設定は起動時にエラーになります。
既定では候補をenumにした厳密なJSON Schema出力を使います。Structured Outputs非対応の互換サービスは `LLM_JSON_MODE=false` にし、Python側の応答検証を継続します。
上流への `store:false` を送りますが、サービス側の保持方針を上書きする保証ではありません。

`BACKEND_TOKEN` を指定した場合はテストクライアントにも同じ共有トークンを渡します。LLM APIキーとは別の値です。
`LOG_ENABLED=true` / `LOG_CONTENT=false` が初期値です。本文保存は明示的に有効にした場合だけ行います。
サーバー再起動、期限経過後の次の要求、セッション削除で履歴を破棄します。

## その他の開発方法（任意）

- GitHub Actionsが有効な場合は、`Build Kebbi real APK` でもビルドできます。成果物 `kebbi-real-debug` をダウンロードして展開します。
- ブラウザで開発したい場合は、[GitHub Codespacesを使う手順](cloud-android.md)を参照してください。
- PCで一時的にFastAPIを起動してLLMを比較する場合は、[実験手順](experiments.md)を参照してください。
