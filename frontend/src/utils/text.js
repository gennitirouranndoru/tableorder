// 文字数を Unicode の文字（コードポイント）で数える（API 詳細仕様 1.2）。
// 絵文字などのサロゲートペアも 1 文字とし、サーバーの検証や DB の文字数と一致させる。
// el-input の count-graphemes に渡すと、入力の上限と文字数の表示がこの数え方になる
export function countCharacters(value) {
  return Array.from(value ?? '').length
}
