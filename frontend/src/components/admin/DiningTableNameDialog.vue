<script setup>
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import 'element-plus/es/components/message/style/css'
import { addTable, updateTable } from '../../api/adminTables'
import { ApiError } from '../../api/http'
import { useAdminLoginExpired } from '../../composables/useAdminLoginExpired'
import { countCharacters } from '../../utils/text'

// テーブルの追加・名前変更ダイアログ（US-22）。テーブル管理（SC-S-06）で使う。
// table を渡すと名前変更、渡さないと追加になる。結果は親の画面に知らせる
//   saved：保存に成功した
//   stale：テーブルが削除済みなど、画面の内容が古かった。親は表示を取り直す

const visible = defineModel({ type: Boolean, default: false })

const props = defineProps({
  // 名前を変えるテーブル（API 詳細仕様 2.9 の 1 件）。追加のときは null
  table: { type: Object, default: null },
})

const emit = defineEmits(['saved', 'stale'])

const handleLoginExpired = useAdminLoginExpired()

const isRename = computed(() => props.table !== null)
const name = ref('')
const nameError = ref('')
const submitting = ref(false)

watch(visible, (opened) => {
  if (opened) {
    name.value = props.table?.tableName ?? ''
    nameError.value = ''
  }
})

// 名前を変えたらエラーを消す
watch(name, () => {
  nameError.value = ''
})

async function submit() {
  if (submitting.value) {
    return
  }
  submitting.value = true
  nameError.value = ''
  try {
    if (isRename.value) {
      await updateTable(props.table.tableId, name.value)
      ElMessage.success('テーブル名を変更しました')
    } else {
      await addTable(name.value)
      ElMessage.success('テーブルを追加しました')
    }
    visible.value = false
    emit('saved')
  } catch (error) {
    if (error instanceof ApiError && error.code === 'UNAUTHORIZED') {
      visible.value = false
      await handleLoginExpired()
      return
    }
    if (error instanceof ApiError && error.code === 'VALIDATION_ERROR') {
      nameError.value = error.data?.fields?.find((field) => field.field === 'name')?.message ?? ''
    }
    if (!nameError.value) {
      ElMessage.error(error instanceof ApiError ? error.message : String(error))
    }
    if (error instanceof ApiError && error.code === 'NOT_FOUND') {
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
    :title="isRename ? 'テーブル名を変更' : 'テーブルを追加'"
    width="420px"
    :close-on-click-modal="!submitting"
  >
    <el-text tag="p" type="info" style="margin-bottom: 16px">
      {{
        isRename
          ? 'QR コードは変わりません。印刷済みの QR コードはそのまま使えます。'
          : '追加すると QR コードが発行され、ダッシュボードに空席として表示されます。'
      }}
    </el-text>
    <el-form label-position="top" @submit.prevent="submit">
      <el-form-item label="テーブル名" required :error="nameError">
        <el-input
          v-model="name"
          maxlength="30"
          :count-graphemes="countCharacters"
          show-word-limit
          placeholder="例：A-7、カウンター 3"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button :disabled="submitting" @click="visible = false">キャンセル</el-button>
      <el-button type="primary" :loading="submitting" @click="submit">
        {{ isRename ? '保存する' : '追加する' }}
      </el-button>
    </template>
  </el-dialog>
</template>
