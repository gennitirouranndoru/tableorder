# テーブルオーダーシステム（デモ店舗：三日月ハンバーガー）

飲食店向けのテーブルオーダー（モバイルオーダー）システムです。来店客は各テーブルの QR コードを読み取り、自分のスマートフォンから注文できます。店舗スタッフは PC の管理画面で、注文の受信、会計、メニュー管理、売上確認を行います。

デモ店舗として、ハンバーガー店「三日月ハンバーガー」を想定しています。

> 本プロジェクトは開発中です。

## 主な機能

### 顧客側（スマートフォン）

- QR コードを読み取るだけで利用開始（アプリのインストール・会員登録は不要）
- カテゴリ別のメニュー閲覧
- 同じテーブルの複数人でカートをリアルタイムに共有
- 追加注文、注文履歴と合計金額の確認
- 店員の呼び出し（店員呼び出し／お水／お会計）

### 店舗側（PC）

- 管理者パスワードによるログイン
- 新規注文・呼び出しのリアルタイム通知（通知音付き）
- テーブル状況の一覧、会計、誤操作時の利用再開
- メニュー（カテゴリ・商品・売り切れ）の管理
- テーブル管理と QR コードの発行・印刷
- キッチン伝票の出力・会計伝票の表示と出力（印刷、または PDF 保存）
- 売上統計（売上合計、客単価、人気商品ランキング）

## 技術スタック

| 区分 | 技術 |
| --- | --- |
| フロントエンド | Vue 3、Vite、Vue Router、Pinia、Vant（顧客側）、Element Plus（店舗側） |
| バックエンド | Java 21、Spring Boot 4.1、Spring Security、MyBatis、WebSocket（STOMP） |
| データベース | MySQL 8.4 |
| インフラ | AWS（CloudFront、S3、EC2、RDS） |

技術選定の理由とシステム構成は [技術設計書](./docs/development/technical-design.md) を参照してください。

## ディレクトリ構成

```
.
├── backend/             # バックエンド（Spring Boot）
├── frontend/            # フロントエンド（Vue）
│   └── public/mikazuki-mark.svg  # 店舗マーク（三日月とハンバーガー）
├── prototype/           # 画面プロトタイプ（静的 HTML）
├── docs/
│   ├── requirements/    # 要件定義（PRD、ユーザーストーリー）
│   └── development/     # 開発ドキュメント（技術設計書など）
├── docker-compose.yml   # ローカル用 MySQL 8.4
└── README.md
```

## デモ環境

| 項目 | 内容 |
| --- | --- |
| URL | 準備中 |
| 店舗側の管理者パスワード（初期値） | `a1234567` |

- 管理者パスワードは初回のデータ投入時にデータベースへ登録されます。本番運用する場合は、初回ログイン後に必ず変更してください。
- デモ環境のデータは定期的に初期化されます。

## ローカル環境の構築

### 必要なツール

| ツール | バージョン |
| --- | --- |
| JDK（Eclipse Temurin） | 21 |
| Maven | 3.10 以上（Maven Wrapper を同梱予定） |
| Node.js | 22.12 以上 |
| Docker Desktop | 最新版 |

### データベースの起動

1. `.env.example` を `.env` にコピーし、`MYSQL_ROOT_PASSWORD` と `MYSQL_PASSWORD` を設定する。
2. 次のコマンドで MySQL 8.4 を起動する。

```powershell
docker compose up -d
```

接続先は `localhost:3306`。データベース名は `.env` の `MYSQL_DATABASE`（既定は `tableorder`）、ユーザー名は `MYSQL_USER`（既定は `tableorder`）。文字コードは `utf8mb4`、照合順序は `utf8mb4_0900_ai_ci`、タイムゾーンは `Asia/Tokyo`（`+09:00`）。

停止するときは `docker compose down` を実行する。データ用ボリュームは残る。ボリュームごと削除するときは `docker compose down -v` を実行する。

## ドキュメント

- [製品要求仕様書（PRD）](./docs/requirements/PRD.md)
- [ユーザーストーリー](./docs/requirements/user-stories.md)
- [技術設計書](./docs/development/technical-design.md)
