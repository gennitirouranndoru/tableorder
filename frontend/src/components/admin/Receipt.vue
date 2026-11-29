<script setup>
import { computed } from 'vue'
import { formatDateTime, formatYen } from '../../utils/format'

// 会計伝票（US-26）。画面のダイアログと印刷・PDF 保存の両方で使う（技術設計書 6.7）。
// 店舗名・テーブル名・日時・人数・商品明細・税込合計・内消費税額をレシート形式で出す

const props = defineProps({
  // 利用セッションの明細（API 詳細仕様 5.8）
  session: { type: Object, required: true },
  // 会計伝票の日時（ISO 8601）
  receiptAt: { type: String, required: true },
})

// 同じ商品で単価も同じものを注文をまたいで 1 行にまとめる（US-26 受け入れ条件 2）。
// 取消された数量は含めず、すべて取り消された商品は出さない。並びは最初に注文した順
const lines = computed(() => {
  const lineByKey = new Map()
  for (const order of props.session.orders) {
    for (const item of order.items) {
      if (item.effectiveQuantity === 0) {
        continue
      }
      const key = `${item.dishId}:${item.unitPrice}`
      const line = lineByKey.get(key)
      if (line) {
        line.quantity += item.effectiveQuantity
        line.amount += item.amount
      } else {
        lineByKey.set(key, {
          key,
          dishName: item.dishName,
          unitPrice: item.unitPrice,
          quantity: item.effectiveQuantity,
          amount: item.amount,
        })
      }
    }
  }
  return [...lineByKey.values()]
})
</script>

<template>
  <article class="receipt">
    <header class="receipt-head">
      <p class="receipt-store">{{ session.storeName }}</p>
      <p>お会計伝票</p>
    </header>

    <dl class="receipt-meta">
      <div>
        <dt>テーブル</dt>
        <dd>{{ session.tableName }}</dd>
      </div>
      <div>
        <dt>日時</dt>
        <dd>{{ formatDateTime(receiptAt) }}</dd>
      </div>
      <div>
        <dt>人数</dt>
        <dd>{{ session.guestCount }}名</dd>
      </div>
    </dl>

    <table class="receipt-items">
      <tbody>
        <tr v-for="line in lines" :key="line.key">
          <td>
            {{ line.dishName }}<br />
            <small>@{{ line.unitPrice.toLocaleString('ja-JP') }} × {{ line.quantity }}</small>
          </td>
          <td class="receipt-number">{{ line.amount.toLocaleString('ja-JP') }}</td>
        </tr>
      </tbody>
    </table>

    <dl class="receipt-total">
      <div class="receipt-total-line">
        <dt>合計（税込）</dt>
        <dd>{{ formatYen(session.totalAmount) }}</dd>
      </div>
      <div>
        <dt>（内消費税 10%）</dt>
        <dd>{{ formatYen(session.taxAmount) }}</dd>
      </div>
    </dl>

    <p class="receipt-foot">ご来店ありがとうございました</p>
  </article>
</template>

<style>
/* レシートの体裁。画面のダイアログと印刷で共通。幅は印刷時に 72mm（80mm の用紙から余白を除いた幅）にする */
.receipt {
  color: #000;
  font-size: 14px;
  line-height: 1.5;
}

.receipt p,
.receipt dl,
.receipt dd {
  margin: 0;
}

.receipt-head {
  text-align: center;
  margin-bottom: 8px;
}

.receipt-store {
  font-size: 18px;
  font-weight: bold;
}

.receipt-meta,
.receipt-total {
  padding: 6px 0;
  border-top: 1px dashed #000;
}

.receipt-meta div,
.receipt-total div {
  display: flex;
  justify-content: space-between;
}

.receipt-items {
  width: 100%;
  border-collapse: collapse;
  border-top: 1px dashed #000;
}

.receipt-items td {
  padding: 4px 0;
  vertical-align: top;
}

.receipt-number {
  text-align: right;
  white-space: nowrap;
}

.receipt-total-line {
  font-size: 16px;
  font-weight: bold;
}

.receipt-foot {
  padding-top: 6px;
  border-top: 1px dashed #000;
  text-align: center;
}

/* 印刷用のコピー（.receipt-print）は画面では表示せず、印刷時はこれだけを出す */
.receipt-print {
  display: none;
}

@media print {
  @page {
    /* CSS では高さを内容に合わせられないため、高さは A4 の長さに固定する（技術設計書 6.7） */
    size: 80mm 297mm;
    margin: 4mm;
  }

  /* この伝票があるときだけ他を隠す。キッチン伝票の印刷用 CSS と同時に読み込まれても互いを隠さないようにする */
  body:has(> .receipt-print) > :not(.receipt-print) {
    display: none !important;
  }

  .receipt-print {
    display: block;
    width: 72mm;
  }

  .receipt-print .receipt {
    font-size: 10pt;
  }
}
</style>
