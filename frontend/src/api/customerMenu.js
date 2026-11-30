import http from './http'

// 顧客側のメニュー取得 API（API 詳細仕様 4.4）。認証不要

// data は { categories }。各カテゴリは { categoryId, name, sortOrder, dishes }（4.4）、
// dishes の各要素は顧客向けメニューの商品（2.2）。表示順に並んだ状態で返る
export function fetchMenu() {
  return http.get('/customer/menu')
}
