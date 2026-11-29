import QRCode from 'qrcode'

// QR コードの画像はブラウザで作る（用語集 2）。
// QR コードには、顧客側の入口のドメインに QR コードのパスを付けた URL を入れる。
// ドメインはビルド時の VITE_CUSTOMER_BASE_URL（例：https://order.example.com）。AWS では正式なドメインを設定する。
// 設定が無いとき（ローカル開発）は、今開いている店舗側の画面と同じドメインを使う
const CUSTOMER_BASE_URL = (import.meta.env.VITE_CUSTOMER_BASE_URL ?? '').trim().replace(/\/+$/, '')

export function toEntryUrl(entryPath) {
  return `${CUSTOMER_BASE_URL || window.location.origin}${entryPath}`
}

// QR コードの画像（PNG の data URL）を作る。印刷しても粗くならないよう、大きめに作る
export function createQrCodeImage(entryPath) {
  return QRCode.toDataURL(toEntryUrl(entryPath), { width: 480, margin: 1 })
}
