# 技術設計書：飲食店向けテーブルオーダーシステム

| 項目 | 内容 |
| --- | --- |
| ドキュメント版数 | v0.5（ドラフト） |
| 作成日 | 2026-11-25 |
| 関連ドキュメント | [製品要求仕様書（PRD）](../requirements/PRD.md)、[ユーザーストーリー](../requirements/user-stories.md) |

---

## 1. 目的

本書は、PRD で定義した要件をどのような技術・構成で実現するかを定める。API のリクエストとレスポンスの全項目は、[API 詳細仕様](./api-design.md) を正とする。

---

## 2. 技術スタック

バージョンは 2026 年 11 月時点の安定版から、相互の互換性を確認して選定した。

### 2.1 バックエンド

| 区分 | 技術 | バージョン | 選定理由 |
| --- | --- | --- | --- |
| 言語 | Java（Eclipse Temurin） | 21（LTS） | 長期サポート版で、学習資料・実績が豊富。Spring Boot 4.1 の対応範囲（Java 17〜26）に含まれる |
| フレームワーク | Spring Boot | 4.1.x（4.1.3 以降） | 4.2 は 2026-11-19 公開直後で MyBatis が未対応のため、4.1 を採用する。OSS サポートは 2027-07-31 まで |
| ビルド | Maven | 3.10.x（Maven Wrapper で固定） | 情報量が多く、日本の現場で広く使われている |
| データアクセス | MyBatis（mybatis-spring-boot-starter） | 4.1.0 | Spring Boot 4.1 対応版。SQL を明示的に書けるため、集計処理や排他制御を制御しやすい |
| 認証 | Spring Security | Spring Boot 管理 | セッション認証、BCrypt、CSRF 対策を標準機能で実現する |
| リアルタイム通信 | Spring WebSocket（STOMP） | Spring Boot 管理 | トピック単位の配信をシンプルに実装できる |
| DB マイグレーション | Flyway | Spring Boot 管理 | スキーマ変更をバージョン管理する |
| バリデーション | Jakarta Bean Validation | Spring Boot 管理 | 入力値チェックを宣言的に記述する |
| API ドキュメント | springdoc-openapi | Spring Boot 4.1 対応版 | Swagger UI で API を確認できるようにする |
| テスト | JUnit 5、Mockito、Testcontainers | Spring Boot 管理 | 実際の MySQL コンテナで Mapper をテストする |

### 2.2 フロントエンド

| 区分 | 技術 | バージョン | 備考 |
| --- | --- | --- | --- |
| 実行環境 | Node.js | 22（LTS、22.12 以上） | Vite 8 の要件（22.12 以上）を満たす。npm は Node.js に同梱 |
| ビルドツール | Vite | 8.3.x | |
| フレームワーク | Vue | 3.5.x | Composition API（`<script setup>`）で記述する |
| ルーティング | Vue Router | 5.5.x | |
| 状態管理 | Pinia | 4.1.x | |
| UI（顧客側） | Vant | 4.10.x | スマートフォン向け。日本語ロケール（ja-JP）を使用 |
| UI（店舗側） | Element Plus | 2.14.x | PC 向け。日本語ロケール（ja）を使用 |
| HTTP クライアント | axios | 最新安定版 | CSRF トークンの自動送信に対応 |
| STOMP クライアント | @stomp/stompjs | 最新安定版 | |
| QR コード生成 | qrcode | 最新安定版 | ブラウザ上で QR コードを描画する |
| 言語 | JavaScript | — | TypeScript は使用しない |
| 静的解析 | ESLint、Prettier | 最新安定版 | |

### 2.3 データベース・インフラ

| 区分 | 技術 | バージョン | 備考 |
| --- | --- | --- | --- |
| データベース | MySQL | 8.4（LTS） | RDS では MySQL 8.0 の標準サポートが 2026-07-31 に終了しており、延長サポートは追加料金がかかるため 8.4 を採用する |
| ローカル DB | Docker（MySQL 8.4 コンテナ） | — | Testcontainers でも使用する |
| クラウド | AWS（CloudFront、S3、EC2、RDS） | — | 詳細は「10. デプロイ構成」を参照 |
| CI | GitHub Actions | — | プルリクエストごとにビルドとテストを実行する |

---

## 3. システム構成

### 3.1 本番構成（AWS）

```mermaid
flowchart LR
    C[顧客のスマートフォン]
    A[店舗の PC]
    CF[CloudFront<br/>HTTPS 終端]
    S3W[S3<br/>フロントエンド静的ファイル]
    S3I[S3<br/>商品画像]
    EC2[EC2<br/>Spring Boot]
    RDS[(RDS<br/>MySQL 8.4)]

    C --> CF
    A --> CF
    CF -- "/*" --> S3W
    CF -- "/images/*" --> S3I
    CF -- "/api/*、/ws" --> EC2
    EC2 --> RDS
    EC2 -- 画像アップロード --> S3I
```

- フロントエンドとバックエンドを CloudFront の同一ドメインで配信する。これにより CORS が不要になり、管理者認証に HttpOnly Cookie を使える。
- HTTPS は CloudFront のデフォルトドメイン（`*.cloudfront.net`）の証明書を使用し、独自ドメインは必須としない。

### 3.2 ローカル開発構成

```mermaid
flowchart LR
    B[ブラウザ]
    V[Vite 開発サーバー<br/>localhost:5173]
    S[Spring Boot<br/>localhost:8080]
    M[(MySQL 8.4<br/>Docker)]

    B --> V
    V -- "/api、/images、/ws をプロキシ" --> S
    S --> M
```

- Vite のプロキシ機能で `/api`、`/images`、`/ws` を Spring Boot に転送し、本番と同じく同一オリジンで動作させる。
- 商品画像は Spring Boot がローカルのディレクトリ（`app.storage.local-dir`、既定は起動したディレクトリの `uploads/`）に保存し、`/images/**` で配信する。ファイル名は UUID で作り、`/images/dishes/<UUID>.<拡張子>` のパスを DB に保存する。このディレクトリはリポジトリに含めない。
- スマートフォン実機で確認する場合は、同じ LAN 内から PC の IP アドレスでアクセスする。

---

## 4. リポジトリ構成

```
project/
├── backend/                         # バックエンド（Spring Boot）
├── frontend/                        # フロントエンド（Vue）
├── prototype/                       # 画面プロトタイプ（静的 HTML）
│   ├── customer/
│   └── admin/
├── docs/
│   ├── requirements/                # PRD、ユーザーストーリー
│   └── development/                 # 技術設計書、API 仕様書など
├── docker-compose.yml               # ローカル用 MySQL
├── .github/workflows/               # CI 設定
└── README.md
```

プロジェクト内のファイル名・フォルダ名・識別子はすべて英語とし、コメント・ドキュメント・画面の文言は日本語とする。

---

## 5. バックエンド設計

### 5.1 パッケージ構成

機能単位でパッケージを分け、各機能の中にコントローラー・サービス・Mapper を置く。

```
backend/src/main/java/com/mikazuki/tableorder/
├── TableOrderApplication.java
├── common/          # 共通レスポンス、エラーコード、例外、例外ハンドラー
├── config/          # Security、WebSocket、Web MVC の設定
├── auth/            # 管理者ログイン、パスワード変更、ログイン試行制限
├── menu/            # カテゴリ、商品
├── table/           # テーブル、テーブルトークン、QR コード
├── session/         # 利用セッション（開始、参加、会計、強制クローズ、再開）
├── cart/            # 共有カート
├── order/           # 注文、注文取消
├── call/            # 呼び出し
├── stats/           # 売上統計
├── dashboard/       # ダッシュボード（テーブル状況・呼び出し履歴の取得）
├── storage/         # 画像保存（ローカル／S3 の切り替え）
└── realtime/        # WebSocket 配信、購読時の権限チェック
```

```
backend/src/main/resources/
├── application.yml
├── application-local.yml
├── application-prod.yml
├── mapper/                  # MyBatis の XML マッパー
└── db/
    ├── migration/           # Flyway マイグレーション（全環境共通）
    └── demo/                # デモ用データ（local・デモ環境のみ）
```

店舗名など、店舗ごとに変わる値は `application.yml` の `app.store-name` などで設定する（デモ店舗：`三日月ハンバーガー`）。

### 5.2 各層の責務

| 層 | クラス名の例 | 責務 |
| --- | --- | --- |
| Controller | `OrderController` | リクエストの受け取り、入力チェック、レスポンスの組み立て。業務ロジックは持たない |
| Service | `OrderService` | 業務ロジック、トランザクション境界、WebSocket 配信の呼び出し |
| Mapper | `OrderMapper` | SQL の実行（MyBatis）。業務ロジックは持たない |
| DTO | `PlaceOrderResponse` | API の入出力。DB のエンティティを直接返さない |
| Entity | `Order` | DB のテーブルに対応するクラス |

### 5.3 命名規約

| 対象 | 規約 | 例 |
| --- | --- | --- |
| クラス | パスカルケース | `TableSessionService` |
| メソッド・変数 | キャメルケース | `placeOrder()`、`guestCount` |
| 定数 | 大文字スネークケース | `MAX_GUEST_COUNT` |
| DB のテーブル・カラム | 小文字スネークケース | `table_sessions`、`guest_count` |
| JSON のキー | キャメルケース | `tableName` |
| URL パス | 小文字ケバブケース、リソースは複数形 | `/api/admin/order-items` |

DB のスネークケースは、MyBatis の `mapUnderscoreToCamelCase` 設定で Java のキャメルケースに自動変換する。

### 5.4 例外処理

- 業務エラーは `BusinessException`（エラーコードを保持）を送出し、`@RestControllerAdvice` の共通ハンドラーで統一レスポンスに変換する。
- 想定外の例外はログにスタックトレースを出力し、クライアントには詳細を返さず `INTERNAL_ERROR` を返す。

### 5.5 トランザクションと排他制御

| 処理 | 方式 |
| --- | --- |
| 利用セッションの開始 | 対象テーブルの行を `SELECT ... FOR UPDATE` でロックし、同じテーブルで利用中のセッションが 2 つできないようにする。DB 側でも一意制約で保証する（7.3 参照） |
| 注文確定 | 利用セッションの行をロックしてからカートを読み取り、注文作成とカートのクリアを同一トランザクションで行う。後から来た確定要求はカートが空のためエラーになり、二重注文を防ぐ |
| 会計・強制クローズ・再開 | 対象テーブルの行、利用セッションの行の順にロックし、状態を検証してから更新する。ロックの順序をそろえ、同じテーブルで同時に行われてもデッドロックにならないようにする |
| テーブルの削除、テーブルトークンの再発行 | 対象テーブルの行をロックしてから、`OPEN` の利用セッションが無いことを確かめる。利用セッションの開始も同じ行をロックするため、利用中のテーブルを削除・再発行しない |
| カテゴリの削除、商品の追加・更新 | 対象（商品の場合は入れる先）のカテゴリの行をロックしてから、カテゴリが削除されていないこと、または紐づく商品が無いことを確かめる。削除したカテゴリに商品が残らないようにする |
| カテゴリの表示順の一括更新 | 論理削除されていないカテゴリの行を ID の昇順にすべてロックしてから、指定された ID が全カテゴリと一致することを確かめる |

---

## 6. フロントエンド設計

### 6.1 構成方針

- 顧客側と店舗側を 1 つの Vite プロジェクトにまとめ、ルーティングで分ける。各画面は遅延読み込みにし、顧客側に店舗側のコードを読み込ませない。
- 顧客側は Vant、店舗側は Element Plus を使用する。いずれも使用するコンポーネントだけを取り込む（unplugin-vue-components を使用）。

### 6.2 ルーティング

| パス | 画面 | 備考 |
| --- | --- | --- |
| `/t/:tableToken` | QR コードの読み取り先 | テーブルの状態を確認し、人数入力またはメニューに振り分ける |
| `/t/:tableToken/guests` | 人数入力（SC-C-01） | |
| `/t/:tableToken/menu` | メニュー（SC-C-02、SC-C-03） | |
| `/t/:tableToken/cart` | カート（SC-C-04） | |
| `/t/:tableToken/orders` | 注文履歴（SC-C-05） | |
| `/t/:tableToken/closed` | 利用終了（SC-C-07） | |
| `/admin/login` | ログイン（SC-S-01） | 未ログインでアクセスできる唯一の店舗側画面 |
| `/admin` | ダッシュボード（SC-S-02） | |
| `/admin/orders` | 注文一覧（SC-S-03） | |
| `/admin/sessions/:sessionId` | テーブル詳細・会計（SC-S-04） | |
| `/admin/menu` | メニュー管理（SC-S-05） | |
| `/admin/tables` | テーブル管理・QR コード（SC-S-06） | |
| `/admin/stats` | 売上統計（SC-S-07） | |
| `/admin/settings` | 設定（SC-S-08） | |

### 6.3 ディレクトリ構成

```
frontend/src/
├── main.js
├── App.vue
├── router/          # ルーティング定義、ログイン状態のチェック
├── stores/          # Pinia ストア（cart.js、adminAuth.js など）
├── api/             # axios の共通設定と API 呼び出し関数
├── realtime/        # STOMP クライアント（接続・購読・再接続）
├── views/
│   ├── customer/    # 顧客側の画面
│   └── admin/       # 店舗側の画面
├── components/
│   ├── customer/
│   ├── admin/
│   └── common/
├── composables/     # 再利用するロジック（useCart.js など）
├── utils/           # 金額表示などの共通関数
└── styles/
```

### 6.4 命名規約

| 対象 | 規約 | 例 |
| --- | --- | --- |
| コンポーネントファイル | パスカルケース | `MenuList.vue`、`CartPanel.vue` |
| 画面コンポーネント | 末尾に `View` | `MenuView.vue` |
| Composable | `use` で始まるキャメルケース | `useCart.js` |
| その他の JS ファイル | キャメルケース | `stompClient.js` |
| 変数・関数 | キャメルケース | `addToCart()` |
| 定数 | 大文字スネークケース | `MAX_GUEST_COUNT` |
| CSS クラス | ケバブケース | `.menu-item` |

### 6.5 プロトタイプ（プレビュー）

`prototype/` は製品プロトタイプである。ユーザーがプレビュー、またはプロトタイプの画面を作るよう依頼したときは、その画面の見た目を確認する静的な HTML を作る。フロントエンドの実装ではない。

画面に置くのは、レイアウト、文言、色分け、直書きのサンプルデータである。ユーザーストーリーの受け入れ条件と API 仕様は、本番の Vue 実装とテストの基準であり、プロトタイプでその動作を作る指示ではない。プレビューを頼まれたことは、次の実装を頼まれたことにはならない。

- ログイン判定、ログアウト、ログイン期限
- 経過時間の更新、通知音、呼び出しや注文の擬似受信
- ブラウザへの保存、入力チェック、別画面のスクリプトの変更

ユーザーが、特定の操作をこの画面で確認すると明示したときに限り、その操作だけを書く。実装工程では、プロトタイプの構成を参考に Vant・Element Plus のコンポーネントで組み直す。

### 6.6 店舗マーク

デモ店舗のマークは `frontend/public/mikazuki-mark.svg` に置く。金色の三日月とハンバーガーを描いた SVG で、背景は透明である。顧客側と店舗側の画面は、このファイルだけを使う。Vite では `/mikazuki-mark.svg` で参照する。`prototype/` も同じファイルを参照し、別のマーク画像は作らない。

### 6.7 伝票の出力（印刷・PDF 保存）

キッチン伝票（US-25）と会計伝票（US-26）は、ブラウザの印刷機能（`window.print()`）で出力する。プリンターが無い環境では、印刷ダイアログの送信先で「PDF に保存」を選んで PDF にする。PDF を作るライブラリ、サーバー側の PDF 生成は使わない。

| 項目 | 方式 |
| --- | --- |
| 出力する範囲 | 印刷用の CSS（`@media print`）で伝票以外を隠し、伝票だけを出力する |
| 用紙 | `@page { size: 80mm 297mm; }` でレシート幅（80mm）にする。PDF も同じ幅になる。CSS では高さを内容に合わせられない（`80mm auto` は無効な値として無視される）ため、高さは A4 の長さに固定し、伝票の下は余白になってよい |
| PDF のファイル名 | ブラウザは文書のタイトルをファイル名の初期値に使うため、印刷している間だけ `document.title` を伝票ごとの名前にし、印刷後に戻す |
| ファイル名の形式 | キッチン伝票は `キッチン伝票_{テーブル名}_{注文日時}`、会計伝票は `会計伝票_{テーブル名}_{会計伝票の日時}`。日時は `Asia/Tokyo` の `YYYYMMDD-HHmm` |
| 対応ブラウザ | 「PDF に保存」と `@page` の `size` は Chrome と Edge で確認する。Firefox は用紙サイズの指定が効かない場合がある |

---

## 7. データベース設計

### 7.1 共通方針

- 文字コードは `utf8mb4`、照合順序は `utf8mb4_0900_ai_ci` とする。
- 金額は税込の整数（円）で `INT` 型に保持する。
- 日時は `DATETIME` 型とし、アプリケーションと DB のタイムゾーンを `Asia/Tokyo` に統一する。
- 主キーは `BIGINT` の自動採番とする。ただし URL に露出する識別子には、推測困難なランダム文字列（トークン）を別カラムで持つ。
- トークン（`table_token`、`session_token`）は 128 ビットの乱数を Base64URL（パディングなし）で表した 22 文字とし、`CHAR(22)` で保持する。大文字・小文字を区別するため、照合順序は `ascii_bin` とする。
- カテゴリ・商品・テーブルは、過去の注文・統計や論理削除済みの行から参照されるため論理削除（`deleted` フラグ）とする。

### 7.2 ER 図

```mermaid
erDiagram
    categories ||--o{ dishes : "分類する"
    dining_tables ||--o{ table_sessions : "利用される"
    table_sessions ||--o{ cart_items : "持つ"
    table_sessions ||--o{ orders : "持つ"
    table_sessions ||--o{ staff_calls : "発生する"
    orders ||--|{ order_items : "含む"
    dishes ||--o{ cart_items : "入る"
    dishes ||--o{ order_items : "注文される"

    admin_account {
        BIGINT id PK
        VARCHAR password_hash
        INT failed_login_count
        DATETIME locked_until
        INT lock_count
        DATETIME updated_at
    }
    categories {
        BIGINT id PK
        VARCHAR name
        INT sort_order
        BOOLEAN deleted
    }
    dishes {
        BIGINT id PK
        BIGINT category_id FK
        VARCHAR name
        INT price
        VARCHAR description
        VARCHAR image_url
        INT sort_order
        BOOLEAN visible
        BOOLEAN sold_out
        BOOLEAN deleted
    }
    dining_tables {
        BIGINT id PK
        VARCHAR name
        CHAR table_token UK
        BOOLEAN deleted
    }
    table_sessions {
        BIGINT id PK
        CHAR session_token UK
        BIGINT table_id FK
        INT guest_count
        VARCHAR status
        BOOLEAN checkout_requested
        DATETIME started_at
        DATETIME closed_at
    }
    cart_items {
        BIGINT id PK
        BIGINT session_id FK
        BIGINT dish_id FK
        INT quantity
    }
    orders {
        BIGINT id PK
        BIGINT session_id FK
        DATETIME ordered_at
    }
    order_items {
        BIGINT id PK
        BIGINT order_id FK
        BIGINT dish_id FK
        VARCHAR dish_name
        INT unit_price
        INT quantity
        INT cancelled_quantity
    }
    staff_calls {
        BIGINT id PK
        BIGINT session_id FK
        VARCHAR call_type
        DATETIME called_at
    }
```

ER 図では主要なカラムのみ記載している。全テーブルに `created_at`、`updated_at` を持たせる。

### 7.3 テーブル定義の要点

| テーブル | 要点 |
| --- | --- |
| `admin_account` | 管理者パスワードを 1 行だけ保持する。パスワードは BCrypt でハッシュ化する。ログイン失敗回数、ロック期限、ロック回数もここで管理する |
| `categories` | `sort_order` で表示順を管理する。論理削除済みの商品から参照されるため、削除は論理削除とする |
| `dishes` | `visible`（表示）、`sold_out`（売り切れ）、`deleted`（論理削除）を個別のフラグで持つ |
| `dining_tables` | MySQL の予約語 `TABLE` との混同を避けるため `dining_tables` とする。`table_token` は QR コードの URL に使うランダム文字列で、再発行時に更新する。テーブル名は論理削除されていないもの同士で一意とし、生成列 `active_name`（論理削除されていないときだけ `name` が入る）への一意制約で保証する |
| `table_sessions` | `status` は `OPEN`（利用中）、`PAID`（会計済み）、`FORCE_CLOSED`（強制クローズ）の 3 値。会計待ちは `checkout_requested` で表す。1 テーブルにつき `OPEN` のセッションが 1 つまでであることを、生成列 `open_table_id`（`status = 'OPEN'` のときだけ `table_id` が入る）への一意制約で保証する |
| `cart_items` | `(session_id, dish_id)` で一意。同じ商品を追加した場合は数量を加算する |
| `orders` | 1 回の注文確定で 1 行作成する |
| `order_items` | 注文時点の商品名（`dish_name`）と単価（`unit_price`）を保存し、商品マスタの変更の影響を受けないようにする。部分取消に対応するため `cancelled_quantity` を持ち、有効な数量は `quantity - cancelled_quantity` とする |
| `staff_calls` | `call_type` は `STAFF`（店員呼び出し）、`WATER`（お水）、`CHECKOUT`（お会計）の 3 値。再送間隔は US-08。ダッシュボードの履歴表示にも使う |

### 7.4 テーブルの表示状態の導出

テーブルの状態（空席／利用中／会計待ち）はカラムとして持たず、利用セッションから導出する。

| 条件 | 表示状態 |
| --- | --- |
| `OPEN` のセッションがない | 空席 |
| `OPEN` のセッションがあり、`checkout_requested = false` | 利用中 |
| `OPEN` のセッションがあり、`checkout_requested = true` | 会計待ち |

### 7.5 金額計算

- 明細金額 = `unit_price × (quantity - cancelled_quantity)`
- 税込合計 = 明細金額の合計
- 内消費税額の計算式は US-16

金額計算はすべてバックエンドで行い、クライアントから送信された金額は使用しない。

### 7.6 マイグレーションと初期データ

- `db/migration/` に Flyway のマイグレーションファイル（`V1__create_tables.sql` など）を置く。
- 管理者の初期パスワード（`a1234567`）は、BCrypt でハッシュ化した値をマイグレーションで `admin_account` に登録する。初期パスワードは README に記載し、本番運用時は初回ログイン後に変更する。
- デモ用のカテゴリ・商品・テーブルは `db/demo/` に置き、local とデモ環境でのみ読み込む。

---

## 8. 認証・認可

### 8.1 店舗側（管理者）

| 項目 | 方式 |
| --- | --- |
| 認証方式 | Spring Security によるセッション認証。ログイン API にパスワードを送信し、成功するとセッション Cookie を発行する |
| Cookie | `HttpOnly`、`Secure`（本番）、`SameSite=Lax` |
| パスワード | BCrypt でハッシュ化して `admin_account` に保存する。文字数の下限は US-11。UTF-8 で 72 バイトを超える値は受け付けない（BCrypt の上限） |
| ログイン試行制限 | 回数とロック時間は US-10。失敗回数、ロック期限、ロック回数（ログイン成功後に何回ロックしたか。ロック時間の計算に使う）は DB に保存する |
| セッション有効期限 | 長さは US-10。Spring のセッションタイムアウトは無操作時間の判定のため、ログイン時刻をセッションに保存し、リクエストごとに経過時間を検証する |
| CSRF 対策 | `CookieCsrfTokenRepository` を使用し、axios が `X-XSRF-TOKEN` ヘッダーを自動送信する |
| 認可 | `/api/admin/**` はログイン済みの場合のみ許可する（`/api/admin/auth/login` を除く） |

### 8.2 顧客側

顧客はログインせず、以下の 2 つのトークンで操作対象を特定する。

| トークン | 用途 | 保持場所 |
| --- | --- | --- |
| テーブルトークン | QR コードの URL に含まれ、テーブルを特定する | URL |
| セッショントークン | 利用セッションを特定する。利用開始・参加時にサーバーが返す | ブラウザの `localStorage`（テーブルトークンごと） |

- 顧客向け API（メニュー取得を除く）は、`X-Session-Token` ヘッダーにセッショントークンを付けて呼び出す。
- セッショントークンに対応するセッションが `OPEN` でない場合は `SESSION_CLOSED` を返し、画面は利用終了画面に遷移する。
- QR コードの読み取り先（`/t/:tableToken`）では、保存済みのトークンにかかわらずテーブルの最新状態を確認する。これにより、会計後に同じ端末で再来店した場合も新しいセッションを開始できる。
- 顧客向け API は Cookie を使わないため、CSRF 対策の対象外とする。

---

## 9. API 設計

エンドポイントごとに送る項目と返る項目は [API 詳細仕様](./api-design.md) に書く。本章は共通の形、エラーコード、パスの一覧にとどめる。

### 9.1 共通レスポンス形式

すべての API は以下の形式で返す。

```json
{
  "code": "SUCCESS",
  "message": "OK",
  "data": { }
}
```

| 項目 | 説明 |
| --- | --- |
| `code` | 処理結果を表す文字列のコード。成功時は `SUCCESS`、失敗時はエラーコード |
| `message` | 画面にそのまま表示できる日本語のメッセージ |
| `data` | 成功時のデータ。失敗時は `null`、またはエラーの詳細（売り切れ商品の一覧など） |

HTTP ステータスコードも処理結果に応じて設定する（成功は 200 または 201、入力エラーは 400 など）。

### 9.2 エラーコード

| コード | HTTP | 説明 |
| --- | --- | --- |
| `VALIDATION_ERROR` | 400 | 入力値が不正 |
| `UNAUTHORIZED` | 401 | 未ログイン、またはセッション期限切れ |
| `INVALID_PASSWORD` | 401 | パスワードが正しくない |
| `FORBIDDEN` | 403 | 権限がない、または CSRF トークンが不正 |
| `NOT_FOUND` | 404 | 対象のリソースが存在しない |
| `INVALID_TABLE_TOKEN` | 404 | QR コードが無効 |
| `SESSION_CLOSED` | 410 | 利用セッションが終了している |
| `CART_EMPTY` | 409 | カートが空のため注文できない（同時確定の後発分を含む） |
| `DISH_UNAVAILABLE` | 409 | 売り切れ・非表示・削除済みの商品が含まれる。`data` に該当商品を返す |
| `CATEGORY_HAS_DISHES` | 409 | 商品が紐づくカテゴリは削除できない |
| `TABLE_IN_USE` | 409 | 利用中のテーブルは削除できない、または QR コードを再発行できない |
| `REOPEN_NOT_ALLOWED` | 409 | 利用セッションを再開できない状態 |
| `ALREADY_CLOSED` | 409 | すでに会計済み・強制クローズ済み |
| `CALL_TOO_FREQUENT` | 429 | 再送間隔内に同じ種別の呼び出しがある（間隔は US-08） |
| `LOGIN_LOCKED` | 429 | ログイン試行回数の上限に達した |
| `INTERNAL_ERROR` | 500 | サーバー内部のエラー |

### 9.3 エンドポイント一覧

#### 顧客側（`/api/customer`）

| メソッド | パス | 説明 | 関連 |
| --- | --- | --- | --- |
| GET | `/tables/{tableToken}` | テーブル名と状態（空席／利用中）を取得する | F-C-01 |
| POST | `/tables/{tableToken}/session` | 空席なら人数を指定して利用を開始し、利用中なら既存のセッションに参加する。セッショントークンを返す | F-C-02 |
| GET | `/session` | 現在の利用セッションの情報を取得する | F-C-09 |
| GET | `/menu` | 表示対象のカテゴリと商品を取得する | F-C-03 |
| GET | `/cart` | カートを取得する | F-C-04 |
| POST | `/cart/items` | カートに商品を追加する | F-C-04 |
| PATCH | `/cart/items/{dishId}` | カート内の数量を変更する | F-C-04 |
| DELETE | `/cart/items/{dishId}` | カートから商品を削除する | F-C-04 |
| POST | `/orders` | カートの内容で注文を確定する | F-C-05, F-C-06 |
| GET | `/orders` | 注文履歴と合計金額を取得する | F-C-07 |
| POST | `/calls` | 店員を呼び出す | F-C-08 |

#### 店舗側（`/api/admin`）

| メソッド | パス | 説明 | 関連 |
| --- | --- | --- | --- |
| POST | `/auth/login` | ログインする | F-S-01 |
| POST | `/auth/logout` | ログアウトする | F-S-01 |
| GET | `/auth/me` | ログイン状態を確認する | F-S-01 |
| PUT | `/auth/password` | パスワードを変更する | F-S-02 |
| GET | `/dashboard` | 全テーブルの状況と直近の呼び出し履歴を取得する | F-S-03, F-S-06 |
| GET | `/orders` | 注文一覧を取得する（指定日分。既定は当日、直近 7 日間まで。新しい順） | F-S-04 |
| POST | `/order-items/{orderItemId}/cancel` | 注文明細を指定数量だけ取り消す | F-S-05 |
| GET | `/sessions/{sessionId}` | 利用セッションの明細と会計情報を取得する | F-S-07 |
| POST | `/sessions/{sessionId}/checkout` | 会計済みにする | F-S-07 |
| POST | `/sessions/{sessionId}/force-close` | 強制クローズする | F-S-08 |
| POST | `/tables/{tableId}/reopen-last-session` | テーブルで最後に終了した利用セッションを再開する | F-S-17 |
| GET / POST | `/categories` | カテゴリの一覧取得・追加 | F-S-09 |
| PUT / DELETE | `/categories/{categoryId}` | カテゴリの更新・削除 | F-S-09 |
| PUT | `/categories/sort-order` | カテゴリの表示順を一括更新する | F-S-09 |
| GET / POST | `/dishes` | 商品の一覧取得・追加 | F-S-10 |
| PUT / DELETE | `/dishes/{dishId}` | 商品の更新・削除 | F-S-10 |
| PATCH | `/dishes/{dishId}/visibility` | 表示／非表示を切り替える | F-S-10 |
| PATCH | `/dishes/{dishId}/sold-out` | 売り切れを切り替える | F-S-10 |
| POST | `/images` | 商品画像をアップロードする | F-S-10 |
| GET / POST | `/tables` | テーブルの一覧取得・追加 | F-S-11 |
| PUT / DELETE | `/tables/{tableId}` | テーブルの更新・削除 | F-S-11 |
| POST | `/tables/{tableId}/regenerate-token` | テーブルトークンを再発行する | F-S-12 |
| GET | `/stats/summary` | 期間の売上合計・組数・客数・客単価を取得する | F-S-15 |
| GET | `/stats/popular-dishes` | 期間の人気商品ランキングを取得する | F-S-15 |
| GET | `/stats/hourly` | 期間の時間帯別売上を取得する | F-S-16 |

---

## 10. リアルタイム通信設計

### 10.1 方針

- 操作（カート追加、注文確定など）はすべて REST API で行い、WebSocket はサーバーからの通知にのみ使用する。これにより、操作の検証・トランザクション・テストを REST 側に集約できる。
- 接続先は `/ws`（STOMP over WebSocket）とする。
- WebSocket の接続には Cookie が付くため、接続は同一オリジンからだけ受け付け（Origin ヘッダーで判定する）、他サイトからの接続による CSRF を防ぐ。CONNECT フレームに CSRF トークンは付けない。
- クライアントからの SEND は受け付けない。許可していないトピックの購読は拒否する。
- 再接続時には REST API で最新状態を取得し直し、切断中に取りこぼした通知を補う。

### 10.2 トピック

| トピック | 購読者 | 購読時の権限チェック |
| --- | --- | --- |
| `/topic/sessions/{sessionToken}` | 同じ利用セッションの顧客端末 | セッショントークンが存在すること |
| `/topic/admin` | 店舗側の画面 | WebSocket 接続時の HTTP セッションがログイン済みであること |

### 10.3 メッセージ

メッセージは `{ "type": "...", "data": { ... } }` の形式とする。

| トピック | type | 送信タイミング | data |
| --- | --- | --- | --- |
| セッション | `CART_UPDATED` | カートが変更されたとき | カート全体 |
| セッション | `ORDER_PLACED` | 注文が確定したとき | 注文内容 |
| セッション | `ORDER_ITEM_CANCELLED` | 店舗側で注文明細を取り消したとき | 取り消した明細 |
| セッション | `SESSION_CLOSED` | 会計済み・強制クローズになったとき | なし |
| 店舗 | `ORDER_PLACED` | 注文が確定したとき | テーブル名と注文内容 |
| 店舗 | `CALL_CREATED` | 呼び出しがあったとき | テーブル名と呼び出し種別 |
| 店舗 | `TABLE_STATUS_CHANGED` | テーブルの状態・人数・合計金額が変わったとき | 該当テーブルの状況 |

カートは差分ではなく全体を送信し、端末間で状態がずれないようにする。

---

## 11. デプロイ構成

### 11.1 AWS リソース

| リソース | 構成 | 備考 |
| --- | --- | --- |
| CloudFront | ビヘイビアでパスごとに振り分ける。`/api/*` と `/ws` はキャッシュ無効、全ヘッダー・Cookie をオリジンに転送する | 永続的な無料利用枠あり |
| S3（フロントエンド） | 非公開バケット。CloudFront からのみアクセスを許可する（OAC） | |
| S3（商品画像） | 非公開バケット。EC2 の IAM ロールでアップロードし、CloudFront 経由で配信する | |
| EC2 | Amazon Linux 2023、`t4g.small`。Spring Boot の実行可能 JAR を systemd で常駐させる | セキュリティグループで、CloudFront からの通信のみを許可する |
| RDS | MySQL 8.4、`db.t4g.micro`、パブリックアクセス無効 | セキュリティグループで、EC2 からの通信のみを許可する |
| Systems Manager パラメータストア | DB パスワードなどの機密情報を保存する | 標準パラメータは無料 |
| AWS Budgets | 月額の予算超過をメールで通知する | |

### 11.2 費用の見積もり

2025 年 7 月 15 日以降に作成した AWS アカウントでは、最大 200 米ドルのクレジットを 6 か月間利用できる。主な月額費用の概算は以下のとおり（東京リージョン、実際の請求額は AWS の料金表で確認する）。

| リソース | 月額の概算 |
| --- | --- |
| EC2 `t4g.small` | 約 15 米ドル |
| RDS `db.t4g.micro` ＋ ストレージ 20 GB | 約 20 米ドル |
| パブリック IPv4 アドレス | 約 4 米ドル |
| CloudFront、S3 | 無料利用枠の範囲内 |
| **合計** | **約 35〜40 米ドル**（クレジットで約 5〜6 か月運用可能） |

### 11.3 デプロイ手順の概要

1. GitHub Actions でバックエンドのテストとビルド、フロントエンドのビルドを実行する。フロントエンドのビルドでは、QR コードに入れる顧客側の入口のドメイン（`VITE_CUSTOMER_BASE_URL`）に正式なドメインを設定する（`frontend/.env.example` 参照）。設定しない場合は、店舗側の画面を開いているドメインを使う。
2. フロントエンドのビルド結果を S3 にアップロードし、CloudFront のキャッシュを無効化する。
3. バックエンドの JAR を EC2 に配置し、サービスを再起動する。

初期段階では 2 と 3 を手動（スクリプト）で行い、余裕があれば GitHub Actions による自動デプロイに移行する。

---

## 12. テスト方針

| 種類 | 対象 | ツール |
| --- | --- | --- |
| 単体テスト | Service の業務ロジック（金額計算、状態遷移、呼び出しの重複判定など） | JUnit 5、Mockito |
| Mapper テスト | SQL の正しさ、一意制約、集計クエリ | Testcontainers（MySQL 8.4） |
| API テスト | 認証・認可、入力チェック、エラーレスポンス | Spring Boot Test（MockMvc） |
| 同時実行テスト | 注文の同時確定、利用セッションの同時開始 | JUnit 5（複数スレッド） |
| 手動テスト | 画面操作、複数端末でのカート共有、伝票の印刷（「PDF に保存」で確認してよい） | ユーザーストーリーの受け入れ条件に沿って確認する |

---

## 13. 開発環境

| ツール | バージョン | 用途 |
| --- | --- | --- |
| JDK（Eclipse Temurin） | 21 | バックエンドのビルドと実行 |
| Maven | 3.10.x | ビルド（プロジェクトには Maven Wrapper を同梱する） |
| Node.js | 22 LTS（22.12 以上） | フロントエンドのビルドと実行 |
| WSL2 | — | Docker Desktop の実行基盤 |
| Docker Desktop | 最新版 | ローカル MySQL、Testcontainers |
| Git | 最新版 | バージョン管理 |

Redis などのミドルウェアは、単一サーバー構成の本システムでは必要がないため使用しない。

---

## 14. 未決事項

| 項目 | 内容 |
| --- | --- |
| グラフライブラリ | F-S-16（時間帯別売上）の実装時に選定する |
