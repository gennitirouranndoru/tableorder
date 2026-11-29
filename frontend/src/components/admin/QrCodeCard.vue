<script setup>
// テーブル名入りの QR コード 1 枚（US-23）。画面のダイアログと印刷の両方で使う

defineProps({
  tableName: { type: String, required: true },
  // QR コードの画像（data URL）。作っている途中は空文字
  image: { type: String, default: '' },
})
</script>

<template>
  <div class="qr-code-card">
    <img
      v-if="image"
      class="qr-code-image"
      :src="image"
      :alt="`テーブル ${tableName} の QR コード`"
    />
    <div v-else class="qr-code-image" />
    <p class="qr-code-table-name">{{ tableName }}</p>
  </div>
</template>

<style>
.qr-code-card {
  display: flex;
  flex-direction: column;
  align-items: center;
}

.qr-code-image {
  width: 240px;
  height: 240px;
}

.qr-code-table-name {
  margin: 8px 0 0;
  font-size: 24px;
  font-weight: bold;
}
</style>
