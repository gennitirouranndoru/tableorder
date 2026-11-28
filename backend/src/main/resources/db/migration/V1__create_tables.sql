-- テーブル定義（技術設計書「7. データベース設計」）
-- 文字コードは utf8mb4、照合順序は utf8mb4_0900_ai_ci。
-- トークンは大文字・小文字を区別するため ascii_bin にする。
-- 数値の上限（人数、カートの数量など）は受け入れ条件を正とし、アプリケーションで検証する。

-- 管理者（1 行だけ。id は 1 に固定するため自動採番しない）
CREATE TABLE admin_account (
    id                 BIGINT       NOT NULL,
    password_hash      VARCHAR(100) NOT NULL COMMENT 'BCrypt のハッシュ値',
    failed_login_count INT          NOT NULL DEFAULT 0 COMMENT 'ログインの連続失敗回数',
    locked_until       DATETIME     NULL COMMENT 'この日時までログインできない',
    created_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT ck_admin_account_single_row CHECK (id = 1),
    CONSTRAINT ck_admin_account_failed_login_count CHECK (failed_login_count >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '管理者';

-- カテゴリ
CREATE TABLE categories (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    name       VARCHAR(30) NOT NULL,
    sort_order INT         NOT NULL COMMENT '昇順に表示する',
    deleted    BOOLEAN     NOT NULL DEFAULT FALSE COMMENT '論理削除',
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_categories_deleted_sort_order (deleted, sort_order)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = 'カテゴリ';

-- 商品
CREATE TABLE dishes (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    category_id BIGINT       NOT NULL,
    name        VARCHAR(50)  NOT NULL,
    price       INT          NOT NULL COMMENT '税込価格（円）',
    description VARCHAR(500) NULL,
    image_url   VARCHAR(255) NULL COMMENT '/images/ で始まるパス',
    sort_order  INT          NOT NULL COMMENT '昇順に表示する',
    visible     BOOLEAN      NOT NULL DEFAULT TRUE COMMENT 'FALSE のとき顧客側に表示しない',
    sold_out    BOOLEAN      NOT NULL DEFAULT FALSE COMMENT 'TRUE のときカートに追加できない',
    deleted     BOOLEAN      NOT NULL DEFAULT FALSE COMMENT '論理削除',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_dishes_category_sort_order (category_id, deleted, sort_order),
    CONSTRAINT fk_dishes_category FOREIGN KEY (category_id) REFERENCES categories (id),
    CONSTRAINT ck_dishes_price CHECK (price BETWEEN 0 AND 999999),
    CONSTRAINT ck_dishes_sort_order CHECK (sort_order >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '商品';

-- テーブル（座席）
CREATE TABLE dining_tables (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    name        VARCHAR(30) NOT NULL,
    table_token CHAR(22) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'QR コードの URL に含むトークン。再発行時に更新する',
    deleted     BOOLEAN     NOT NULL DEFAULT FALSE COMMENT '論理削除',
    -- 論理削除されていないテーブルだけ名前を入れ、名前の一意制約に使う
    active_name VARCHAR(30) GENERATED ALWAYS AS (IF(deleted, NULL, name)) STORED,
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_dining_tables_table_token (table_token),
    UNIQUE KEY uk_dining_tables_active_name (active_name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = 'テーブル';

-- 利用セッション
CREATE TABLE table_sessions (
    id                 BIGINT      NOT NULL AUTO_INCREMENT,
    session_token      CHAR(22) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '顧客端末が利用セッションを特定するトークン',
    table_id           BIGINT      NOT NULL,
    guest_count        INT         NOT NULL,
    status             VARCHAR(20) NOT NULL COMMENT 'OPEN / PAID / FORCE_CLOSED',
    checkout_requested BOOLEAN     NOT NULL DEFAULT FALSE COMMENT '会計待ち',
    started_at         DATETIME    NOT NULL,
    closed_at          DATETIME    NULL COMMENT '会計済み・強制クローズにした日時',
    -- OPEN のときだけ table_id を入れ、1 テーブルにつき OPEN を 1 つまでにする
    open_table_id      BIGINT      GENERATED ALWAYS AS (IF(status = 'OPEN', table_id, NULL)) STORED,
    created_at         DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_table_sessions_session_token (session_token),
    UNIQUE KEY uk_table_sessions_open_table_id (open_table_id),
    KEY idx_table_sessions_table_closed_at (table_id, closed_at),
    KEY idx_table_sessions_status_closed_at (status, closed_at),
    CONSTRAINT fk_table_sessions_table FOREIGN KEY (table_id) REFERENCES dining_tables (id),
    CONSTRAINT ck_table_sessions_status CHECK (status IN ('OPEN', 'PAID', 'FORCE_CLOSED')),
    CONSTRAINT ck_table_sessions_guest_count CHECK (guest_count >= 1),
    CONSTRAINT ck_table_sessions_closed_at CHECK ((status = 'OPEN') = (closed_at IS NULL))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '利用セッション';

-- カート明細（利用セッションで共有する）
CREATE TABLE cart_items (
    id         BIGINT   NOT NULL AUTO_INCREMENT,
    session_id BIGINT   NOT NULL,
    dish_id    BIGINT   NOT NULL,
    quantity   INT      NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_cart_items_session_dish (session_id, dish_id),
    KEY idx_cart_items_dish (dish_id),
    CONSTRAINT fk_cart_items_session FOREIGN KEY (session_id) REFERENCES table_sessions (id),
    CONSTRAINT fk_cart_items_dish FOREIGN KEY (dish_id) REFERENCES dishes (id),
    CONSTRAINT ck_cart_items_quantity CHECK (quantity >= 1)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = 'カート明細';

-- 注文（1 回の注文確定で 1 行）
CREATE TABLE orders (
    id         BIGINT   NOT NULL AUTO_INCREMENT,
    session_id BIGINT   NOT NULL,
    ordered_at DATETIME NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_orders_session_ordered_at (session_id, ordered_at),
    KEY idx_orders_ordered_at (ordered_at),
    CONSTRAINT fk_orders_session FOREIGN KEY (session_id) REFERENCES table_sessions (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '注文';

-- 注文明細（注文時点の商品名・単価を保存する）
CREATE TABLE order_items (
    id                 BIGINT      NOT NULL AUTO_INCREMENT,
    order_id           BIGINT      NOT NULL,
    dish_id            BIGINT      NOT NULL,
    dish_name          VARCHAR(50) NOT NULL COMMENT '注文時点の商品名',
    unit_price         INT         NOT NULL COMMENT '注文時点の税込価格（円）',
    quantity           INT         NOT NULL,
    cancelled_quantity INT         NOT NULL DEFAULT 0 COMMENT '有効数量は quantity - cancelled_quantity',
    created_at         DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_order_items_order (order_id),
    KEY idx_order_items_dish (dish_id),
    CONSTRAINT fk_order_items_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT fk_order_items_dish FOREIGN KEY (dish_id) REFERENCES dishes (id),
    CONSTRAINT ck_order_items_unit_price CHECK (unit_price >= 0),
    CONSTRAINT ck_order_items_quantity CHECK (quantity >= 1),
    CONSTRAINT ck_order_items_cancelled_quantity CHECK (cancelled_quantity BETWEEN 0 AND quantity)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '注文明細';

-- 呼び出し
CREATE TABLE staff_calls (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    session_id BIGINT      NOT NULL,
    call_type  VARCHAR(20) NOT NULL COMMENT 'STAFF / WATER / CHECKOUT',
    called_at  DATETIME    NOT NULL,
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_staff_calls_session_type_called_at (session_id, call_type, called_at),
    KEY idx_staff_calls_called_at (called_at),
    CONSTRAINT fk_staff_calls_session FOREIGN KEY (session_id) REFERENCES table_sessions (id),
    CONSTRAINT ck_staff_calls_call_type CHECK (call_type IN ('STAFF', 'WATER', 'CHECKOUT'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '呼び出し';
