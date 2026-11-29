<script setup>
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import 'element-plus/es/components/message/style/css'
import { addCategory, updateCategory } from '../../api/adminMenu'
import { ApiError } from '../../api/http'
import { useAdminLoginExpired } from '../../composables/useAdminLoginExpired'
import { countCharacters } from '../../utils/text'

// カテゴリの追加・名前変更ダイアログ（US-19）。メニュー管理（SC-S-05）で使う。
// category を渡すと名前変更、渡さないと追加になる。結果は親の画面に知らせる
//   saved：保存に成功した
//   stale：カテゴリが削除済みなど、画面の内容が古かった。親は表示を取り直す

const visible = defineModel({ type: Boolean, default: false })

const props = defineProps({
  // 名前を変えるカテゴリ（API 詳細仕様 5.12 の 1 件）。追加のときは null
  category: { type: Object, default: null },
})

const emit = defineEmits(['saved', 'stale'])

const handleLoginExpired = useAdminLoginExpired()

const isRename = computed(() => props.category !== null)
const name = ref('')
const nameError = ref('')
const submitting = ref(false)

watch(visible, (opened) => {
  if (opened) {
    name.value = props.category?.name ?? ''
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
      await updateCategory(props.category.categoryId, name.value)
      ElMessage.success('カテゴリ名を変更しました')
    } else {
      await addCategory(name.value)
      ElMessage.success('カテゴリを追加しました')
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
    :title="isRename ? 'カテゴリ名を変更' : 'カテゴリを追加'"
    width="420px"
    :close-on-click-modal="!submitting"
  >
    <el-text tag="p" type="info" style="margin-bottom: 16px">
      {{ isRename ? '表示順は変わりません。' : '追加したカテゴリは一覧の最後に並びます。' }}
    </el-text>
    <el-form label-position="top" @submit.prevent="submit">
      <el-form-item label="カテゴリ名" required :error="nameError">
        <el-input
          v-model="name"
          maxlength="30"
          show-word-limit
          :count-graphemes="countCharacters"
          placeholder="例：セット"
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
