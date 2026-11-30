<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { fetchDashboard } from '../../api/adminDashboard'
import { ApiError } from '../../api/http'
import { adminTopicStatus, subscribeAdminTopic } from '../../realtime/adminTopic'
import { useAdminLoginExpired } from '../../composables/useAdminLoginExpired'
import { formatElapsed, formatTime, formatYen } from '../../utils/format'
import { CALL_TYPES, DISPLAY_STATUSES } from '../../utils/labels'

// ダッシュボード（SC-S-02）。テーブル状況（US-12）と直近の呼び出し履歴（US-15）を表示する。
// 初期表示と再接続時は REST API で取得し、その間の変化は WebSocket の通知で反映する

// 呼び出し履歴に表示する最大件数。ダッシュボード API が返す件数（20 件）と同じにする
const MAX_RECENT_CALLS = 20
// 経過時間の表示を更新する間隔（30 秒）
const ELAPSED_REFRESH_MS = 30000

const router = useRouter()
const handleLoginExpired = useAdminLoginExpired()

const tables = ref([])
const recentCalls = ref([])
const loading = ref(true)
const loadError = ref('')
const nowMillis = ref(Date.now())

const statusCounts = computed(() =>
  Object.keys(DISPLAY_STATUSES).map((status) => ({
    status,
    ...DISPLAY_STATUSES[status],
    count: tables.value.filter((table) => table.displayStatus === status).length,
  })),
)

// 古いリクエストの結果で新しい結果を上書きしないための番号
let loadSequence = 0

async function loadDashboard() {
  const sequence = ++loadSequence
  try {
    const data = await fetchDashboard()
    if (sequence !== loadSequence) {
      return
    }
    tables.value = data.tables
    recentCalls.value = data.recentCalls
    loadError.value = ''
  } catch (error) {
    if (sequence !== loadSequence) {
      return
    }
    if (error instanceof ApiError && error.code === 'UNAUTHORIZED') {
      await handleLoginExpired()
      return
    }
    loadError.value = error instanceof ApiError ? error.message : String(error)
  } finally {
    if (sequence === loadSequence) {
      loading.value = false
    }
  }
}

function applyTableStatus(changedTable) {
  const index = tables.value.findIndex((table) => table.tableId === changedTable.tableId)
  if (index === -1) {
    // 一覧に無いテーブルは並び順も含めてサーバーから取り直す
    loadDashboard()
    return
  }
  tables.value[index] = changedTable
}

// 新しい呼び出しを先頭に追加する。REST API の取得と通知で同じ呼び出しが届いても二重に表示しない
function addCall(call) {
  recentCalls.value = [
    call,
    ...recentCalls.value.filter((recentCall) => recentCall.callId !== call.callId),
  ].slice(0, MAX_RECENT_CALLS)
}

function handleMessage(message) {
  if (message.type === 'TABLE_STATUS_CHANGED') {
    applyTableStatus(message.data)
  } else if (message.type === 'CALL_CREATED') {
    addCall(message.data)
  }
}

// 利用中・会計待ちは現在のセッション、空席は最後に終了したセッションの詳細へ移動する。
// 一度も利用していない空席は移動先が無いため、移動しない。テーブル詳細（SC-S-04）のルートが無いときも移動しない
function sessionPath(table) {
  const sessionId = table.sessionId ?? table.lastClosedSessionId
  if (sessionId === null) {
    return null
  }
  const path = `/admin/sessions/${sessionId}`
  return router.resolve(path).matched.length > 0 ? path : null
}

function openSession(table) {
  const path = sessionPath(table)
  if (path) {
    router.push(path)
  }
}

// 状態ごとの色分け（US-12 受け入れ条件 1）。上辺の色を状態のタグと同じテーマ色にする
function tableCardStyle(table) {
  const tagType = DISPLAY_STATUSES[table.displayStatus]?.tagType ?? 'info'
  return {
    borderTop: `4px solid var(--el-color-${tagType})`,
    cursor: sessionPath(table) ? 'pointer' : 'default',
  }
}

let unsubscribe = null
let elapsedTimer = 0

onMounted(() => {
  loadDashboard()
  unsubscribe = subscribeAdminTopic({ onMessage: handleMessage, onConnect: loadDashboard })
  elapsedTimer = window.setInterval(() => {
    nowMillis.value = Date.now()
  }, ELAPSED_REFRESH_MS)
})

onBeforeUnmount(() => {
  unsubscribe?.()
  window.clearInterval(elapsedTimer)
})
</script>

<template>
  <div>
    <el-alert
      v-if="adminTopicStatus === 'disconnected'"
      title="リアルタイム更新が切断されています。自動で再接続します。"
      type="warning"
      show-icon
      :closable="false"
      style="margin-bottom: 16px"
    />
    <el-alert
      v-if="loadError"
      :title="loadError"
      type="error"
      show-icon
      :closable="false"
      style="margin-bottom: 16px"
    />

    <el-row :gutter="16">
      <el-col :span="16">
        <el-card v-loading="loading" shadow="never">
          <template #header>
            <div style="display: flex; align-items: center; justify-content: space-between">
              <el-text tag="b">テーブル状況</el-text>
              <el-space>
                <el-tag
                  v-for="item in statusCounts"
                  :key="item.status"
                  :type="item.tagType"
                  effect="dark"
                >
                  {{ item.label }} {{ item.count }}
                </el-tag>
              </el-space>
            </div>
          </template>

          <el-empty v-if="!loading && tables.length === 0" description="テーブルがありません" />
          <div v-else class="table-grid">
            <el-card
              v-for="table in tables"
              :key="table.tableId"
              :shadow="sessionPath(table) ? 'hover' : 'never'"
              :style="tableCardStyle(table)"
              @click="openSession(table)"
            >
              <div style="display: flex; align-items: center; justify-content: space-between">
                <el-text tag="b" size="large">{{ table.tableName }}</el-text>
                <el-tag :type="DISPLAY_STATUSES[table.displayStatus]?.tagType" effect="dark">
                  {{ DISPLAY_STATUSES[table.displayStatus]?.label ?? table.displayStatus }}
                </el-tag>
              </div>
              <el-descriptions
                v-if="table.displayStatus !== 'VACANT'"
                :column="1"
                size="small"
                style="margin-top: 12px"
              >
                <el-descriptions-item label="人数">{{ table.guestCount }}名</el-descriptions-item>
                <el-descriptions-item label="経過">
                  {{ formatElapsed(table.startedAt, nowMillis) }}
                </el-descriptions-item>
                <el-descriptions-item label="合計">
                  {{ formatYen(table.totalAmount) }}
                </el-descriptions-item>
              </el-descriptions>
            </el-card>
          </div>
        </el-card>
      </el-col>

      <el-col :span="8">
        <el-card v-loading="loading" shadow="never">
          <template #header>
            <el-text tag="b">呼び出し履歴</el-text>
          </template>
          <el-table :data="recentCalls" row-key="callId" empty-text="呼び出しはありません">
            <el-table-column label="時刻" width="80">
              <template #default="{ row }">{{ formatTime(row.calledAt) }}</template>
            </el-table-column>
            <el-table-column prop="tableName" label="テーブル" />
            <el-table-column label="種別" width="130">
              <template #default="{ row }">
                <el-tag :type="CALL_TYPES[row.callType]?.tagType">
                  {{ CALL_TYPES[row.callType]?.label ?? row.callType }}
                </el-tag>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<style scoped>
.table-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
  gap: 12px;
}
</style>
