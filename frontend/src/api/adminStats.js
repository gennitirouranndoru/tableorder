import http from './http'

// 売上統計（API 詳細仕様 5.29〜5.31）。from / to は「2026-11-29」の形で、両日を含む

// data は { from, to, totalSales, sessionCount, guestTotal, averageSpendPerGuest }
export function fetchSalesSummary(from, to) {
  return http.get('/admin/stats/summary', { params: { from, to } })
}

// data は { byQuantity, byAmount }。各要素は { rank, dishId, dishName, quantity, amount }
export function fetchPopularDishes(from, to) {
  return http.get('/admin/stats/popular-dishes', { params: { from, to } })
}

// data は { from, to, hours }。hours は 0〜23 時の 24 件で、各要素は { hour, totalSales, sessionCount }
export function fetchHourlySales(from, to) {
  return http.get('/admin/stats/hourly', { params: { from, to } })
}
