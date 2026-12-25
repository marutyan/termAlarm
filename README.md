# TermAlarm

時刻の範囲と間隔を決めて、その間くり返し鳴らすAndroidのアラームアプリです。朝に弱い人の二度寝を防ぎます。
たとえば「7:00から9:00まで5分ごと」と決めると、その間に25回鳴ります。

現在はGoogle Playへの公開を準備しています。Android 8.0（APIレベル26）以上で動きます。

## 主な機能

- **ターム**: 開始時刻、終了時刻、間隔、曜日を決めてくり返し鳴らします。終わりに近づくほど間隔を短くすることもできます。
- **ミッション**: アラームを止めるときに、計算や神経衰弱などの課題を出します。毎回出すか、最後の1回だけ出すかを選べます。
- **二度寝チェック**: タームが終わった後に、もう一度だけ鳴らします。
- **記録**: 何回目で起きたか、開始から何分かかったかを残します。
- **ほかの機能**: 1回だけ鳴るアラーム、タイマー、ストップウォッチ、ホーム画面の時計ウィジェットがあります。

インターネットへの接続権限を持たず、利用者の情報を集めません。設定などのデータは、Androidの標準機能で利用者自身のGoogleドライブへバックアップされます。

## 仕組み

![TermAlarmの構成図](docs/architecture.png)

アプリは、次に鳴る1回だけをAndroidのAlarmManagerへ予約し、鳴り始めるときにさらに次の1回を予約します。文字盤の緑の帯は、例のターム（7:00〜9:00）です。

予約は、アラームを止めた後にも計算し直します。端末の再起動、時刻やタイムゾーンの変更、アプリの更新のときは、全件を入れ直します（再起動後の動作は、実機で確かめた記録がありません）。ミッションを出さない回は、停止ボタンだけで止まります。

図の画面は実機のものではなく、架空の値で描いた見本です。

## セットアップ

JDK 17以上とAndroid SDKが必要です。Android Studioを入れると両方がそろいます。
コマンドラインで使うときは、`JAVA_HOME`と`ANDROID_HOME`にそれぞれの場所を設定してください。

デバッグ版をビルドし、接続した端末へ入れます。

```sh
./gradlew installDebug
```

リリース版は署名鍵を用意してから`./scripts/release.sh`で作ります。手順は[docs/RELEASE.md](docs/RELEASE.md)にあります。

## 開発と検証

変更したら、単体テスト、lint、計測テストのコンパイルをまとめて実行します。端末は要りません。

```sh
./gradlew testDebugUnitTest lintDebug compileDebugAndroidTestKotlin
```

画面とデータベースの移行を確かめる計測テストは、端末かエミュレータを接続して実行します。

```sh
./gradlew connectedDebugAndroidTest
```

実際に鳴るかどうかなど、手で確かめる項目は[docs/DEVICE_TEST.md](docs/DEVICE_TEST.md)にあります。

## フォルダ構成

```
app/src/main/java/com/marutyan/termalarm/
  domain/        鳴動時刻、残り時間、ミッションなどの計算。Androidに依存しない
  data/          データベース（Room）の保存と読み出し
  alarm/         アラームの予約、鳴動サービス、鳴動画面
  timer/         タイマーの予約、通知、鳴動
  stopwatch/     ストップウォッチの通知と復元
  notification/  通知チャンネルなど、通知で共通に使う処理
  ui/            Jetpack Composeの画面
  widget/        ホーム画面の時計ウィジェット
app/src/test/         単体テスト
app/src/androidTest/  計測テスト
app/schemas/          データベースのスキーマの記録。移行を書くときに比べる
design/               画面のモック
docs/                 仕様と手順
scripts/              リリース用のスクリプト
```

## 文書

- [docs/SPEC.md](docs/SPEC.md): 仕様と、そう決めた理由
- [docs/RELEASE.md](docs/RELEASE.md): Google Playへ出す手順
- [docs/DEVICE_TEST.md](docs/DEVICE_TEST.md): 実機での確認項目と結果
- [docs/PRIVACY.md](docs/PRIVACY.md): プライバシーポリシー

## ライセンス

[GNU General Public License version 3](LICENSE)で公開しています。
