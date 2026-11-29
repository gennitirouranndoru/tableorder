<script setup>
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import 'element-plus/es/components/message/style/css'
import 'element-plus/es/components/message-box/style/css'
import { deleteTable, fetchTables, regenerateTableToken } from '../../api/adminTables'
import { ApiError } from '../../api/http'
import DiningTableNameDialog from '../../components/admin/DiningTableNameDialog.vue'
import QrCodeCard from '../../components/admin/QrCodeCard.vue'
import QrCodePrint from '../../components/admin/QrCodePrint.vue'
import { useAdminLoginExpired } from '../../composables/useAdminLoginExpired'
import { DISPLAY_STATUSES } from '../../utils/labels'
import { printDocument } from '../../utils/print'
import { createQrCodeImage, toEntryUrl } from '../../utils/qrCode'

// テーブル管理・QR コード（SC-S-06）。テーブルの追加・名前変更・削除（US-22）、
// テーブル名入りの QR コードの表示と印刷（US-23）、QR コードの再発行（US-24）を行う

const handleLoginExpired = useAdminLoginExpired()

const tables = ref([])
const loading = ref(true)
const loadError = ref('')

// 古いリクエストの結果で新しい結果を上書きしないための番号
let loadSequence = 0

async function loadTables() {
  const sequence = ++loadSequence
  try {
    const data = await fetchTables()
    if (sequence !== loadSequence) {
      return
    }
    tables.value = data.tables
    loadError.value = ''
  } catch (error) {
    if (sequence !== loadSequence) {
      return
    }
    if (!(await handleError(error))) {
      loadError.value = error instanceof ApiError ? error.message : String(error)
    }
  } finally {
    if (sequence === loadSequence) {
      loading.value = false
    }
  }
}

// ログイン期限切れならログイン画面へ移動して true を返す。それ以外は false
async function handleError(error) {
  if (error instanceof ApiError && error.code === 'UNAUTHORIZED') {
    await handleLoginExpired()
    return true
  }
  return false
}

// 一覧の操作が失敗したときの共通処理。エラーを表示し、画面の内容が古ければ取り直す
async function handleActionError(error) {
  if (await handleError(error)) {
    return
  }
  ElMessage.error(error instanceof ApiError ? error.message : String(error))
  if (error instanceof ApiError && error.code === 'NOT_FOUND') {
    loadTables()
  }
}

onMounted(loadTables)

// ---- QR コードの画像 ----

// QR コードのパスごとの画像（data URL）。再発行するとパスが変わるため、新しい画像を作る
const qrImages = reactive({})

async function ensureQrImages(targetTables) {
  await Promise.all(
    targetTables
      .filter((table) => !qrImages[table.entryPath])
      .map(async (table) => {
        qrImages[table.entryPath] = await createQrCodeImage(table.entryPath)
      }),
  )
}

// ---- 追加・名前変更 ----

const nameDialogVisible = ref(false)
// 名前を変えるテーブル。追加のときは null
const editingTable = ref(null)

function openAddTable() {
  editingTable.value = null
  nameDialogVisible.value = true
}

function openRenameTable(table) {
  editingTable.value = table
  nameDialogVisible.value = true
}

// ---- 削除 ----

// 利用中・会計待ちのため操作できない理由を表示する
async function showInUseAlert(title, message) {
  await ElMessageBox.alert(message, title, {
    confirmButtonText: '閉じる',
    type: 'warning',
  }).catch(() => {})
}

function showDeleteBlocked(table, message) {
  return showInUseAlert(`「${table.tableName}」は削除できません`, message)
}

// 利用中・会計待ちのテーブルは削除できないため、理由を表示する（US-22 受け入れ条件 2）。
// 判定はサーバーでも行い、画面が古かった場合はサーバーの理由を表示する
async function confirmDeleteTable(table) {
  if (table.displayStatus !== 'VACANT') {
    await showDeleteBlocked(
      table,
      '利用中のため削除できません。会計または強制クローズで利用を終了してから、もう一度お試しください。',
    )
    return
  }
  try {
    await ElMessageBox.confirm(
      'このテーブルの QR コードは使えなくなります。過去の売上統計には影響しません。',
      `「${table.tableName}」を削除しますか？`,
      {
        confirmButtonText: '削除する',
        cancelButtonText: 'キャンセル',
        confirmButtonType: 'danger',
        type: 'warning',
      },
    )
  } catch {
    return
  }
  try {
    await deleteTable(table.tableId)
    ElMessage.success('テーブルを削除しました')
    loadTables()
  } catch (error) {
    if (error instanceof ApiError && error.code === 'TABLE_IN_USE') {
      loadTables()
      await showDeleteBlocked(table, error.message)
      return
    }
    await handleActionError(error)
  }
}

// ---- QR コードの表示・再発行 ----

const qrDialogVisible = ref(false)
const qrTableId = ref(null)
// 再発行後も一覧の最新の値を表示する
const qrTable = computed(() => tables.value.find((table) => table.tableId === qrTableId.value))
const regenerating = ref(false)

async function openQrDialog(table) {
  qrTableId.value = table.tableId
  qrDialogVisible.value = true
  try {
    await ensureQrImages([table])
  } catch (error) {
    ElMessage.error(`QR コードを作れませんでした：${error}`)
  }
}

function showRegenerateBlocked(table, message) {
  return showInUseAlert(`「${table.tableName}」の QR コードは再発行できません`, message)
}

// 利用中・会計待ちのテーブルは再発行できないため、理由を表示する（US-24 受け入れ条件 2）。
// 判定はサーバーでも行い、画面が古かった場合はサーバーの理由を表示する
async function confirmRegenerate() {
  const table = qrTable.value
  if (!table || regenerating.value) {
    return
  }
  if (table.displayStatus !== 'VACANT') {
    await showRegenerateBlocked(
      table,
      '利用中のため QR コードを再発行できません。会計または強制クローズで利用を終了してから、もう一度お試しください。',
    )
    return
  }
  try {
    await ElMessageBox.confirm(
      'いまテーブルに置いている QR コードは使えなくなります。再発行後に新しい QR コードを印刷して差し替えてください。',
      `「${table.tableName}」の QR コードを再発行しますか？`,
      {
        confirmButtonText: '再発行する',
        cancelButtonText: 'キャンセル',
        confirmButtonType: 'danger',
        type: 'warning',
      },
    )
  } catch {
    return
  }
  regenerating.value = true
  try {
    const data = await regenerateTableToken(table.tableId)
    table.tableName = data.tableName
    table.tableToken = data.tableToken
    table.entryPath = data.entryPath
    ElMessage.success('QR コードを再発行しました')
    await ensureQrImages([table])
  } catch (error) {
    if (error instanceof ApiError && error.code === 'TABLE_IN_USE') {
      loadTables()
      await showRegenerateBlocked(table, error.message)
      return
    }
    if (error instanceof ApiError && error.code === 'NOT_FOUND') {
      qrDialogVisible.value = false
    }
    await handleActionError(error)
  } finally {
    regenerating.value = false
  }
}

// ---- 印刷 ----

// 印刷している間だけ、印刷用のコピーを body の直下に置く。null のときは置かない
const printCards = ref(null)

async function printQrCodes(targetTables, fileName) {
  if (printCards.value) {
    return
  }
  try {
    await ensureQrImages(targetTables)
  } catch (error) {
    ElMessage.error(`QR コードを作れませんでした：${error}`)
    return
  }
  printCards.value = targetTables.map((table) => ({
    tableId: table.tableId,
    tableName: table.tableName,
    image: qrImages[table.entryPath],
  }))
  await nextTick()
  // 画像を読み込み終えてから印刷ダイアログを開き、QR コードが抜けないようにする
  const images = document.querySelectorAll('.qr-code-print img')
  await Promise.all([...images].map((image) => image.decode().catch(() => {})))
  await printDocument(fileName)
  printCards.value = null
}

function printOne() {
  if (qrTable.value) {
    printQrCodes([qrTable.value], `QRコード_${qrTable.value.tableName}`)
  }
}

function printAll() {
  printQrCodes(tables.value, 'QRコード_全テーブル')
}
</script>

<template>
  <el-alert
    v-if="loadError"
    :title="loadError"
    type="error"
    show-icon
    :closable="false"
    style="margin-bottom: 16px"
  >
    <el-button size="small" @click="loadTables">再読み込み</el-button>
  </el-alert>

  <el-card v-loading="loading" shadow="never">
    <template #header>
      <div style="display: flex; align-items: center; justify-content: space-between">
        <el-text tag="b">テーブル（{{ tables.length }} 卓）</el-text>
        <el-space>
          <el-button :disabled="tables.length === 0 || printCards !== null" @click="printAll">
            全テーブルを印刷
          </el-button>
          <el-button type="primary" @click="openAddTable">＋ テーブルを追加</el-button>
        </el-space>
      </div>
    </template>
    <el-text tag="p" type="info" size="small" style="margin-bottom: 8px">
      テーブル名の順に表示します。利用中・会計待ちのテーブルは削除できません。
    </el-text>

    <el-table :data="tables" row-key="tableId" empty-text="テーブルがありません">
      <el-table-column label="テーブル名" prop="tableName" min-width="160" />
      <el-table-column label="状態" width="120">
        <template #default="{ row }">
          <el-tag :type="DISPLAY_STATUSES[row.displayStatus]?.tagType">
            {{ DISPLAY_STATUSES[row.displayStatus]?.label ?? row.displayStatus }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="QR コードのパス" min-width="260">
        <template #default="{ row }">
          <code>{{ row.entryPath }}</code>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="240" align="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openQrDialog(row)">QR コード</el-button>
          <el-button link type="primary" @click="openRenameTable(row)">名前変更</el-button>
          <el-button link type="danger" @click="confirmDeleteTable(row)">削除</el-button>
        </template>
      </el-table-column>
    </el-table>
  </el-card>

  <DiningTableNameDialog
    v-model="nameDialogVisible"
    :table="editingTable"
    @saved="loadTables"
    @stale="loadTables"
  />

  <el-dialog v-model="qrDialogVisible" title="QR コード" width="420px">
    <template v-if="qrTable">
      <QrCodeCard :table-name="qrTable.tableName" :image="qrImages[qrTable.entryPath] ?? ''" />
      <el-text tag="p" type="info" size="small" style="margin-top: 16px; word-break: break-all">
        <code>{{ toEntryUrl(qrTable.entryPath) }}</code>
      </el-text>
    </template>
    <template #footer>
      <div style="display: flex; justify-content: space-between">
        <el-button type="danger" plain :loading="regenerating" @click="confirmRegenerate">
          QR コードを再発行
        </el-button>
        <span>
          <el-button @click="qrDialogVisible = false">閉じる</el-button>
          <el-button
            type="primary"
            :disabled="!qrTable || regenerating || printCards !== null"
            @click="printOne"
          >
            印刷
          </el-button>
        </span>
      </div>
    </template>
  </el-dialog>

  <Teleport v-if="printCards" to="body">
    <QrCodePrint :cards="printCards" />
  </Teleport>
</template>
