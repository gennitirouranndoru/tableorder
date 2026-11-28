-- デモ店舗「三日月ハンバーガー」のカテゴリ・商品・テーブル（技術設計書 7.6）。
-- local とデモ環境でのみ読み込む。本番では読み込まない。
-- 画像は未登録のため image_url は NULL とする。

INSERT INTO categories (id, name, sort_order) VALUES
    (1, 'バーガー', 1),
    (2, 'サイド',   2),
    (3, 'ドリンク', 3),
    (4, 'デザート', 4);

INSERT INTO dishes (category_id, name, price, description, image_url, sort_order, visible, sold_out) VALUES
    (1, '三日月バーガー',   980,  '粗びきパティにチェダーチーズと三日月ソース。ピクルスとレタスを挟みました。', NULL, 1, TRUE,  FALSE),
    (1, 'チーズバーガー',   880,  'とろけるチーズをパティの上に重ねた、定番の一品です。',                     NULL, 2, TRUE,  FALSE),
    (1, 'てりやきバーガー', 920,  '甘辛い照り焼きソースとオニオンを合わせました。',                           NULL, 3, TRUE,  FALSE),
    (1, '月見バーガー',     900,  '半熟卵をのせたバーガーです。',                                             NULL, 4, TRUE,  TRUE),
    (1, '黒ごまバーガー',   1080, '黒ごまバンズの期間限定バーガーです。',                                     NULL, 5, FALSE, FALSE),
    (2, 'ポテト',           380,  '皮付きポテトを黄金色になるまで揚げました。',                               NULL, 1, TRUE,  FALSE),
    (2, '三日月ナゲット',   480,  '5個入り。サクサクの衣で包んだチキンです。',                                NULL, 2, TRUE,  FALSE),
    (3, 'コーラ',           280,  '氷入りのコーラです。',                                                     NULL, 1, TRUE,  FALSE),
    (3, '三日月シェイク',   520,  'バニラアイスを牛乳で溶いた、濃厚なシェイクです。',                         NULL, 2, TRUE,  FALSE),
    (4, 'バニラソフト',     360,  'その場で絞るバニラのソフトクリームです。',                                 NULL, 1, TRUE,  FALSE);

-- デモ用の固定トークン。公開リポジトリに載るため、本番では使わない
INSERT INTO dining_tables (name, table_token) VALUES
    ('A-1',          'd0u29UKTUMaXtcVDBnAgY8'),
    ('A-2',          'XxUqH3ilYomQ4bf5OyKJTs'),
    ('A-3',          'rkFl0W5DaaNhOxmiGMLgRF'),
    ('A-4',          't2bRszDUqkaC0LEz5ZjAqB'),
    ('A-5',          'FkvGBeYO2jCTQuioV6irEx'),
    ('A-6',          '0KajC8eLcVKIxvyqBn88PD'),
    ('カウンター 1', 'QnKY4NajYpVV3qZMJCja8E'),
    ('カウンター 2', 'RLMImcFWGrHYWQtzRXTdBw');
