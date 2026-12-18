# 構成と責務

## 実機での配置

Kebbi上でAndroidアプリとTermuxのFastAPIを別々に起動します。FastAPIの待ち受けは `127.0.0.1:8000` に限定し、端末内のリクエストにも共有トークンを要求します。
会話アプリを閉じてもTermuxのプロセスは独立しています。Androidによるプロセス終了や端末の再起動後は[起動手順](setup.md)に従います。

```mermaid
flowchart TD
  subgraph Kebbi[Kebbi本体]
    subgraph Android[会話アプリ]
      Input[テキスト入力] --> Controller[ConversationController]
      Adapter[RealRobotAdapter + NUWA SDK] -->|認識結果| Controller
      Controller --> HTTP[ApiClient]
      Controller -->|読み上げ・検証済みの動作| Adapter
    end
    subgraph Termux[Termux / PRoot-Distro]
      API[FastAPI] <--> History[会話履歴]
      API <--> Llm[返答生成・動作選択 / mock]
    end
    HTTP -->|127.0.0.1:8000| API
    API -->|文ごとの返答と動作| Controller
    Adapter <--> Service[NUWA端末サービス]
  end
  Service <-->|発話音声・認識結果| ASR[NUWAクラウドASR]
  Llm <-->|外部LLM使用時のみ| Provider[OpenAI互換LLM]
```

### UMLコンポーネントと実装ファイル

[コンポーネント図とシーケンス図](../README.md#umlコンポーネント図)の各要素から実装をたどれます。

| 図の要素 | 実装・設定 |
| --- | --- |
| 会話画面・表示状態 | [ConversationActivity.java](../android-app/app/src/main/java/jp/ojimalab/kebbi/ui/view/ConversationActivity.java)・[ConversationViewModel.java](../android-app/app/src/main/java/jp/ojimalab/kebbi/ui/viewmodel/ConversationViewModel.java) |
| 会話の状態・実行順 | [ConversationController.java](../android-app/core/src/main/java/jp/ojimalab/kebbi/core/ConversationController.java) |
| 実機アダプター | [RealRobotAdapter.java](../android-app/app/src/real/java/jp/ojimalab/kebbi/RealRobotAdapter.java) |
| NUWA Robot SDK・端末サービス・クラウドASR | [app/build.gradle](../android-app/app/build.gradle) が参照するメーカーのAAR、端末に搭載済みのサービス、NUWAの外部サービス。接続処理は実機アダプターにあります。 |
| HTTPクライアント・接続先 | [ApiClient.java](../android-app/core/src/main/java/jp/ojimalab/kebbi/core/ApiClient.java)・[SettingsStore.java](../android-app/app/src/main/java/jp/ojimalab/kebbi/data/SettingsStore.java) |
| Termuxでの環境構築・起動 | [kebbi-backend.sh](../scripts/kebbi-backend.sh)・[on_device.py](../backend/on_device.py) |
| 会話API・データ形式 | [main.py](../backend/app/main.py) の `POST /api/respond` ・[models.py](../backend/app/models.py) |
| 返答生成・動作選択・外部LLM呼び出し | [llm.py](../backend/app/llm.py)・[combined_generation.py](../backend/app/combined_generation.py)・[settings.py](../backend/app/settings.py) |
| 会話履歴 | [sessions.py](../backend/app/sessions.py) の `Sessions`。FastAPIプロセス内だけに保持します。 |

## Android画面のMVVM

操作は `ui/view` の `ConversationActivity` から `ui/viewmodel` の `ConversationViewModel` に渡します。ViewModelが会話コアの通知や端末に保存された情報から `ConversationUiState` を作り、画面は `LiveData` で状態を受け取って表示します。

| ディレクトリ | 責務 |
| --- | --- |
| `ui/view` | ウィジェット、設定・モーション・履歴のダイアログ、マイク権限、CSV保存先の選択 |
| `ui/viewmodel` | 画面操作の処理、会話エンジンの起動と終了、状態の公開 |
| `data` | 端末設定・モーション表・計測履歴・ログの永続化 |
| `android-app/core` | 会話の状態遷移、発話と動作の制御、バックエンドとの契約、音声・動作のインターフェース |

画面がバックグラウンドに移ったときは会話エンジンを停止します。前の接続から遅れて返る通信結果はViewModelの接続世代で除外します。AndroidのアプリIDと既存の起動コンポーネント名 `jp.ojimalab.kebbi.MainActivity` は維持し、そのコンポーネントから新しい会話画面を開きます。

## 音声エンジンの差し替え

`ConversationController` の生成時に、音声入力 `SpeechInput`、音声出力 `SpeechOutput`、動作 `MotionOutput` を個別に渡します。標準構成は同じ `RobotAdapter` を3か所に渡し、NUWA SDKの接続を共有します。モック版も同じ構成で動きます。

認識だけを変更する場合は、ViewModelの会話エンジン構築時に入力を差し替えます。

```java
ConversationController controller = new ConversationController(
    replacementInput, robot, robot, backend, scheduler, log, view, registry);
```

発声だけを変更する場合は、第2引数に `SpeechOutput` の実装を渡します。音声入力の結果通知と、音声の再生開始・完了通知は、各要求に渡されたリスナーへ返します。通知は任意のスレッドから返せますが、会話状態の更新はコントローラのスケジューラに集約されます。停止後や次の文に進んだ後に届いた通知は、要求の世代で判定して破棄します。

- 音声入力の実装が聞き取りの確定を担当します。アプリが録音を扱う実装なら、将来は手動確定や無音時間による自動確定を選べます。
- 音声出力は音声合成の完了と再生の開始を区別し、再生開始時に `started()` を通知します。
- 動作と音声出力が同じ対応アダプタの場合は、NUWAのモーション準備を使う同期経路を選びます。別の音声出力を渡した場合は、動作開始通知を受けてからその音声出力に再生を要求します。外部合成の待ち時間や実際に音が出るまでの時間は、接続するエンジンで確認します。
- 複数の機能を共有する実装は、`stopAll()` で所有する操作を停止します。別々に渡した音声実装はコントローラから停止・解放されます。

`SpeechReplacementTest` では認識だけ、発声だけをそれぞれ差し替え、標準に相当する動作経路と、停止後に古い通知が届いた場合を確認します。

## 状態と並行処理

`IDLE → LISTENING → PROCESSING → SPEAKING → IDLE`。
手動入力ではLISTENINGを省略します。ASR単独テストは認識完了でIDLEへ戻ります。
SPEAKING中は文ごとに発声と動作を進め、文末で長い動作を止めて次の文へ進みます。単独テスト・旧応答ではTTSとモーションの完了フラグを別々に保持します。動作なしの場合、初めからモーション完了として扱います。
エラーはERRORの通知後に停止・キャンセルしてIDLEへ戻ります。原因コードは画面とJSONログに残ります。

すべての状態変更は同じUIスケジューラーへ集約します。HTTPは専用Executorで実行し、応答はUIへ戻します。
コアは単調時計と遅延スケジューラーを注入する構造で、時間を進める決定的テストが可能です。
会話コントローラーの待ち時間はASRが15秒、文ごとの発話・モーションが45秒、動作開始通知が8秒、文間のSDK再接続が10秒です。
FastAPIへの要求は、返答モデルの指定時はカテゴリ選択で67秒、ID直接選択で47秒、モデル未指定時は25秒で打ち切ります。
同じモーションのクールダウンは全カテゴリを通じて適用します。同じ返答内の文ごとの再選択は許可します。カテゴリの複数候補は未使用・前回再生が古い順で選びます。

世代番号で停止前のHTTP結果やロボットイベントを無視し、同じ完了・開始イベントは一度だけ受け付けます。
NUWAのコールバックには処理IDがないため、RealRobotAdapterは完了・停止後にSDKインスタンスを破棄して再接続します。
古いインスタンスの通知を接続世代で除外しますが、メーカーサービス内部の再送・配送の保証までは検証できていません。
SDK再接続中は開始操作を無効にします。セッションIDは再接続で変更せず、会話履歴を継続します。

## API契約

`POST /api/respond` はsession_id、text、language、任意のconversation_id（UUID）、available_gesturesを受け取ります。
応答は `speech`（1〜400字）、`gesture`、`language`（en/ja）、`timing`（speech_start）のJSONです。
未知のラベルや端末が利用できないカテゴリはnoneへ変換します。不正JSON・型・言語・タイミング・長すぎる発話は拒否します。
APIのエラー応答やログには入力値や上流のエラー本文を含めません。
`GET /health` と `DELETE /api/sessions/{session_id}` も用意しています。任意の共有トークンを設定できます。

履歴はプロセス内LRU＋非活動期限で保持し、同一セッションのリクエストを直列化します。使用中のセッションは退避しません。
期限切れの除去は次の会話リクエスト時に行います。単一ワーカーの研究用構成です。
複数プロセスへの水平分散、ユーザーごとのアカウント認証、永続データベースは含みません。

## 時間計測

各ターンにランダムUUIDを割り当て、端末はelapsedRealtime、サーバーはtime.monotonicを使います。
ASR開始/完了、LLM要求/応答、TTS要求/開始通知/完了、モーション要求/開始通知/完了を区別します。
metricsにASR・LLM・ターンの時間、発話/モーション開始遅延、両開始通知の時刻差を記録します。
開始通知がない場合の数値は省略し、要求時刻からの指標を別フィールドで記録します。
端末とサーバーの絶対時刻は減算しません。TTS開始要求と実際の音の開始は別の概念です。

## 選択方式

カテゴリ経由（従来7種/拡張15種）と、候補IDをLLMが直接選ぶ方式を要求ごとに選択できます。キーはバックエンドにだけ保持します。条件間の会話履歴は分離し、端末でも条件変更時に新しいセッションを作ります。候補・契約・比較手順は [実験手順](experiments.md) を参照してください。

0.5系の文単位出力と自動聞き取り・停止の仕様は [継続会話](sentence-conversation.md) を参照してください。
