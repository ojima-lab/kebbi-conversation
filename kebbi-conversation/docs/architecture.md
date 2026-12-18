# 構成と責務

## 実機での配置

0.10.0から会話を管理するプロセスはAndroidアプリに統合しています。Javaの `core` モジュールが履歴の保持、外部LLMの呼び出し、文ごとの動作選択を担当します。Python版は比較実験と旧APIのテストに使います。

![Androidアプリ内のコンポーネントと外部サービス](diagrams/kebbi-components.png)

### UMLコンポーネントと実装ファイル

[コンポーネント図とシーケンス図](../README.md#umlコンポーネント図)の各要素から実装をたどれます。

| 図の要素 | 実装・設定 |
| --- | --- |
| 会話画面・表示状態 | [ConversationActivity.java](../android-app/app/src/main/java/jp/ojimalab/kebbi/ui/view/ConversationActivity.java)・[ConversationViewModel.java](../android-app/app/src/main/java/jp/ojimalab/kebbi/ui/viewmodel/ConversationViewModel.java) |
| 会話の状態・実行順 | [ConversationController.java](../android-app/core/src/main/java/jp/ojimalab/kebbi/core/ConversationController.java) |
| 実機アダプター | [RealRobotAdapter.java](../android-app/app/src/real/java/jp/ojimalab/kebbi/RealRobotAdapter.java) |
| NUWA Robot SDK・端末サービス・クラウドASR | [app/build.gradle](../android-app/app/build.gradle) が参照するメーカーのAAR、端末に搭載済みのサービス、NUWAの外部サービス。接続処理は実機アダプターにあります。 |
| 会話履歴・実行管理 | [LocalConversationService.java](../android-app/core/src/main/java/jp/ojimalab/kebbi/core/LocalConversationService.java) が `RuntimePorts.Backend` を実装します。 |
| 返答生成・文ごとの動作選択 | [ConversationPlanner.java](../android-app/core/src/main/java/jp/ojimalab/kebbi/core/ConversationPlanner.java)・[Reply.java](../android-app/core/src/main/java/jp/ojimalab/kebbi/core/Reply.java) |
| 動作候補・再生可否 | [MotionRegistry.java](../android-app/core/src/main/java/jp/ojimalab/kebbi/core/MotionRegistry.java)・[MotionStore.java](../android-app/app/src/main/java/jp/ojimalab/kebbi/data/MotionStore.java) |
| HTTPS通信・接続先 | [ChatCompletionsClient.java](../android-app/core/src/main/java/jp/ojimalab/kebbi/core/ChatCompletionsClient.java)・[SettingsStore.java](../android-app/app/src/main/java/jp/ojimalab/kebbi/data/SettingsStore.java) |

## Android画面のMVVM

操作は `ui/view` の `ConversationActivity` から `ui/viewmodel` の `ConversationViewModel` に渡します。ViewModelが会話コアの通知や端末に保存された情報から `ConversationUiState` を作り、画面は `LiveData` で状態を受け取って表示します。

| ディレクトリ | 責務 |
| --- | --- |
| `ui/view` | ウィジェット、設定・モーション・履歴のダイアログ、マイク権限、CSV保存先の選択 |
| `ui/viewmodel` | 画面操作の処理、会話エンジンの起動と終了、状態の公開 |
| `data` | 端末設定・モーション表・計測履歴・ログの永続化 |
| `android-app/core` | 会話の状態遷移、発話と動作の制御、会話履歴・応答計画・LLM通信、音声・動作のインターフェース |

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
応答生成の処理全体は、返答モデルの指定時はカテゴリ選択で67秒、ID直接選択で47秒、モデル未指定時は25秒で打ち切ります。
同じモーションのクールダウンは全カテゴリを通じて適用します。同じ返答内の文ごとの再選択は許可します。カテゴリ内の候補は動作選択モデルに提示し、選択結果をアプリで検証します。

世代番号で停止前のHTTP結果やロボットイベントを無視し、同じ完了・開始イベントは一度だけ受け付けます。
NUWAのコールバックには処理IDがないため、RealRobotAdapterは完了・停止後にSDKインスタンスを破棄して再接続します。
古いインスタンスの通知を接続世代で除外しますが、メーカーサービス内部の再送・配送の保証までは検証できていません。
SDK再接続中は開始操作を無効にします。セッションIDは再接続で変更せず、会話履歴を継続します。

## 会話履歴と外部通信

1. `LocalConversationService` は外部LLM利用時に、直近6往復をメモリ内に保持します。最後の成功から15分経過したとき、新しい会話を開始したとき、言語・モデル・実験条件の切替時、画面停止時に消去します。失敗した要求や停止後に到着した結果は履歴に追加しません。
2. `ConversationPlanner` が入力と履歴から返答文を生成します。文数は1〜6、全体は400文字以内です。動作選択の呼び出しには対象文と候補情報だけを渡します。
3. カテゴリ経由では全ての文のカテゴリを一度に選択し、次に各文のカテゴリ内の候補番号を一度に選びます。直接選択では全候補を1回だけ提示します。動作なしの場合は番号を `null` とし、候補がない段階は省略します。
4. アプリが番号を検証し、提示したリストから正確なIDを取り出します。再生時にも `ConversationController` がSDKの一覧、カテゴリ、クールダウンを確認します。

`ChatCompletionsClient` はHTTPSで `POST /chat/completions` を呼び、リダイレクトを禁止します。APIキーはアプリの設定ファイルに保存しません。モック時は固定応答を使い、LLMへ通信しません。実機でのクラウドASRの通信は独立しています。

## 時間計測

各ターンにランダムUUIDを割り当て、会話コントローラーはelapsedRealtime、応答生成の各段階はSystem.nanoTimeで経過時間を計測します。
ASR開始/完了、LLM要求/応答、TTS要求/開始通知/完了、モーション要求/開始通知/完了を区別します。
metricsにASR・LLM・ターンの時間、発話/モーション開始遅延、両開始通知の時刻差を記録します。
開始通知がない場合の数値は省略し、要求時刻からの指標を別フィールドで記録します。
TTS開始要求と実際の音の開始は別の概念です。

## 選択方式

カテゴリ経由（従来7種/拡張25種）と、候補IDをLLMが直接選ぶ方式を要求ごとに選択できます。条件間の会話履歴は分離し、端末でも条件変更時に新しいセッションを作ります。候補・契約・比較手順は [実験手順](experiments.md) を参照してください。

0.5系の文単位出力と自動聞き取り・停止の仕様は [継続会話](sentence-conversation.md) を参照してください。
