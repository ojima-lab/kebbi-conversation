# Kebbi Conversation

Kebbiが発話を聞き取り、返答を読み上げながら既存のモーションを再生する尾島研の研究用アプリです。
実機では、会話アプリとFastAPIをどちらもKebbi上で動かします。初期設定後はPC・USB接続なしで会話できます。
NUWAのクラウド音声認識と外部LLMにはWi-Fiなどのインターネット接続が必要です。

1. [実機セットアップ](kebbi-conversation/docs/setup.md)に沿ってAPKとTermuxを導入し、FastAPIを起動します。
2. アプリの「設定」で接続先 `http://127.0.0.1:8000` と共有トークンを確認します。最初はモック応答で試せます。
3. 外部LLMを使う場合はTermux内の `backend/.env` を編集し、FastAPIを再起動します。

![Kebbi本体内のAndroidアプリとFastAPI、外部サービスの関係](kebbi-conversation/docs/diagrams/kebbi-components.png)

[ディレクトリ構成とMVVM](kebbi-conversation/README.md#ディレクトリ構成とmvvm) · [シーケンス図と実装の概要](kebbi-conversation/README.md) · [各コンポーネントの実装場所](kebbi-conversation/docs/architecture.md) · [テスト手順](kebbi-conversation/docs/testing.md)

## 手元のPCで開発する

実機用APKを作る場合は、JDK 17とAndroid SDK（Platform 35、Build Tools 34.0.0、Platform Tools）を用意します。
Android Studioでは `kebbi-conversation/android-app` を開きます。ターミナルでの環境設定は[Androidビルド](kebbi-conversation/docs/setup.md#androidビルド)を参照してください。

```bash
git clone https://github.com/ojima-lab/kebbi-conversation.git
cd kebbi-conversation
bash scripts/download-nuwa-sdk.sh
cd kebbi-conversation/android-app
./gradlew :app:assembleRealDebug
```

USBデバッグを有効にしたKebbiをPCに接続し、同じディレクトリで次を実行します。

```bash
adb install -r app/build/outputs/apk/real/debug/app-real-debug.apk
```

導入後はUSBを外して、[KebbiのTermuxでFastAPIを起動](kebbi-conversation/docs/setup.md)します。
実機を使わずに開発する場合は、[PCでモックを動かす手順](kebbi-conversation/README.md#手元のpcでモックを動かす)を参照してください。

### SDKとビルドの構成

- 同梱のGradle WrapperがGradle 8.7を取得します。
- `realDebug` は `sdk/nuwa/` に置いたNUWA Robot SDK 2.1.0.08を使います。取得スクリプトがAARのSHA-256を検証します。NUWA Developerへの登録・ログインは不要です（メーカー回答に基づく）。
- `mockDebug` はNUWA SDKやKebbiがなくてもビルドできます。実際の音声認識や動作の確認にはKebbiを使います。

## 公式資料

- [メーカー指定SDK本体](https://bj.bcebos.com/v1/nuwarobotics-files/sdk/NuwaSDK-2023-10-11_v2.1.0.08_513b45c_release.aar)
- [日本語チュートリアル（公式の現行リンク）](https://developer-docs.nuwarobotics.com/sdk/NUWA_Robot_SDK_Tutorial_jp.html)
- [NuwaRobotAPIリファレンス](https://developer-docs.nuwarobotics.com/sdk/javadoc/reference/com/nuwarobotics/service/agent/NuwaRobotAPI.html)
- [公式ドキュメント一覧](https://github.com/nuwarobotics/NuwaDocumentMD)
- [公式サンプル](https://github.com/nuwarobotics/NuwaSDKExample)
- [Android開発ツール](https://developer.android.com/studio#command-tools)
- [AGP 8.6の互換性](https://developer.android.com/build/releases/agp-8-6-0-release-notes)
