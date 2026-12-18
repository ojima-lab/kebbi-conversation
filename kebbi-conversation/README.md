# Kebbi Conversation

Kebbiの音声会話と既存モーションを連携させる研究用Androidアプリです。
Javaの `mock` / `real` flavorを分離し、AAR・APIキー・実機がなくてもモックで開発できます。
新しいText-to-Motion生成、車輪移動API、関節の直接制御は含みません。

## Kebbi実機で動かす

[実機の初期設定と起動手順](docs/setup.md)に沿って、実機版APKとTermuxをKebbiに導入します。
Termuxで `bash scripts/kebbi-backend.sh setup` を初回に実行し、`bash scripts/kebbi-backend.sh start` でFastAPIを起動します。
アプリの「設定」に共有トークンを保存します。実機版の初期URLは `http://127.0.0.1:8000` です。
Kebbiを再起動した場合はTermuxで再び `start` を実行してください。会話中にPCやUSB接続は不要です。

## 手元のPCでモックを動かす

PCの `python3` がPython 3.11〜3.13であることを確認し、リポジトリ直下で実行します。
Androidアプリも動かす場合は、[Androidの開発環境](docs/setup.md#androidビルド)とエミュレータを用意します。

```bash
bash kebbi-conversation/scripts/setup.sh
cd kebbi-conversation/backend
.venv/bin/python -m uvicorn app.main:app --host 127.0.0.1 --port 8000 --no-access-log
```

初期設定はモックLLMです。別のターミナルをリポジトリ直下で開き、応答を確認します。

```bash
curl http://127.0.0.1:8000/health
curl -H 'Content-Type: application/json' http://127.0.0.1:8000/api/respond \
  -d '{"session_id":"demo","text":"Hello, Kebbi!","language":"en"}'
```

Android Studioで `kebbi-conversation/android-app` を開き、Build Variantを `mockDebug` にしてエミュレータで実行します。
アプリの接続先は初期値の `http://10.0.2.2:8000` です。テキストを入力して「テキストで会話」を押します。
`mock_wave` などはモック専用の動作IDです。終了時はFastAPIを起動したターミナルで `Ctrl+C` を押します。

## 構成

### ディレクトリ構成とMVVM

Androidアプリでは、**View** が操作を受け取り、**ViewModel** が画面に必要な状態をまとめます。**Model** の役割は、会話を制御する `core`、設定や履歴を保存する `data`、実機やモックに接続するアダプターが分担します。FastAPIは実機では同じKebbi上のTermuxで別プロセスとして動きます。

以下はリポジトリ直下から見た主要ファイルです。Javaのパッケージ部分は `jp/ojimalab/kebbi` を `…` と表記します。

```text
kebbi-conversation/                         # リポジトリのルート
├── .devcontainer/                          # 開発環境
├── .github/workflows/kebbi-real-apk.yml    # 自動テストと実機用APKのビルド
├── scripts/download-nuwa-sdk.sh            # メーカー提供のSDKを取得
├── README.md                               # 実機セットアップの入口
└── kebbi-conversation/                     # アプリ本体（このREADMEの場所）
    ├── android-app/                        # Android Studioで開くプロジェクト
    │   ├── app/                            # Androidに依存する処理
    │   │   ├── build.gradle                # ライブラリと実機版・モック版の設定
    │   │   └── src/
    │   │       ├── main/                   # 両方の版で使うコード
    │   │       │   ├── AndroidManifest.xml # 起動画面・権限
    │   │       │   └── java/…/
    │   │       │       ├── ui/
    │   │       │       │   ├── view/                         # View
    │   │       │       │   │   └── ConversationActivity.java # ボタン操作と画面描画
    │   │       │       │   └── viewmodel/                    # ViewModel
    │   │       │       │       ├── ConversationViewModel.java # 操作を会話コアへ渡し、状態を公開
    │   │       │       │       └── ConversationUiState.java  # 返答・動作・ボタンの有効状態など
    │   │       │       ├── data/                             # Model（端末内の保存）
    │   │       │       │   ├── SettingsStore.java            # 接続先・言語・実験条件
    │   │       │       │   ├── MotionStore.java              # モーション対応表
    │   │       │       │   ├── LatencyStore.java             # 処理時間の履歴
    │   │       │       │   └── JsonTrace.java                # 処理イベントの記録
    │   │       │       └── AndroidScheduler.java             # UIスレッドでの実行と時間制御
    │   │       ├── real/java/…/                              # Model（実機接続）
    │   │       │   ├── RobotFactory.java                     # 実機アダプターを生成
    │   │       │   └── RealRobotAdapter.java                 # NUWA SDKで認識・発声・動作を制御
    │   │       ├── mock/                                     # 模擬動作での開発
    │   │       │   ├── java/…/RobotFactory.java              # MockRobotAdapterを生成
    │   │       │   └── assets/gesture_mapping.json           # モック専用の動作対応表
    │   │       ├── realDebug/                                # 実機での音声合成の計測
    │   │       ├── testMock/                                 # モック画面のテスト
    │   │       └── testReal/                                 # 実機版の設定テスト
    │   ├── core/                                             # Model（Android非依存のJava）
    │   │   └── src/
    │   │       ├── main/java/…/core/
    │   │       │   ├── ConversationController.java           # 会話の状態遷移と発声・動作の同期
    │   │       │   ├── SpeechInput.java                      # 音声認識のインターフェース
    │   │       │   ├── SpeechOutput.java                     # 発声のインターフェース
    │   │       │   ├── MotionOutput.java                     # 動作再生のインターフェース
    │   │       │   ├── RobotAdapter.java                     # 音声入出力と動作を統合
    │   │       │   ├── MockRobotAdapter.java                 # 実機の応答を模擬
    │   │       │   ├── ApiClient.java                        # FastAPIとのHTTP通信
    │   │       │   ├── RuntimePorts.java                     # 状態通知・時間制御・通信の定義
    │   │       │   ├── Gesture.java                          # ジェスチャーのカテゴリ
    │   │       │   ├── Motion.java                           # 個々のモーションの定義
    │   │       │   ├── MotionRegistry.java                   # 動作候補の管理・検証
    │   │       │   ├── SelectionOptions.java                 # 動作選択方式と候補
    │   │       │   ├── Reply.java                            # API応答の読み取りと検証
    │   │       │   └── LatencyHistory.java                   # 処理時間の集計とCSV出力
    │   │       └── test/                                     # 会話制御・HTTP連携・音声交換のテスト
    │   └── settings.gradle                     # app・coreのモジュール構成
    ├── backend/                                # Python / FastAPI
    │   ├── app/
    │   │   ├── main.py                         # POST /api/respond の受付
    │   │   ├── models.py                       # Pydanticによる入出力の定義・検証
    │   │   ├── sessions.py                     # メモリ内の会話履歴と有効期限
    │   │   ├── llm.py                          # 返答生成と文ごとの動作選択
    │   │   ├── combined_generation.py          # 返答とカテゴリの一括生成実験
    │   │   └── settings.py                     # 接続先・モデルなどの設定読み込み
    │   ├── on_device.py                        # Kebbi本体でのAPI起動と接続確認
    │   ├── .env.example                        # 環境変数の設定例
    │   ├── requirements.txt                    # Pythonの依存ライブラリ
    │   └── tests/                              # API・動作選択・端末内起動のテスト
    ├── config/gesture_mapping.json              # 実機の動作対応表の初期値
    ├── scripts/
    │   ├── kebbi-backend.sh                    # Termuxでの環境構築と起動
    │   ├── prepare-motion-catalog.py           # 動作候補の準備
    │   ├── benchmark-category-ids.py           # カテゴリ内の動作ID選択を比較
    │   ├── benchmark-combined-generation.py    # 一括生成と段階別生成を比較
    │   ├── tts_benchmark.py                    # 音声合成の計測結果を分析
    │   └── verify.sh                           # 自動テストとAPKビルド
    └── docs/
        ├── architecture.md                     # 設計と実装ファイルの対応表
        ├── kebbi-sdk.md                        # NUWA SDKの接続方法
        ├── experiments.md                      # 実験条件と比較手順
        ├── setup.md                            # 環境構築
        └── diagrams/                           # UML図とPlantUMLソース
```

### 「会話を開始」から返答まで

1. **操作を受け取る** — `ConversationActivity`（View）がマイク権限を確認し、`ConversationViewModel.startListening()` を呼びます。ViewModelは継続会話を始めるために `ConversationController.startConversation()` を呼びます。
2. **聞き取る** — `ConversationController` が `SpeechInput` に聞き取りを依頼します。実機版の `RealRobotAdapter` はNUWA SDKの `startSpeech2Text(false)` を呼び、クラウド音声認識の結果をコントローラーに返します。
3. **返答と動作を決める** — `ApiClient` が認識テキスト・言語・動作候補を `POST /api/respond` に送ります。`main.py` が `sessions.py` から履歴を取得し、`llm.py` が外部LLMまたはモックで返答を組み立てます。
4. **文ごとに再生する** — `Reply` が応答を読み取り、`ConversationController` が `MotionRegistry` で動作を確認します。`RealRobotAdapter` が読み上げと動作を実行します。動作がない文は音声だけを再生し、返答が終わると次の聞き取りに進みます。

各段階でコントローラーが状態を通知します。ViewModelは `ConversationUiState` を作って `LiveData` で公開し、Viewの `render()` が「聞き取り中」などの表示やボタンの有効状態を更新します。

### 研究で変更する箇所

| 変更したい内容 | 最初に読むファイル |
| --- | --- |
| 実験画面のボタンや表示項目 | [ConversationActivity.java](android-app/app/src/main/java/jp/ojimalab/kebbi/ui/view/ConversationActivity.java)・[ConversationUiState.java](android-app/app/src/main/java/jp/ojimalab/kebbi/ui/viewmodel/ConversationUiState.java) |
| 音声認識・発話終了判定、音声合成の差し替え | [SpeechInput.java](android-app/core/src/main/java/jp/ojimalab/kebbi/core/SpeechInput.java)・[SpeechOutput.java](android-app/core/src/main/java/jp/ojimalab/kebbi/core/SpeechOutput.java) の実装を用意し、[ConversationViewModel.java](android-app/app/src/main/java/jp/ojimalab/kebbi/ui/viewmodel/ConversationViewModel.java) の `startEngine()` で渡します。 |
| 発声と動作のタイミング | [ConversationController.java](android-app/core/src/main/java/jp/ojimalab/kebbi/core/ConversationController.java) の `startSentence()` と [RealRobotAdapter.java](android-app/app/src/real/java/jp/ojimalab/kebbi/RealRobotAdapter.java) の `outputSentence()` |
| 返答生成モデル・ジェスチャーの選択方法 | [llm.py](backend/app/llm.py)・[settings.py](backend/app/settings.py)・[models.py](backend/app/models.py) |
| 応答時間の計測と保存 | [ConversationController.java](android-app/core/src/main/java/jp/ojimalab/kebbi/core/ConversationController.java) の `recordMetrics()` と [LatencyStore.java](android-app/app/src/main/java/jp/ojimalab/kebbi/data/LatencyStore.java) |

[構成と責務](docs/architecture.md) · [セットアップ](docs/setup.md) · [NUWA SDK](docs/kebbi-sdk.md) · [テスト](docs/testing.md)

### UMLコンポーネント図

実機版では、アプリ内のNUWA Robot SDKがKebbi本体のNUWAサービスに接続します。音声認識はNUWAのクラウドASRが行います。
アプリは認識テキストを同じKebbi上のFastAPIへ渡します。FastAPIは会話履歴を保持し、外部LLMまたはモックで返答と動作を決めます。
音声合成とモーション再生はKebbi本体で行います。[図中の各要素とファイルの対応](docs/architecture.md)も参照してください。

[NUWA公式のCloud ASRサンプル](https://github.com/nuwarobotics/NuwaSDKExample/blob/master/app/src/main/java/com/nuwarobotics/example/voice/CloudASRActivity.java) · [NUWA Robot SDKマニュアル](https://developer-docs.nuwarobotics.com/sdk/NUWA_Robot_SDK_jp.html)

![Kebbi本体、NUWAクラウド音声認識、FastAPI、LLMのUMLコンポーネント図](docs/diagrams/kebbi-components.png)

### UMLシーケンス図

発話の認識から、返答の文ごとの読み上げ・モーション再生、継続会話での次の聞き取りまでを示します。

![発話からクラウド音声認識、返答、読み上げとモーション再生までのUMLシーケンス図](docs/diagrams/kebbi-sequence.png)

[編集用PlantUMLソース](docs/diagrams/kebbi-architecture.puml)

## 実機ビルド

リポジトリ直下で `bash scripts/download-nuwa-sdk.sh` を実行すれば、メーカー指定の2.1.0.08が配置されます。

```bash
cd kebbi-conversation/android-app
./gradlew :app:assembleRealDebug
# 別のSDKを使う場合:
./gradlew :app:assembleRealDebug -PnuwaSdk=/absolute/path/NuwaSDK.aar
```

SDKがない場合は実機版だけが明示的なエラーとなり、モック版はビルドできます。
USBデバッグを有効にしたKebbiをPCに接続し、ビルドしたディレクトリで `adb install -r app/build/outputs/apk/real/debug/app-real-debug.apk` を実行します。
最初は「モーション管理」で実機一覧の取得と単独再生を確認し、IDとカテゴリを割り当てて保存してください。

## テスト

```bash
# リポジトリ直下
bash kebbi-conversation/scripts/verify.sh
# AARも含めてビルド検証
KEBBI_VERIFY_REAL=true bash kebbi-conversation/scripts/verify.sh
```

Pythonの単体/APIテスト、Javaの状態管理テスト、実際のHTTPによるFastAPIモックLLM→MockRobotAdapter→IDLEの結合テスト、モック画面のRobolectricテスト、モックAPKのビルドを実行します。
Kebbi実機のテストは自動テストと区別しています。[手順と制約](docs/testing.md)を参照してください。

## ログと制約

会話本文の永続保存は初期状態で無効です。Androidは本文なしのJSONイベントをメモリとLogcatに記録します。
端末内ファイルへの保存・本文の記録はそれぞれ設定で有効にした場合だけ実行します。
サーバーの履歴は最大128セッション・各6往復・15分の非活動期限付きで、プロセスのメモリ内にのみ保持します。
外部LLMへ送信する際の保存・保持ポリシーは接続先サービスに依存します。

ボタンで音声認識を開始します。継続会話では返答後に次の聞き取りへ進みます。常時認識・ウェイクワードは未実装です。
発話とモーションは近接して開始要求を出しますが、実機での同時開始や単語単位の同期を保証しません。
実機の型番・OS・音声エンジン・モーション一覧は未確定です。実機動作確認済みという意味ではありません。

## LLM選択方式の比較実験

アプリの上部で「動作ID直接選択」「カテゴリ経由7種」「カテゴリ経由25種」を切り替えられます。準備、動作候補の登録、API、比較条件は [実験手順](docs/experiments.md) を参照してください。

実際の全2,097動作・GIF由来の事前分類による [速度比較結果](docs/selection-benchmark.md) を記録しています。

一文につき1動作の同期再生と、返答後の自動聞き取りによる [継続会話](docs/sentence-conversation.md) に対応しています。

返答生成モデルを画面から切り替え、発声・動作を含めて試す [モデル比較](docs/model-comparison.md) に対応しています。文章生成時間と動作選択時間を別々に記録します。
