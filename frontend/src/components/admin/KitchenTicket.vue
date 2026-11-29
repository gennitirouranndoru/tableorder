<script setup>
import { computed } from 'vue'
import { formatTime } from '../../utils/format'

// キッチン伝票（US-25）。印刷・PDF 保存するときだけ表示する（技術設計書 6.7）。
// レシート幅（80mm）で、テーブル名・注文時刻・商品名・数量を出す。取消された商品は出さない

const props = defineProps({
  order: { type: Object, required: true },
})

const printItems = computed(() => props.order.items.filter((item) => item.effectiveQuantity > 0))
</script>

<template>
  <Teleport to="body">
    <section class="kitchen-ticket">
      <h1>{{ order.tableName }}</h1>
      <p>注文時刻 {{ formatTime(order.orderedAt) }}</p>
      <table>
        <tbody>
          <tr v-for="item in printItems" :key="item.orderItemId">
            <td>{{ item.dishName }}</td>
            <td class="quantity">× {{ item.effectiveQuantity }}</td>
          </tr>
        </tbody>
      </table>
    </section>
  </Teleport>
</template>

<style>
/* 画面では表示せず、印刷時はこの伝票だけを出す */
.kitchen-ticket {
  display: none;
}

@media print {
  @page {
    /* CSS では高さを内容に合わせられないため、高さは A4 の長さに固定する（技術設計書 6.7） */
    size: 80mm 297mm;
    margin: 4mm;
  }

  /* この伝票があるときだけ他を隠す。会計伝票の印刷用 CSS と同時に読み込まれても互いを隠さないようにする */
  body:has(> .kitchen-ticket) > :not(.kitchen-ticket) {
    display: none !important;
  }

  .kitchen-ticket {
    display: block;
    width: 72mm;
    font-size: 12pt;
    color: #000;
  }

  .kitchen-ticket h1 {
    margin: 0 0 2mm;
    font-size: 18pt;
  }

  .kitchen-ticket p {
    margin: 0 0 3mm;
  }

  .kitchen-ticket table {
    width: 100%;
    border-collapse: collapse;
    border-top: 1px dashed #000;
  }

  .kitchen-ticket td {
    padding: 1.5mm 0;
    border-bottom: 1px dashed #000;
  }

  .kitchen-ticket .quantity {
    width: 16mm;
    text-align: right;
    white-space: nowrap;
  }
}
</style>
