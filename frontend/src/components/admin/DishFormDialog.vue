<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import 'element-plus/es/components/message/style/css'
import { addDish, updateDish, uploadImage } from '../../api/adminMenu'
import { ApiError } from '../../api/http'
import { useAdminLoginExpired } from '../../composables/useAdminLoginExpired'
import { countCharacters } from '../../utils/text'

// 商品の追加・編集ダイアログ（US-20）。メニュー管理（SC-S-05）で使う。
// dish を渡すと編集、渡さないと追加になる。入力の検証はサーバーで行い、項目ごとのエラーを表示する。
// 画像は選んだ時点でアップロードし、返ったパスを保存時に商品の imageUrl として送る。
// 結果は親の画面に知らせる
//   saved：保存に成功した
//   stale：商品やカテゴリが削除済みなど、画面の内容が古かった。親は表示を取り直す

// 画像の制約（API 詳細仕様 1.2）。サーバーでも検証する。送る前に確かめ、大きすぎる画像を送らない
const IMAGE_ACCEPT = 'image/jpeg,image/png,image/webp'
const IMAGE_TYPES = IMAGE_ACCEPT.split(',')
const MAX_IMAGE_BYTES = 2 * 1024 * 1024

const visible = defineModel({ type: Boolean, default: false })

const props = defineProps({
  // 編集する商品（API 詳細仕様 2.8）。追加のときは null
  dish: { type: Object, default: null },
  // 選べるカテゴリ（API 詳細仕様 5.12）
  categories: { type: Array, default: () => [] },
  // 追加のときに最初から選んでおくカテゴリ
  defaultCategoryId: { type: Number, default: null },
})

const emit = defineEmits(['saved', 'stale'])

const handleLoginExpired = useAdminLoginExpired()

const isEdit = computed(() => props.dish !== null)

const form = reactive({
  categoryId: null,
  name: '',
  price: null,
  sortOrder: null,
  description: '',
  imageUrl: null,
  visible: true,
})

// サーバーが返した項目ごとのエラー。キーは API のフィールド名
const fieldErrors = ref({})
const submitting = ref(false)
const uploading = ref(false)

// el-upload の before-upload。形式と大きさを確かめ、問題があれば送らない
function checkImage(file) {
  fieldErrors.value = { ...fieldErrors.value, imageUrl: '' }
  if (!IMAGE_TYPES.includes(file.type)) {
    fieldErrors.value.imageUrl = 'JPEG、PNG、WebP の画像を選択してください'
    return false
  }
  if (file.size > MAX_IMAGE_BYTES) {
    fieldErrors.value.imageUrl = '画像は 2MB 以下にしてください'
    return false
  }
  return true
}

// el-upload の http-request。共通の API 呼び出しでアップロードする
async function upload({ file }) {
  uploading.value = true
  try {
    form.imageUrl = (await uploadImage(file)).imageUrl
  } catch (error) {
    if (error instanceof ApiError && error.code === 'UNAUTHORIZED') {
      visible.value = false
      await handleLoginExpired()
      return
    }
    fieldErrors.value = {
      ...fieldErrors.value,
      imageUrl:
        error instanceof ApiError
          ? (error.data?.fields?.find((field) => field.field === 'file')?.message ?? error.message)
          : String(error),
    }
  } finally {
    uploading.value = false
  }
}

// 値を変えた項目のエラーは消す。残りの項目のエラーは次の保存まで表示する
for (const key of ['imageUrl', 'name', 'categoryId', 'price', 'sortOrder', 'description']) {
  watch(
    () => form[key],
    () => {
      if (fieldErrors.value[key]) {
        fieldErrors.value = { ...fieldErrors.value, [key]: '' }
      }
    },
  )
}

watch(visible, (opened) => {
  if (!opened) {
    return
  }
  fieldErrors.value = {}
  if (props.dish) {
    form.categoryId = props.dish.categoryId
    form.name = props.dish.name
    form.price = props.dish.price
    form.sortOrder = props.dish.sortOrder
    form.description = props.dish.description ?? ''
    form.imageUrl = props.dish.imageUrl
  } else {
    form.categoryId = props.defaultCategoryId
    form.name = ''
    form.price = null
    form.sortOrder = null
    form.description = ''
    form.imageUrl = null
    form.visible = true
  }
})

function buildRequest() {
  const common = {
    categoryId: form.categoryId,
    name: form.name,
    price: form.price,
    description: form.description,
    imageUrl: form.imageUrl,
    sortOrder: form.sortOrder,
  }
  return isEdit.value ? common : { ...common, visible: form.visible }
}

async function submit() {
  if (submitting.value || uploading.value) {
    return
  }
  submitting.value = true
  fieldErrors.value = {}
  try {
    if (isEdit.value) {
      await updateDish(props.dish.dishId, buildRequest())
      ElMessage.success('商品を更新しました')
    } else {
      await addDish(buildRequest())
      ElMessage.success('商品を追加しました')
    }
    visible.value = false
    emit('saved')
  } catch (error) {
    if (error instanceof ApiError && error.code === 'UNAUTHORIZED') {
      visible.value = false
      await handleLoginExpired()
      return
    }
    if (error instanceof ApiError && error.code === 'VALIDATION_ERROR' && error.data?.fields) {
      fieldErrors.value = Object.fromEntries(
        error.data.fields.map((field) => [field.field, field.message]),
      )
    }
    ElMessage.error(error instanceof ApiError ? error.message : String(error))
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
    :title="isEdit ? '商品を編集' : '商品を追加'"
    width="520px"
    :close-on-click-modal="!submitting"
  >
    <el-form label-position="top" @submit.prevent="submit">
      <el-form-item label="商品画像" :error="fieldErrors.imageUrl">
        <el-space alignment="center">
          <el-image
            v-if="form.imageUrl"
            :src="form.imageUrl"
            fit="cover"
            style="width: 96px; height: 96px"
          />
          <el-upload
            :accept="IMAGE_ACCEPT"
            :show-file-list="false"
            :before-upload="checkImage"
            :http-request="upload"
            :disabled="submitting"
          >
            <el-button :loading="uploading">
              {{ form.imageUrl ? '画像を変更' : '画像を選択' }}
            </el-button>
          </el-upload>
          <el-button
            v-if="form.imageUrl"
            text
            :disabled="uploading || submitting"
            @click="form.imageUrl = null"
          >
            画像を外す
          </el-button>
        </el-space>
        <el-text type="info" size="small" style="width: 100%">JPEG・PNG・WebP、2MB 以下</el-text>
      </el-form-item>
      <el-form-item label="商品名" required :error="fieldErrors.name">
        <el-input
          v-model="form.name"
          maxlength="50"
          show-word-limit
          :count-graphemes="countCharacters"
        />
      </el-form-item>
      <el-form-item label="カテゴリ" required :error="fieldErrors.categoryId">
        <el-select v-model="form.categoryId" placeholder="カテゴリを選択">
          <el-option
            v-for="category in categories"
            :key="category.categoryId"
            :label="category.name"
            :value="category.categoryId"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="税込価格（円）" required :error="fieldErrors.price">
        <!-- 範囲外の値を黙って直さず、サーバーのエラーを表示するため min・max は付けない（US-20 受け入れ条件 2） -->
        <el-input-number
          v-model="form.price"
          :step="10"
          :precision="0"
          :value-on-clear="null"
          controls-position="right"
        />
      </el-form-item>
      <el-form-item label="表示順" :required="isEdit" :error="fieldErrors.sortOrder">
        <el-input-number
          v-model="form.sortOrder"
          :min="0"
          :precision="0"
          :value-on-clear="null"
          :placeholder="isEdit ? '' : '最後'"
          controls-position="right"
        />
        <el-text v-if="!isEdit" type="info" size="small" style="margin-left: 12px">
          空欄にするとカテゴリの最後に並びます
        </el-text>
      </el-form-item>
      <el-form-item label="説明" :error="fieldErrors.description">
        <el-input
          v-model="form.description"
          type="textarea"
          :rows="3"
          maxlength="500"
          :count-graphemes="countCharacters"
          show-word-limit
        />
      </el-form-item>
      <el-form-item v-if="!isEdit">
        <el-checkbox v-model="form.visible">顧客側のメニューに表示する</el-checkbox>
      </el-form-item>
    </el-form>
    <el-text v-if="isEdit" type="info" size="small">
      価格を変更しても、確定済みの注文の金額は変わりません。
    </el-text>
    <template #footer>
      <el-button :disabled="submitting" @click="visible = false">キャンセル</el-button>
      <el-button type="primary" :loading="submitting" :disabled="uploading" @click="submit">
        {{ isEdit ? '保存する' : '追加する' }}
      </el-button>
    </template>
  </el-dialog>
</template>
