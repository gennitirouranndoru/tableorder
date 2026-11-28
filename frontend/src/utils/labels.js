// 定数値と画面の表示名の対応（用語集 3、6）。tagType は Element Plus の el-tag の色

export const DISPLAY_STATUSES = {
  VACANT: { label: '空席', tagType: 'info' },
  IN_USE: { label: '利用中', tagType: 'primary' },
  CHECKOUT_REQUESTED: { label: '会計待ち', tagType: 'danger' },
}

export const SESSION_STATUSES = {
  OPEN: { label: '利用中', tagType: 'primary' },
  PAID: { label: '会計済み', tagType: 'info' },
  FORCE_CLOSED: { label: '強制クローズ', tagType: 'danger' },
}

export const CALL_TYPES = {
  STAFF: { label: '店員呼び出し', tagType: 'primary' },
  WATER: { label: 'お水', tagType: 'success' },
  CHECKOUT: { label: 'お会計', tagType: 'warning' },
}
