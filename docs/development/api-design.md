# API 詳細仕様

| 項目 | 内容 |
| --- | --- |
| ドキュメント版数 | v0.3（ドラフト） |
| 作成日 | 2026-11-27 |
| 更新日 | 2026-11-28 |
| 関連ドキュメント | [技術設計書](./technical-design.md)、[用語集](./glossary.md)、[PRD](../requirements/PRD.md)、[ユーザーストーリー](../requirements/user-stories.md) |

本書は、各 API が何を受け取り、何を返すかだけを書く。業務ルールは PRD とユーザーストーリー、認証方式・排他制御・WebSocket を送るタイミングは技術設計書を正とする。

伝票（キッチン伝票・会計伝票）と QR コードの表示・印刷に専用の API は無い。必要な値は注文一覧、セッション詳細、テーブル一覧が返す。伝票の PDF もブラウザの印刷機能で作り、サーバーでは作らない（技術設計書 6.7）。

金額は税込の整数（円）。日時は `Asia/Tokyo` の ISO 8601 文字列（例：`2026-11-27T19:30:00+09:00`）。配列が空のときは `[]`。値が無いフィールドはキーを残して `null` にする。未知の JSON フィールドは無視する。クライアントが送った金額は使わない。

パスに末尾のスラッシュは付けない。成功も失敗もボディは `{ "code", "message", "data" }`。`Content-Type` は `application/json; charset=UTF-8`。画像アップロードのリクエストだけ `multipart/form-data`。

---

## 1. 共通

### 1.1 認証

| 呼び出し側 | 付け方 |
| --- | --- |
| 顧客 | メニュー取得・テーブル状態取得・利用開始を除き、ヘッダー `X-Session-Token`。Cookie も CSRF も使わない |
| 店舗 | `/api/admin/**` はログインセッションが必要。例外は `POST /api/admin/auth/login`。状態を変えるメソッドはヘッダー `X-XSRF-TOKEN` |

セッショントークンは顧客向けレスポンスにだけ出す。顧客 API でトークンが無い、または存在しないときは `UNAUTHORIZED`。セッションが `OPEN` でないときは `SESSION_CLOSED`。店舗 API の未ログインは `UNAUTHORIZED`、CSRF の不一致は `FORBIDDEN`。この 4 つは各 API に繰り返さない。

トークンの形式、Cookie 名、ロックとセッション有効期限の方式は技術設計書の「8. 認証・認可」。ロックと有効期限の数値は US-10。

### 1.2 入力制約

| 対象 | 制約 |
| --- | --- |
| `guestCount` | 整数。範囲は US-01 |
| カートの `quantity` | 整数 1〜20。加算後も 20 以下 |
| 取消の `quantity` | 整数。1 以上、その明細の有効数量以下 |
| パスワード | 文字数の下限は US-11。バイト上限は技術設計書 8.1。確認用の再入力は送らない |
| カテゴリ名 | 前後の空白を除いて 1〜30 文字 |
| 商品名 | 前後の空白を除いて 1〜50 文字 |
| `description` | 省略可。500 文字以下。空文字は `null` |
| テーブル名 | 前後の空白を除いて 1〜30 文字。未削除のテーブル同士で一意 |
| `price` | 整数 0〜999999 |
| 商品画像 | JPEG、PNG、WebP。2MB 以下 |
| 呼び出し履歴 | 新しい順に 20 件 |
| 統計の `from` / `to` | `YYYY-MM-DD`。`from` ≦ `to`。`Asia/Tokyo` の日付 |
| 注文一覧の `date` | `YYYY-MM-DD`。`Asia/Tokyo` の日付。今日の 6 日前〜今日 |

空白を除いた結果が空なら `VALIDATION_ERROR`。

文字数は Unicode の文字（コードポイント）で数える。絵文字などのサロゲートペアも 1 文字とし、DB の `VARCHAR` の文字数と一致させる。

### 1.3 失敗時の `data`

コードと HTTP ステータスは技術設計書 9.2。失敗時の `data` は原則 `null`。次だけ中身がある。

`VALIDATION_ERROR`：

| 名前 | 型 | 説明 |
| --- | --- | --- |
| fields | array | 1 件以上 |
| fields[].field | string | フィールド名 |
| fields[].message | string | その項目の説明 |

```json
{
  "code": "VALIDATION_ERROR",
  "message": "入力内容を確認してください",
  "data": {
    "fields": [
      { "field": "guestCount", "message": "人数を確認してください" }
    ]
  }
}
```

`DISH_UNAVAILABLE`：

| 名前 | 型 | 説明 |
| --- | --- | --- |
| dishes | array | 拒んだ商品。該当はすべて返す |
| dishes[].dishId | integer | |
| dishes[].dishName | string | |
| dishes[].soldOut | boolean | |
| dishes[].visible | boolean | |
| dishes[].deleted | boolean | |

`LOGIN_LOCKED`：

| 名前 | 型 | 説明 |
| --- | --- | --- |
| lockedUntil | string | この日時までログインできない |

---

## 2. 共通オブジェクト

各 API で「`data` はカート」と書いたときは、この節の形をそのまま返す。

### 2.1 顧客向けセッション

| 名前 | 型 | 空 | 説明 |
| --- | --- | --- | --- |
| sessionToken | string | — | 以降の `X-Session-Token` に付ける |
| tableName | string | — | |
| guestCount | integer | — | |
| displayStatus | string | — | `IN_USE` または `CHECKOUT_REQUESTED` |
| checkoutRequested | boolean | — | |
| startedAt | string | — | |

`result`（`START` または `JOIN`）は利用開始 API だけに付く。

### 2.2 顧客向けメニューの商品

| 名前 | 型 | 空 | 説明 |
| --- | --- | --- | --- |
| dishId | integer | — | |
| name | string | — | |
| price | integer | — | 現在の税込価格 |
| description | string | null | |
| imageUrl | string | null | `/images/` で始まるパス |
| soldOut | boolean | — | |
| sortOrder | integer | — | 小さい順 |

非表示と論理削除の商品は含めない。

### 2.3 カート

| 名前 | 型 | 空 | 説明 |
| --- | --- | --- | --- |
| items | array | — | 追加した順 |
| items[].dishId | integer | — | |
| items[].dishName | string | — | 現在の商品名 |
| items[].price | integer | — | 現在の税込価格 |
| items[].imageUrl | string | null | |
| items[].quantity | integer | — | |
| items[].subtotal | integer | — | `price × quantity` |
| items[].soldOut | boolean | — | |
| items[].visible | boolean | — | |
| items[].deleted | boolean | — | |
| totalAmount | integer | — | `subtotal` の合計。空なら 0 |
| taxAmount | integer | — | 計算式は US-16 |

```json
{
  "items": [
    {
      "dishId": 11,
      "dishName": "三日月バーガー",
      "price": 980,
      "imageUrl": "/images/crescent-burger.webp",
      "quantity": 1,
      "subtotal": 980,
      "soldOut": false,
      "visible": true,
      "deleted": false
    }
  ],
  "totalAmount": 980,
  "taxAmount": 89
}
```

### 2.4 注文明細

| 名前 | 型 | 空 | 説明 |
| --- | --- | --- | --- |
| orderItemId | integer | — | 取消 API のパスに使う |
| dishId | integer | — | |
| dishName | string | — | 注文時点の名前 |
| unitPrice | integer | — | 注文時点の税込単価 |
| quantity | integer | — | |
| cancelledQuantity | integer | — | 初期値 0 |
| effectiveQuantity | integer | — | `quantity - cancelledQuantity` |
| amount | integer | — | `unitPrice × effectiveQuantity` |

### 2.5 注文

| 名前 | 型 | 空 | 説明 |
| --- | --- | --- | --- |
| orderId | integer | — | |
| orderedAt | string | — | |
| items | array | — | 「2.4」 |

店舗向けには次を足す。

| 名前 | 型 | 空 | 説明 |
| --- | --- | --- | --- |
| sessionId | integer | — | |
| sessionStatus | string | — | `OPEN` / `PAID` / `FORCE_CLOSED` |
| tableId | integer | — | |
| tableName | string | — | |

```json
{
  "orderId": 501,
  "orderedAt": "2026-11-27T19:42:00+09:00",
  "sessionId": 30,
  "sessionStatus": "OPEN",
  "tableId": 1,
  "tableName": "A-1",
  "items": [
    {
      "orderItemId": 9001,
      "dishId": 11,
      "dishName": "三日月バーガー",
      "unitPrice": 980,
      "quantity": 2,
      "cancelledQuantity": 0,
      "effectiveQuantity": 2,
      "amount": 1960
    }
  ]
}
```

顧客向けの注文からは `sessionId`、`sessionStatus`、`tableId`、`tableName` を除く。

### 2.6 ダッシュボードのテーブル

| 名前 | 型 | 空 | 説明 |
| --- | --- | --- | --- |
| tableId | integer | — | |
| tableName | string | — | |
| displayStatus | string | — | `VACANT` / `IN_USE` / `CHECKOUT_REQUESTED` |
| sessionId | integer | null | `OPEN` のセッション。空席は `null` |
| guestCount | integer | null | 空席は `null` |
| startedAt | string | null | 空席は `null`。経過時間のフィールドは無い |
| checkoutRequested | boolean | — | 空席は `false` |
| totalAmount | integer | — | 確定済み明細の合計。カートは含まない。空席は 0 |
| lastClosedSessionId | integer | null | 最後に終了したセッション。無ければ `null` |

論理削除したテーブルは返さない。並びは `tableName` の昇順。

### 2.7 呼び出し

| 名前 | 型 | 空 | 説明 |
| --- | --- | --- | --- |
| callId | integer | — | |
| callType | string | — | `STAFF` / `WATER` / `CHECKOUT` |
| calledAt | string | — | |

店舗向けには `tableId`、`tableName`、`sessionId`（いずれも integer）を足す。

```json
{
  "callId": 70,
  "tableId": 1,
  "tableName": "A-1",
  "sessionId": 30,
  "callType": "CHECKOUT",
  "calledAt": "2026-11-27T20:05:00+09:00"
}
```

顧客向けからは `tableId`、`tableName`、`sessionId` を除く。

### 2.8 店舗向けの商品

| 名前 | 型 | 空 | 説明 |
| --- | --- | --- | --- |
| dishId | integer | — | |
| categoryId | integer | — | |
| categoryName | string | — | |
| name | string | — | |
| price | integer | — | |
| description | string | null | |
| imageUrl | string | null | |
| sortOrder | integer | — | |
| visible | boolean | — | |
| soldOut | boolean | — | |

### 2.9 店舗向けのテーブル

| 名前 | 型 | 空 | 説明 |
| --- | --- | --- | --- |
| tableId | integer | — | |
| tableName | string | — | |
| tableToken | string | — | |
| entryPath | string | — | `/t/{tableToken}` |
| displayStatus | string | — | `VACANT` / `IN_USE` / `CHECKOUT_REQUESTED` |

---

## 4. 顧客 API

ベースパスは `/api/customer`。認証欄の「トークン」は `X-Session-Token`。成功の HTTP ステータスは、書いたもの以外 200。`message` は `OK`。

### 4.1 テーブルの状態を取得する

`GET /tables/{tableToken}`　認証不要　F-C-01

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| tableToken | path | string | はい | QR コードの URL に含まれるトークン |

`data`：

| 名前 | 型 | 説明 |
| --- | --- | --- |
| tableName | string | |
| displayStatus | string | `VACANT` / `IN_USE` / `CHECKOUT_REQUESTED` |

```json
{
  "code": "SUCCESS",
  "message": "OK",
  "data": { "tableName": "A-1", "displayStatus": "VACANT" }
}
```

失敗：`INVALID_TABLE_TOKEN`

### 4.2 利用を開始する、または参加する

`POST /tables/{tableToken}/session`　認証不要　成功 200　F-C-02

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| tableToken | path | string | はい | |
| guestCount | body | integer | 空席のときだけ | 範囲は US-01。利用中・会計待ちでは無視する |

`data` は「2.1」に次を足す。

| 名前 | 型 | 説明 |
| --- | --- | --- |
| result | string | `START`（新規）または `JOIN`（既存への参加） |

```json
{
  "code": "SUCCESS",
  "message": "利用を開始しました",
  "data": {
    "sessionToken": "k7Qf3nP0sR8uW2yZ4aB6cD",
    "tableName": "A-1",
    "guestCount": 2,
    "displayStatus": "IN_USE",
    "checkoutRequested": false,
    "startedAt": "2026-11-27T19:30:00+09:00",
    "result": "START"
  }
}
```

`JOIN` のとき `message` は `利用に参加しました`。失敗：`VALIDATION_ERROR`、`INVALID_TABLE_TOKEN`

### 4.3 現在の利用セッションを取得する

`GET /session`　トークン　F-C-09

リクエストはヘッダーだけ。`data` は「2.1」。`result` は返さない。

### 4.4 メニューを取得する

`GET /menu`　認証不要　F-C-03

リクエストは無い。`data`：

| 名前 | 型 | 説明 |
| --- | --- | --- |
| categories | array | 表示できる商品が無いカテゴリは含めない |
| categories[].categoryId | integer | |
| categories[].name | string | |
| categories[].sortOrder | integer | この昇順 |
| categories[].dishes | array | 「2.2」。`sortOrder`、同じなら `dishId` の昇順 |

```json
{
  "code": "SUCCESS",
  "message": "OK",
  "data": {
    "categories": [
      {
        "categoryId": 1,
        "name": "バーガー",
        "sortOrder": 1,
        "dishes": [
          {
            "dishId": 11,
            "name": "三日月バーガー",
            "price": 980,
            "description": "粗びきパティにチェダーチーズと三日月ソース。",
            "imageUrl": "/images/crescent-burger.webp",
            "soldOut": false,
            "sortOrder": 1
          }
        ]
      }
    ]
  }
}
```

### 4.5 カートを取得する

`GET /cart`　トークン　F-C-04

`data` は「2.3」。

### 4.6 カートに商品を追加する

`POST /cart/items`　トークン　F-C-04

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| dishId | body | integer | はい | |
| quantity | body | integer | はい | 今回足す数量。1〜20 |

同じ商品があれば数量を加算する。`data` は更新後の「2.3」。失敗：`VALIDATION_ERROR`、`DISH_UNAVAILABLE`

### 4.7 カートの数量を変更する

`PATCH /cart/items/{dishId}`　トークン　F-C-04

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| dishId | path | integer | はい | |
| quantity | body | integer | はい | 変更後の数量。1〜20 |

`data` は更新後の「2.3」。失敗：`VALIDATION_ERROR`、`NOT_FOUND`（カートに無い）

### 4.8 カートから商品を削除する

`DELETE /cart/items/{dishId}`　トークン　F-C-04

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| dishId | path | integer | はい | |

`data` は更新後の「2.3」。失敗：`NOT_FOUND`

### 4.9 注文を確定する

`POST /orders`　トークン　成功 201　F-C-05、F-C-06

ボディは無い。`data`：

| 名前 | 型 | 説明 |
| --- | --- | --- |
| order | object | 「2.5」の顧客向け |
| totalAmount | integer | このセッションの確定済み合計 |
| taxAmount | integer | 計算式は US-16 |
| checkoutRequested | boolean | 成功時は `false` |

```json
{
  "code": "SUCCESS",
  "message": "ご注文を承りました",
  "data": {
    "order": {
      "orderId": 501,
      "orderedAt": "2026-11-27T19:42:00+09:00",
      "items": [
        {
          "orderItemId": 9001,
          "dishId": 11,
          "dishName": "三日月バーガー",
          "unitPrice": 980,
          "quantity": 2,
          "cancelledQuantity": 0,
          "effectiveQuantity": 2,
          "amount": 1960
        }
      ]
    },
    "totalAmount": 1960,
    "taxAmount": 178,
    "checkoutRequested": false
  }
}
```

失敗：`CART_EMPTY`、`DISH_UNAVAILABLE`

### 4.10 注文履歴を取得する

`GET /orders`　トークン　F-C-07

このセッションの注文だけ。`orderedAt` の昇順。`data`：

| 名前 | 型 | 説明 |
| --- | --- | --- |
| orders | array | 「2.5」の顧客向け。0 件なら `[]` |
| totalAmount | integer | `amount` の合計 |
| taxAmount | integer | 計算式は US-16 |

### 4.11 店員を呼び出す

`POST /calls`　トークン　成功 201　F-C-08

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| callType | body | string | はい | `STAFF` / `WATER` / `CHECKOUT` |

`data` は「2.7」の顧客向け。`message` は `店員が伺います`。失敗：`VALIDATION_ERROR`、`CALL_TOO_FREQUENT`

---

## 5. 店舗 API

ベースパスは `/api/admin`。認証は「1.1」。成功の HTTP ステータスは、書いたもの以外 200。`message` の既定は `OK`。変えるものだけ書く。

### 5.1 ログインする

`POST /auth/login`　ログイン不要。CSRF は必要　F-S-01

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| password | body | string | はい | 平文。ログに出さない |

`data`：`loggedIn`（boolean、`true`）。`message` は `ログインしました`。

```json
{
  "code": "SUCCESS",
  "message": "ログインしました",
  "data": { "loggedIn": true }
}
```

失敗：`VALIDATION_ERROR`、`INVALID_PASSWORD`、`LOGIN_LOCKED`

### 5.2 ログアウトする

`POST /auth/logout`　F-S-01

リクエストは Cookie と CSRF だけ。`data` は `null`。`message` は `ログアウトしました`。

### 5.3 ログイン状態を確認する

`GET /auth/me`　F-S-01

ログイン済みの `data` は `{ "loggedIn": true }`。未ログインでも、CSRF Cookie を受け取るために呼んでよい。そのときは `UNAUTHORIZED`。

### 5.4 パスワードを変更する

`PUT /auth/password`　F-S-02

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| currentPassword | body | string | はい | |
| newPassword | body | string | はい | 「1.2」 |

`data` は `null`。`message` は `パスワードを変更しました`。失敗：`INVALID_PASSWORD`、`VALIDATION_ERROR`、`LOGIN_LOCKED`

### 5.5 ダッシュボードを取得する

`GET /dashboard`　F-S-03、F-S-06

`data`：

| 名前 | 型 | 説明 |
| --- | --- | --- |
| tables | array | 「2.6」 |
| recentCalls | array | 「2.7」の店舗向け。新しい順、最大 20 件 |

### 5.6 日付を指定して注文一覧を取得する

`GET /orders`　F-S-04

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| date | query | string | いいえ | `YYYY-MM-DD`。`Asia/Tokyo` の日付。省略時は今日。今日を含む直近 7 日間（今日の 6 日前〜今日）に限る |

`orderedAt` が `date` の 0 時以上、翌日 0 時未満の注文。新しい順。ページングはしない。注文データは削除せず、7 日間の制限は一覧で表示する範囲だけに適用する。形式違い・範囲外は `VALIDATION_ERROR`（`field` は `date`）。`data` は `{ "orders": [ 「2.5」の店舗向け ] }`。

### 5.7 注文明細を取り消す

`POST /order-items/{orderItemId}/cancel`　F-S-05

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| orderItemId | path | integer | はい | |
| quantity | body | integer | はい | 今回取り消す数量。`cancelledQuantity` に足す |

`data`：

| 名前 | 型 | 説明 |
| --- | --- | --- |
| orderItemId | integer | |
| orderId | integer | |
| sessionId | integer | |
| cancelledQuantity | integer | 足した後 |
| effectiveQuantity | integer | |
| amount | integer | この明細の残額 |
| totalAmount | integer | セッションの税込合計 |
| taxAmount | integer | |

`message` は `注文を取り消しました`。失敗：`VALIDATION_ERROR`、`NOT_FOUND`、`ALREADY_CLOSED`

### 5.8 利用セッションの明細を取得する

`GET /sessions/{sessionId}`　F-S-07、F-S-14、F-S-17

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| sessionId | path | integer | はい | 終了済みも取得できる |

`data`：

| 名前 | 型 | 空 | 説明 |
| --- | --- | --- | --- |
| sessionId | integer | — | |
| tableId | integer | — | |
| tableName | string | — | |
| storeName | string | — | 設定 `app.store-name` |
| guestCount | integer | — | |
| status | string | — | このセッションの `OPEN` / `PAID` / `FORCE_CLOSED` |
| displayStatus | string | — | テーブルの現在の表示状態 |
| checkoutRequested | boolean | — | |
| startedAt | string | — | |
| closedAt | string | null | 利用中は `null` |
| orders | array | — | 「2.5」の顧客向け。`orderedAt` の昇順 |
| totalAmount | integer | — | |
| taxAmount | integer | — | |
| canReopen | boolean | — | このセッションが最後の終了済みであり、テーブルに `OPEN` が無く、テーブルが論理削除されていないとき `true` |

```json
{
  "code": "SUCCESS",
  "message": "OK",
  "data": {
    "sessionId": 30,
    "tableId": 1,
    "tableName": "A-1",
    "storeName": "三日月ハンバーガー",
    "guestCount": 2,
    "status": "OPEN",
    "displayStatus": "CHECKOUT_REQUESTED",
    "checkoutRequested": true,
    "startedAt": "2026-11-27T19:30:00+09:00",
    "closedAt": null,
    "orders": [],
    "totalAmount": 1960,
    "taxAmount": 178,
    "canReopen": false
  }
}
```

`orders` の要素は「2.5」の顧客向け。失敗：`NOT_FOUND`

### 5.9 会計済みにする

`POST /sessions/{sessionId}/checkout`　F-S-07

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| sessionId | path | integer | はい | |

ボディは無い。`data`：

| 名前 | 型 | 説明 |
| --- | --- | --- |
| sessionId | integer | |
| status | string | `PAID` |
| closedAt | string | |

`message` は `会計済みにしました`。失敗：`NOT_FOUND`、`ALREADY_CLOSED`

### 5.10 強制クローズする

`POST /sessions/{sessionId}/force-close`　F-S-08

パスは「5.9」と同じ。ボディは無い。`data` も「5.9」と同じで、`status` は `FORCE_CLOSED`。`message` は `利用を終了しました`。失敗は「5.9」と同じ。

### 5.11 直前の利用を再開する

`POST /tables/{tableId}/reopen-last-session`　F-S-17

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| tableId | path | integer | はい | |

ボディは無い。`data`：

| 名前 | 型 | 空 | 説明 |
| --- | --- | --- | --- |
| sessionId | integer | — | 再開したセッション |
| tableId | integer | — | |
| tableName | string | — | |
| guestCount | integer | — | |
| status | string | — | `OPEN` |
| checkoutRequested | boolean | — | `false` |
| startedAt | string | — | |
| closedAt | string | null | `null` |

論理削除したテーブルのセッションは再開できない（`REOPEN_NOT_ALLOWED`）。

`message` は `利用を再開しました`。失敗：`NOT_FOUND`、`REOPEN_NOT_ALLOWED`

### 5.12 カテゴリ一覧を取得する

`GET /categories`　F-S-09

論理削除は返さない。`sortOrder` の昇順。`data`：

| 名前 | 型 | 説明 |
| --- | --- | --- |
| categories | array | |
| categories[].categoryId | integer | |
| categories[].name | string | |
| categories[].sortOrder | integer | |
| categories[].dishCount | integer | 論理削除されていない商品数 |

### 5.13 カテゴリを追加する

`POST /categories`　成功 201　F-S-09

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| name | body | string | はい | 1〜30 文字 |

`data` は「5.12」の 1 件。`sortOrder` は既存の最大 + 1（無ければ 1）。`dishCount` は 0。`message` は `カテゴリを追加しました`。失敗：`VALIDATION_ERROR`

### 5.14 カテゴリを更新する

`PUT /categories/{categoryId}`　F-S-09

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| categoryId | path | integer | はい | |
| name | body | string | はい | 1〜30 文字 |

`data` は「5.12」の 1 件。表示順は変わらない。`message` は `更新しました`。失敗：`VALIDATION_ERROR`、`NOT_FOUND`

### 5.15 カテゴリを削除する

`DELETE /categories/{categoryId}`　F-S-09

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| categoryId | path | integer | はい | |

論理削除。`data` は `null`。`message` は `削除しました`。失敗：`NOT_FOUND`、`CATEGORY_HAS_DISHES`

### 5.16 カテゴリの表示順を一括更新する

`PUT /categories/sort-order`　F-S-09

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| categoryIds | body | integer の配列 | はい | 先頭から `sortOrder` を 1、2、3… とする。全カテゴリを 1 回ずつ含む |

```json
{ "categoryIds": [3, 1, 2] }
```

`data` は「5.12」と同じ。`message` は `表示順を更新しました`。失敗：`VALIDATION_ERROR`

### 5.17 商品一覧を取得する

`GET /dishes`　F-S-10

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| categoryId | query | integer | いいえ | 省略すると全カテゴリ |

論理削除は返さない。並びはカテゴリの `sortOrder`、商品の `sortOrder`、`dishId`。`data` は `{ "dishes": [ 「2.8」 ] }`。失敗：`VALIDATION_ERROR`、`NOT_FOUND`（指定カテゴリが無い）

### 5.18 商品を追加する

`POST /dishes`　成功 201　F-S-10

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| categoryId | body | integer | はい | |
| name | body | string | はい | 1〜50 文字 |
| price | body | integer | はい | 0〜999999 |
| description | body | string | いいえ | |
| imageUrl | body | string | いいえ | `/images/` で始まるパス。省略は `null` |
| sortOrder | body | integer | いいえ | 0 以上。省略時はそのカテゴリの最大 + 1 |
| visible | body | boolean | いいえ | 省略時は `true` |

`soldOut` は送っても無視し、初期値は `false`。`data` は「2.8」の 1 件。`message` は `商品を追加しました`。失敗：`VALIDATION_ERROR`、`NOT_FOUND`

### 5.19 商品を更新する

`PUT /dishes/{dishId}`　F-S-10

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| dishId | path | integer | はい | |
| categoryId | body | integer | はい | |
| name | body | string | はい | |
| price | body | integer | はい | |
| description | body | string | いいえ | |
| imageUrl | body | string | いいえ | `null` で画像を外す |
| sortOrder | body | integer | はい | 0 以上 |

`visible` と `soldOut` は送っても無視する。`data` は「2.8」の 1 件。`message` は `更新しました`。失敗：`VALIDATION_ERROR`、`NOT_FOUND`

### 5.20 商品を削除する

`DELETE /dishes/{dishId}`　F-S-10

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| dishId | path | integer | はい | |

論理削除。`data` は `null`。`message` は `削除しました`。失敗：`NOT_FOUND`

### 5.21 表示／非表示を切り替える

`PATCH /dishes/{dishId}/visibility`　F-S-10

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| dishId | path | integer | はい | |
| visible | body | boolean | はい | |

`data` は `{ "dishId", "visible" }`。`message` は `表示設定を更新しました`。失敗：`VALIDATION_ERROR`、`NOT_FOUND`

### 5.22 売り切れを切り替える

`PATCH /dishes/{dishId}/sold-out`　F-S-10

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| dishId | path | integer | はい | |
| soldOut | body | boolean | はい | |

`data` は `{ "dishId", "soldOut" }`。`message` は `売り切れ設定を更新しました`。失敗：`VALIDATION_ERROR`、`NOT_FOUND`

### 5.23 商品画像をアップロードする

`POST /images`　成功 201　F-S-10

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| file | form | file | はい | 「1.2」の画像制約 |

`data` は `{ "imageUrl": "/images/..." }`。過大・形式違いは `VALIDATION_ERROR`（400）。

### 5.24 テーブル一覧を取得する

`GET /tables`　F-S-11、F-S-12

論理削除は返さない。`tableName` の昇順。`data` は `{ "tables": [ 「2.9」 ] }`。

### 5.25 テーブルを追加する

`POST /tables`　成功 201　F-S-11

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| name | body | string | はい | 1〜30 文字。トークンはサーバーが発行する |

`data` は「2.9」の 1 件。`displayStatus` は `VACANT`。`message` は `テーブルを追加しました`。同名は `VALIDATION_ERROR`（`fields[].message` は `同じ名前のテーブルがすでにあります`）。

### 5.26 テーブルを更新する

`PUT /tables/{tableId}`　F-S-11

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| tableId | path | integer | はい | |
| name | body | string | はい | 1〜30 文字。トークンは変えない |

`data` は「2.9」の 1 件。`message` は `更新しました`。失敗：`VALIDATION_ERROR`、`NOT_FOUND`

### 5.27 テーブルを削除する

`DELETE /tables/{tableId}`　F-S-11

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| tableId | path | integer | はい | |

論理削除。`data` は `null`。`message` は `削除しました`。失敗：`NOT_FOUND`、`TABLE_IN_USE`

### 5.28 テーブルトークンを再発行する

`POST /tables/{tableId}/regenerate-token`　F-S-12

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| tableId | path | integer | はい | |

ボディは無い。`data` は `tableId`、`tableName`、`tableToken`、`entryPath`。`message` は `QR コードを再発行しました`。失敗：`NOT_FOUND`、`TABLE_IN_USE`（利用中・会計待ちのテーブル）

### 5.29 売上の合計を取得する

`GET /stats/summary`　F-S-15

| 名前 | 位置 | 型 | 必須 | 説明 |
| --- | --- | --- | --- | --- |
| from | query | string | はい | `YYYY-MM-DD`。この日の 0 時を含む |
| to | query | string | はい | `YYYY-MM-DD`。この日の終わりまで。`from` 以上 |

対象は `status = PAID` かつ `closedAt` が期間内のセッション。今日・今週・今月の日付は画面が計算する。今週は月曜から今日まで、今月は 1 日から今日まで。

`data`：

| 名前 | 型 | 説明 |
| --- | --- | --- |
| from | string | |
| to | string | |
| totalSales | integer | 無ければ 0 |
| sessionCount | integer | 無ければ 0 |
| guestTotal | integer | 無ければ 0 |
| averageSpendPerGuest | integer | 計算式は US-27 |

失敗：`VALIDATION_ERROR`

### 5.30 人気商品を取得する

`GET /stats/popular-dishes`　F-S-15

クエリは「5.29」と同じ。`dishId` ごとに、有効数量と金額を集計する。`dishName` はその期間で最も新しい明細の名前。各配列の件数の上限は US-28。同数は金額の降順、それでも同じなら `dishName` の昇順。

`data`：

| 名前 | 型 | 説明 |
| --- | --- | --- |
| byQuantity | array | 数量の降順 |
| byAmount | array | 金額の降順 |
| byQuantity[].rank / byAmount[].rank | integer | 1 から |
| byQuantity[].dishId / byAmount[].dishId | integer | |
| byQuantity[].dishName / byAmount[].dishName | string | |
| byQuantity[].quantity / byAmount[].quantity | integer | |
| byQuantity[].amount / byAmount[].amount | integer | |

対象が無いときは両方 `[]`。失敗は「5.29」と同じ。

### 5.31 時間帯別売上を取得する

`GET /stats/hourly`　F-S-16

クエリと対象は「5.29」と同じ。時刻は `closedAt` の時（0〜23）。

`data`：

| 名前 | 型 | 説明 |
| --- | --- | --- |
| from | string | |
| to | string | |
| hours | array | 24 件。`hour` は 0〜23 |
| hours[].hour | integer | |
| hours[].totalSales | integer | 無ければ 0 |
| hours[].sessionCount | integer | 無ければ 0 |

失敗は「5.29」と同じ。

---

## 6. WebSocket

接続と送るタイミングは技術設計書第 10 章。本書は `data` の形だけを書く。メッセージは `{ "type", "data" }`。

| type | トピック | data |
| --- | --- | --- |
| `CART_UPDATED` | 顧客 | 「2.3」 |
| `ORDER_PLACED` | 顧客 | 「4.9」の `data` |
| `ORDER_PLACED` | 店舗 | 「2.5」の店舗向け 1 件 |
| `ORDER_ITEM_CANCELLED` | 顧客 | 「5.7」の `data` |
| `SESSION_CLOSED` | 顧客 | `null` |
| `CALL_CREATED` | 店舗 | 「2.7」の店舗向け 1 件 |
| `TABLE_STATUS_CHANGED` | 店舗 | 「2.6」の 1 件 |
