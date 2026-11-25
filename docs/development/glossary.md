# 用語集：業務用語とコード上の名前

| 項目 | 内容 |
| --- | --- |
| ドキュメント版数 | v0.1（ドラフト） |
| 作成日 | 2026-11-25 |
| 関連ドキュメント | [PRD](../requirements/PRD.md)、[技術設計書](./technical-design.md) |

## 使い方

- 業務用語をコードで表すときは、必ずこの表の英語名を使う。同じ概念に別の名前（同義語）を使わない。
- 表の列の意味は以下のとおり。
  - **Java / JSON**：クラス名はパスカルケース、フィールド名・JSON のキーはキャメルケースで記載する。
  - **DB**：テーブル名・カラム名（小文字スネークケース）。
  - **定数値**：列挙型（enum）や DB に保存する文字列の値。
- 新しい用語が必要になった場合は、先にこの表へ追記してから使う。
- 業務上の意味の定義は PRD の「用語定義」を正とし、本書はコード上の名前を正とする。

---

## 1. 店舗・利用者

| 業務用語 | Java / JSON | DB | 説明 |
| --- | --- | --- | --- |
| 店舗 | `store` | （設定ファイル） | 本システムを利用する飲食店。単一店舗のみ |
| 店舗名 | `storeName` | （`app.store-name`） | 会計伝票などに表示する店舗名 |
| 管理者 | `Admin` | `admin_account` | 店舗側アプリを利用するスタッフ。アカウントは 1 つのみ |
| 管理者パスワード | `password`（入力）、`passwordHash`（保存） | `password_hash` | 保存時は必ず BCrypt のハッシュ値 |
| ログイン失敗回数 | `failedLoginCount` | `failed_login_count` | 連続失敗回数。成功時に 0 に戻す |
| ロック期限 | `lockedUntil` | `locked_until` | この日時までログインできない |
| 顧客 | `customer` | — | 来店客。ログインしない。API パスの接頭辞 `/api/customer` に使う |

## 2. テーブルと利用セッション

| 業務用語 | Java / JSON | DB | 説明 |
| --- | --- | --- | --- |
| テーブル | `DiningTable` | `dining_tables` | 店内の座席単位。DB の「テーブル」と区別するため、単独の `Table` は使わない |
| テーブル名 | `tableName` | `name` | 例：「A-1」「カウンター 3」 |
| テーブルトークン | `tableToken` | `table_token` | QR コードの URL に含むランダム文字列 |
| QR コード | `qrCode` | — | テーブルトークンを含む URL を表す二次元コード |
| 利用セッション | `TableSession` | `table_sessions` | 1 組の来店客が着席してから会計を終えるまでの単位 |
| セッショントークン | `sessionToken` | `session_token` | 顧客端末が利用セッションを特定するためのランダム文字列。HTTP ヘッダーは `X-Session-Token` |
| 人数 | `guestCount` | `guest_count` | 1〜20 |
| 利用開始日時 | `startedAt` | `started_at` | |
| 終了日時 | `closedAt` | `closed_at` | 会計済み・強制クローズにした日時 |
| 会計待ち（フラグ） | `checkoutRequested` | `checkout_requested` | 顧客が「お会計」を呼び出すと `true` |

### 利用セッションの状態（`TableSessionStatus`、DB：`status`）

| 業務用語 | 定数値 | 説明 |
| --- | --- | --- |
| 利用中 | `OPEN` | 注文できる状態。会計待ちも `OPEN` に含む |
| 会計済み | `PAID` | 会計を終えた状態。売上統計の対象 |
| 強制クローズ | `FORCE_CLOSED` | 会計せずに終了した状態。売上統計の対象外 |

### テーブルの表示状態（`TableDisplayStatus`、DB には保存しない）

| 業務用語 | 定数値 | 条件 |
| --- | --- | --- |
| 空席 | `VACANT` | `OPEN` の利用セッションがない |
| 利用中 | `IN_USE` | `OPEN` の利用セッションがあり、`checkoutRequested = false` |
| 会計待ち | `CHECKOUT_REQUESTED` | `OPEN` の利用セッションがあり、`checkoutRequested = true` |

### 利用セッションの操作

| 業務用語 | メソッド名・API の動詞 | 説明 |
| --- | --- | --- |
| 利用開始 | `start` | 空席のテーブルで新しい利用セッションを作る |
| 参加 | `join` | 利用中のテーブルの既存セッションに加わる |
| 会計（会計済みにする） | `checkout` | `OPEN` → `PAID` |
| 強制クローズ | `forceClose` | `OPEN` → `FORCE_CLOSED` |
| 再開 | `reopen` | 最後に終了したセッションを `OPEN` に戻す |

## 3. メニュー

| 業務用語 | Java / JSON | DB | 説明 |
| --- | --- | --- | --- |
| メニュー | `Menu` | — | 顧客に表示するカテゴリと商品の集合（API の応答単位） |
| カテゴリ | `Category` | `categories` | 商品の分類 |
| カテゴリ名 | `name` | `name` | |
| 商品 | `Dish` | `dishes` | メニューの 1 品。`Product`、`MenuItem`、`Food` は使わない |
| 商品名 | `name`（`Dish` 内）、`dishName`（他のオブジェクト内） | `name`、`dish_name` | |
| 税込価格 | `price` | `price` | 税込の整数（円） |
| 説明 | `description` | `description` | |
| 商品画像 | `imageUrl` | `image_url` | |
| 表示順 | `sortOrder` | `sort_order` | 昇順に表示する |
| 表示／非表示 | `visible` | `visible` | `false` のとき顧客側に表示しない |
| 売り切れ | `soldOut` | `sold_out` | `true` のときカートに追加できない |
| 論理削除 | `deleted` | `deleted` | 商品・テーブルの削除に使う |

## 4. カートと注文

| 業務用語 | Java / JSON | DB | 説明 |
| --- | --- | --- | --- |
| カート | `Cart` | — | 利用セッションで共有する、注文確定前の商品リスト |
| カート明細 | `CartItem` | `cart_items` | カート内の商品 1 種類と数量 |
| 数量 | `quantity` | `quantity` | |
| 注文 | `Order` | `orders` | 1 回の注文確定で作られる単位 |
| 注文確定 | `placeOrder` | — | カートの内容から注文を作成し、カートを空にする |
| 追加注文 | — | — | 2 回目以降の注文。データ上は通常の `Order` と区別しない |
| 注文日時 | `orderedAt` | `ordered_at` | |
| 注文明細 | `OrderItem` | `order_items` | 注文内の商品 1 種類 |
| 単価 | `unitPrice` | `unit_price` | 注文時点の税込価格 |
| 取消 | `cancel` | — | 注文明細の数量の一部または全部を取り消す |
| 取消数量 | `cancelledQuantity` | `cancelled_quantity` | 有効数量は `quantity - cancelledQuantity` |
| 有効数量 | `effectiveQuantity` | — | 計算値。DB には保存しない |
| 注文履歴 | `orderHistory` | — | 利用セッション内の全注文（顧客側の画面） |

## 5. 会計・金額

| 業務用語 | Java / JSON | 説明 |
| --- | --- | --- |
| 明細金額 | `amount` | `unitPrice × effectiveQuantity` |
| 小計 | `subtotal` | カート明細ごとの `price × quantity` |
| 税込合計 | `totalAmount` | 明細金額の合計 |
| 内消費税額 | `taxAmount` | `floor(totalAmount × 10 ÷ 110)` |
| 消費税率 | `TAX_RATE_PERCENT`（定数、値は `10`） | 店内飲食の税率 |

## 6. 呼び出し

| 業務用語 | Java / JSON | DB | 説明 |
| --- | --- | --- | --- |
| 呼び出し | `StaffCall` | `staff_calls` | 顧客から店舗への通知 |
| 呼び出し種別 | `callType` | `call_type` | 下表の定数値 |
| 呼び出し日時 | `calledAt` | `called_at` | |

| 業務用語 | 定数値（`StaffCallType`） |
| --- | --- |
| 店員呼び出し | `STAFF` |
| お水 | `WATER` |
| お会計 | `CHECKOUT` |

## 7. 印刷・統計・画面

| 業務用語 | Java / JSON / パス | 説明 |
| --- | --- | --- |
| キッチン伝票 | `KitchenTicket` | 1 回の注文を厨房向けに印刷したもの |
| 会計伝票 | `Receipt` | 利用セッションの明細と合計を印刷したもの |
| ダッシュボード | `dashboard` | 店舗側のテーブル状況・呼び出し履歴の画面 |
| 売上統計 | `stats` | API パスの接頭辞 `/api/admin/stats` |
| 売上合計 | `totalSales` | 期間内の会計済みセッションの税込合計の和 |
| 組数 | `sessionCount` | 期間内の会計済みセッション数 |
| 客数 | `guestTotal` | 期間内の会計済みセッションの人数の和 |
| 客単価 | `averageSpendPerGuest` | `totalSales ÷ guestTotal`（小数点以下切り捨て） |
| 人気商品 | `popularDishes` | 販売数量・売上金額の上位 10 商品 |
| 時間帯別売上 | `hourlySales` | 1 時間単位の売上 |
| 通知音 | `notificationSound` | 新規注文・呼び出し時に鳴らす音 |

## 8. リアルタイム通信

| 業務用語 | 名前 | 説明 |
| --- | --- | --- |
| セッション向けトピック | `/topic/sessions/{sessionToken}` | 同じ利用セッションの顧客端末に配信する |
| 店舗向けトピック | `/topic/admin` | 店舗側の画面に配信する |
| メッセージ種別 | `type` | `CART_UPDATED`、`ORDER_PLACED`、`ORDER_ITEM_CANCELLED`、`SESSION_CLOSED`、`CALL_CREATED`、`TABLE_STATUS_CHANGED` |

---

## 改訂履歴

| 版数 | 日付 | 内容 |
| --- | --- | --- |
| v0.1 | 2026-11-25 | 初版作成 |
