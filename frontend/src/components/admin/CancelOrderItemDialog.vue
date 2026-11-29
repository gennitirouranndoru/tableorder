<script setup>
import { ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import 'element-plus/es/components/message/style/css'
import { cancelOrderItem } from '../../api/adminOrders'
import { ApiError } from '../../api/http'
import { useAdminLoginExpired } from '../../composables/useAdminLoginExpired'

// 注文明細の取消ダイアログ（US-14）。注文一覧（SC-S-03）とテーブル詳細（SC-S-04）で使う。
// 取り消す数量を選んで確定する。結果は親の画面に知らせる
//   cancelled：取消に成功した。引数は API の data（取消後の明細の数量・金額とセッションの合計）
//   stale：会計済みになった、明細が無いなど、画面の内容が古かった。親は表示を取り直す

const visible = defineModel({ type: Boolean, default: false })

const props = defineProps({
  tableName: { type: String, default: '' },
  // 取り消す注文明細（API 詳細仕様 2.4）。ダイアログを開くときに渡す
  item: { type: Object, default: null },
})

const emit = defineEmits(['cancelled', 'stale'])

const handleLoginExpired = useAdminLoginExpired()

const quantity = ref(1)
const submitting = ref(false)

// 開くたびに数量を 1 に戻す
watch(visible, (opened) => {
  if (opened) {
    quantity.value = 1
  }
})

async function submit() {
  if (submitting.value || !props.item) {
    return
  }
  submitting.value = true
  try {
    const data = await cancelOrderItem(props.item.orderItemId, quantity.value)
    visible.value = false
    ElMessage.success('注文を取り消しました')
    emit('cancelled', data)
  } catch (error) {
    if (error instanceof ApiError && error.code === 'UNAUTHORIZED') {
      visible.value = false
      await handleLoginExpired()
      return
    }
    ElMessage.error(error instanceof ApiError ? error.message : String(error))
    if (error instanceof ApiError && ['ALREADY_CLOSED', 'NOT_FOUND'].includes(error.code)) {
      visible.value = false
      emit('stale')
    }
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <el-dialog
    v-model="visible"
    title="注文を取り消しますか？"
    width="420px"
    :close-on-click-modal="!submitting"
  >
    <template v-if="item">
      <el-text tag="p" style="margin-bottom: 16px">
        {{ tableName }} {{ item.dishName }} × {{ item.effectiveQuantity }}
      </el-text>
      <el-form label-position="top" @submit.prevent="submit">
        <el-form-item label="取り消す数量">
          <el-input-number
            v-model="quantity"
            :min="1"
            :max="item.effectiveQuantity"
            :disabled="item.effectiveQuantity === 1"
            step-strictly
          />
        </el-form-item>
      </el-form>
      <el-text type="info" size="small"
        >取り消した商品はテーブルの合計金額から除外されます。</el-text
      >
    </template>
    <template #footer>
      <el-button :disabled="submitting" @click="visible = false">キャンセル</el-button>
      <el-button type="danger" :loading="submitting" @click="submit">取り消す</el-button>
    </template>
  </el-dialog>
</template>
