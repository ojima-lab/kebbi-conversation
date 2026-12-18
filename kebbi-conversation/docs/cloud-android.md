# 任意の開発環境としてGitHub Codespacesを使う

このページはブラウザで開発したい場合の手順です。[手元のPCでの開発やKebbi本体での実行](setup.md)にCodespacesは不要です。

## 初期設定

1. [作成画面](https://codespaces.new/ojima-lab/kebbi-conversation?ref=main)で `main` を選び、`Create codespace` を押します。
2. 初期設定の完了を待ちます。`.devcontainer/setup.sh` がAndroid SDKのライセンスに同意し、SDKとPythonの依存関係を導入します。
3. 開発環境の確認にはリポジトリ直下で `bash scripts/check-environment.sh` を実行します。既存の環境でPythonの依存関係を更新する場合は `bash kebbi-conversation/scripts/setup.sh` を実行します。

開発コンテナにはJDK 17、Gradle 8.7、Python 3.12、Node.js 22を用意しています。
Android SDKの配置先は `/home/vscode/android-sdk`、NUWA SDKの配置先はリポジトリ直下の `sdk/nuwa/` です。

## ブラウザでモック版を起動する

Androidエミュレータ、アプリ、FastAPIを同じCodespace内で動かします。

1. Codespacesを開き、リポジトリ直下で初回だけ実行します。

   ```bash
   bash kebbi-conversation/scripts/cloud-android.sh setup
   ```

2. バックエンドを起動しておきます（別ターミナル）。

   ```bash
   cd kebbi-conversation/backend
   LLM_PROVIDER=mock .venv/bin/python -m uvicorn app.main:app --host 0.0.0.0 --port 8000 --no-access-log
   ```

3. APKをビルドし、リポジトリ直下からAndroidを起動します。

   ```bash
   (cd kebbi-conversation/android-app && ./gradlew :app:assembleMockDebug)
   bash kebbi-conversation/scripts/cloud-android.sh run
   ```

4. CodespacesのPortsで6080を開き、URL末尾を `/vnc.html?resize=scale` にします。「Connect」で画面へ接続します。
   **ポートのVisibilityはPrivateを維持してください。** 画面配信サーバーとVNCはクラウド内のループバックへ接続します。
5. CPUに関するエミュレータの通知が出たらOKで閉じます。起動完了後にモックAPKを自動インストールして表示します。
6. アプリのAPI URL初期値 `http://10.0.2.2:8000` は、同じCodespaces内のFastAPIへ接続します。

runを実行したターミナルを開いたままにしてください。Ctrl+CでAndroidと画面配信を停止します。
Codespacesを停止すると実行中のサービスも停止します。再開後はバックエンドとrunを実行します。
既にAndroidが起動している場合、runは二重起動せず終了します。既存端末は `adb emu kill` で停止できます。
初回ダウンロードには数GB、Android起動には数分かかります。環境によりさらに遅くなります。
この環境には `/dev/kvm` がないため、CPUのソフトウェアエミュレーションを使います。
ログは `/tmp/kebbi-cloud-android/` に出力します。

## 実機からCodespacesのFastAPIに接続する場合

この接続方法を試すときだけ、Kebbi本体のFastAPIを停止してUSBでPCに接続します。ポートは非公開のまま使います。

1. 手元のPCでGitHub CLIにログインし、`gh codespace ports forward 8000:18000 -c <codespace名>` を起動したままにします。
2. PCの別ターミナルで `adb reverse tcp:8000 tcp:18000` を実行し、アプリの接続先を `http://127.0.0.1:8000` にします。
3. 本体のFastAPIに戻すときは `adb reverse --remove tcp:8000` で転送を解除し、GitHub CLIの転送を `Ctrl+C` で終了します。

## 確認済みの結果（2026-10-23）

既存Codespaces、Android 9 / API 28 x86_64、モック版APK、モックLLMで確認しました。
エミュレータの再起動後、起動完了までのログは約135秒でした。

- ブラウザにAndroidアプリ画面を表示し、マウス・キーボードで操作。
- SDK(MockRobotAdapter)とバックエンド(mock)の接続済み表示。
- テキスト会話で応答「Hello! Nice to meet you!」、greet / mock_waveの選択。
- モックASR→FastAPI→モックTTS＋モーション→両完了→IDLE。
- 認識開始直後に停止し、stoppedイベントとIDLE復帰。
- Logcatでasr_complete、llm_response_received、tts_complete、motion_complete、turn_complete、metricsを確認。

最初の起動は途中で終了し、再起動で成功しました。Android起動直後にはSystem UIの応答待ち通知も出ました。
この環境は動作が遅く、速度測定やKebbiの性能評価には使いません。
この確認にKebbi実機、実音声の認識・発声、物理モーション、外部LLMの実接続は含まれません。
日本語設定、障害シミュレーション全種、長時間実行の画面テストは未実施です。
