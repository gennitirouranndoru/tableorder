<script setup>
import { countCharacters } from '../../utils/text'
import QrCodeCard from './QrCodeCard.vue'

// QR コードの印刷用のコピー（US-23 受け入れ条件 2、3）。
// 親が印刷している間だけ body の直下に置く。印刷時は QR コードとテーブル名だけを出す。
// A4 縦に 2 列 × 3 段（1 ページ 6 枚）で並べる

// これより長いテーブル名は文字を小さくし、上限の 30 文字でもカードに収まるようにする。
// 20pt のままだと、絵文字や W のような幅の広い文字が続く名前は 3〜4 行になり、カードからはみ出す
const LONG_NAME_LENGTH = 12

defineProps({
  // [{ tableId, tableName, image }]
  cards: { type: Array, required: true },
})
</script>

<template>
  <div class="qr-code-print">
    <QrCodeCard
      v-for="card in cards"
      :key="card.tableId"
      :class="[
        'qr-code-print-card',
        { 'is-long-name': countCharacters(card.tableName) > LONG_NAME_LENGTH },
      ]"
      :table-name="card.tableName"
      :image="card.image"
    />
  </div>
</template>

<style>
/* 印刷用のコピーは画面では表示せず、印刷時はこれだけを出す */
.qr-code-print {
  display: none;
}

@media print {
  @page {
    size: A4 portrait;
    margin: 10mm;
  }

  body:has(> .qr-code-print) > :not(.qr-code-print) {
    display: none !important;
  }

  /* body の既定の余白があると 3 段（92mm × 3）が A4 の印刷範囲（277mm）に収まらない */
  body:has(> .qr-code-print) {
    margin: 0;
  }

  .qr-code-print {
    display: grid;
    grid-template-columns: 1fr 1fr;
    grid-auto-rows: 92mm;
  }

  /* 長いテーブル名が折り返しても QR コードが上にはみ出さないよう、上から並べる。
     はみ出した場合も隣のカードに重ならないよう切り取る */
  .qr-code-print-card {
    justify-content: flex-start;
    overflow: hidden;
    break-inside: avoid;
  }

  .qr-code-print-card .qr-code-image {
    flex-shrink: 0;
    width: 60mm;
    height: 60mm;
  }

  /* 空白の無い英数字や絵文字の長い名前も、カードの幅で折り返す */
  .qr-code-print-card .qr-code-table-name {
    max-width: 100%;
    font-size: 20pt;
    text-align: center;
    overflow-wrap: anywhere;
  }

  .qr-code-print-card.is-long-name .qr-code-table-name {
    font-size: 14pt;
  }
}
</style>
