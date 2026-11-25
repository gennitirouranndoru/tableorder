# 進捗

| 項目 | 内容 |
| --- | --- |
| ドキュメント版数 | v0.1 |
| 更新日 | 2026-11-25 |
| 関連ドキュメント | [PRD の画面一覧](../requirements/PRD.md)、[ユーザーストーリー](../requirements/user-stories.md)、[技術設計書](./technical-design.md) |

画面や工程の状態が変わったら、このファイルの表と「記録」を更新する。仕様の正は PRD とユーザーストーリーであり、本書は進捗だけを記録する。

状態は次の 3 つとする。

| 状態 | 意味 |
| --- | --- |
| 完了 | 確認できる成果物がある |
| 着手中 | 一部だけできている |
| 未着手 | まだ作っていない |

---

## 1. いまの工程

HTML プロトタイプ（`prototype/`）。顧客側の静的画面で、レイアウトと画面遷移を確認している。

顧客側プロトタイプは 7 画面中 5 画面が完了。

`███████████░░░░░` 5/7

次に作るのは SC-C-05 注文履歴画面（`prototype/customer/orders.html`）。

---

## 2. プロジェクト全体

| 工程 | 状態 | 内容 |
| --- | --- | --- |
| 開発環境 | 完了 | JDK 21、Maven 3.10、Node.js 22、Git、Docker 上の MySQL 8.4 |
| HTML プロトタイプ（顧客） | 着手中 | 7 画面中 5 画面 |
| HTML プロトタイプ（店舗） | 未着手 | 8 画面 |
| API 詳細仕様 | 未着手 | `docs/development/api-design.md` |
| データベース詳細設計 | 未着手 | `docs/development/database-design.md` |
| バックエンド | 未着手 | Spring Boot |
| フロントエンド実装 | 未着手 | Vue。プロトタイプの画面を Vant・Element Plus で組み直す |
| テストとデプロイ | 未着手 | 自動テスト、GitHub Actions、AWS |

---

## 3. 顧客側プロトタイプ

呼び出し（SC-C-06）は独立した HTML にしない。メニュー、カート、注文履歴の各画面にあるモーダルとする。

| ID | 画面 | 状態 | 成果物 |
| --- | --- | --- | --- |
| SC-C-01 | 人数入力画面 | 完了 | `prototype/customer/guests.html` |
| SC-C-02 | メニュー画面 | 完了 | `prototype/customer/menu.html` |
| SC-C-03 | 商品詳細（モーダル） | 完了 | `menu.html` 内のモーダル |
| SC-C-04 | カート画面 | 完了 | `prototype/customer/cart.html` |
| SC-C-05 | 注文履歴画面 | 未着手 | `prototype/customer/orders.html` を予定 |
| SC-C-06 | 呼び出し（モーダル） | 着手中 | メニューとカートには実装済み。注文履歴にも置く |
| SC-C-07 | エラー・利用終了画面 | 未着手 | `prototype/customer/closed.html` を予定 |

共通の見た目は `prototype/customer/customer.css`。カートの中身はブラウザの `sessionStorage`（キー `tableorder-prototype-cart`）に置いている。

---

## 4. 店舗側プロトタイプ

| ID | 画面 | 状態 | 成果物 |
| --- | --- | --- | --- |
| SC-S-01 | ログイン画面 | 未着手 | `prototype/admin/login.html` を予定 |
| SC-S-02 | ダッシュボード | 未着手 | `prototype/admin/dashboard.html` を予定 |
| SC-S-03 | 注文一覧画面 | 未着手 | `prototype/admin/orders.html` を予定 |
| SC-S-04 | テーブル詳細・会計画面 | 未着手 | `prototype/admin/session.html` を予定 |
| SC-S-05 | メニュー管理画面 | 未着手 | `prototype/admin/menu.html` を予定 |
| SC-S-06 | テーブル管理・QR コード画面 | 未着手 | `prototype/admin/tables.html` を予定 |
| SC-S-07 | 売上統計画面 | 未着手 | `prototype/admin/stats.html` を予定 |
| SC-S-08 | 設定画面 | 未着手 | `prototype/admin/settings.html` を予定 |

---

## 5. 記録

| 日付 | 内容 |
| --- | --- |
| 2026-11-25 | Git を初期化し、ローカル用 MySQL 8.4 の `docker-compose.yml` を追加した。コンテナ `tableorder-mysql` は起動済み |
| 2026-11-25 | 人数入力画面（SC-C-01）を追加した |
| 2026-11-25 | メニュー画面（SC-C-02）、商品詳細モーダル（SC-C-03）、メニュー上の呼び出しモーダル（SC-C-06）を追加した |
| 2026-11-25 | カート画面（SC-C-04）と、カート上の呼び出しモーダル（SC-C-06）を追加した |

---

## 改訂履歴

| 版数 | 日付 | 内容 |
| --- | --- | --- |
| v0.1 | 2026-11-25 | 初版作成。顧客側プロトタイプ 4 画面までを記録 |
