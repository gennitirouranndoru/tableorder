<script setup>
import { computed, ref } from 'vue'
import { fetchHourlySales, fetchPopularDishes, fetchSalesSummary } from '../../api/adminStats'
import { ApiError } from '../../api/http'
import HourlySalesChart from '../../components/admin/HourlySalesChart.vue'
import { useAdminLoginExpired } from '../../composables/useAdminLoginExpired'
import { addDaysToDateText, formatYen, todayDateText, weekdayOfDateText } from '../../utils/format'

// 売上統計（SC-S-07）。選んだ期間の売上合計・組数・客数・客単価（US-27）と
// 人気商品の上位 10 品（US-28）、時間帯別売上の棒グラフ（US-29）を表示する。集計はすべてバックエンドで行う

const handleLoginExpired = useAdminLoginExpired()

// ---- 期間（API 詳細仕様 5.29）。今週は月曜から今日まで、今月は 1 日から今日まで ----

const PERIOD_OPTIONS = [
  { value: 'today', label: '今日' },
  { value: 'week', label: '今週' },
  { value: 'month', label: '今月' },
  { value: 'custom', label: '任意の期間' },
]

function rangeOf(periodType) {
  const today = todayDateText()
  if (periodType === 'week') {
    const daysSinceMonday = (weekdayOfDateText(today) + 6) % 7
    return [addDaysToDateText(today, -daysSinceMonday), today]
  }
  if (periodType === 'month') {
    return [`${today.slice(0, 8)}01`, today]
  }
  return [today, today]
}

const periodType = ref('month')
// [from, to]。「2026-11-29」の形
const dateRange = ref(rangeOf('month'))

// 今日・今週・今月は、選んだ時点の今日を基準に日付を計算し直す。
// 任意の期間に切り替えたときは、表示中の期間をそのまま初期値にする
function changePeriodType() {
  if (periodType.value !== 'custom') {
    dateRange.value = rangeOf(periodType.value)
    loadStats()
  }
}

function changeDateRange() {
  if (dateRange.value) {
    loadStats()
  }
}

// ---- 集計結果 ----

const summary = ref(null)
const popularDishes = ref({ byQuantity: [], byAmount: [] })
const hourlySales = ref([])
const loading = ref(true)
const loadError = ref('')

// 時間帯別売上のうち売上のある時間帯。グラフの下の表に出す
const salesHours = computed(() => hourlySales.value.filter((hour) => hour.totalSales > 0))

// 最も売上の多い時間帯。同額なら早い時間帯
const peakHour = computed(() =>
  salesHours.value.reduce(
    (peak, hour) => (hour.totalSales > peak.totalSales ? hour : peak),
    salesHours.value[0],
  ),
)

// 古いリクエストの結果で新しい結果を上書きしないための番号
let loadSequence = 0

async function loadStats() {
  const sequence = ++loadSequence
  const [from, to] = dateRange.value
  loading.value = true
  try {
    const [summaryData, popularData, hourlyData] = await Promise.all([
      fetchSalesSummary(from, to),
      fetchPopularDishes(from, to),
      fetchHourlySales(from, to),
    ])
    if (sequence !== loadSequence) {
      return
    }
    summary.value = summaryData
    popularDishes.value = popularData
    hourlySales.value = hourlyData.hours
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

loadStats()
</script>

<template>
  <el-space wrap :size="12" style="margin-bottom: 8px">
    <el-radio-group v-model="periodType" @change="changePeriodType">
      <el-radio-button v-for="option in PERIOD_OPTIONS" :key="option.value" :value="option.value">
        {{ option.label }}
      </el-radio-button>
    </el-radio-group>
    <el-date-picker
      v-model="dateRange"
      type="daterange"
      value-format="YYYY-MM-DD"
      format="YYYY/MM/DD"
      start-placeholder="開始日"
      end-placeholder="終了日"
      range-separator="〜"
      :clearable="false"
      :disabled="periodType !== 'custom'"
      @change="changeDateRange"
    />
  </el-space>
  <el-text type="info" size="small" tag="p" style="margin: 0 0 16px">
    会計済みの利用のみ集計します（強制クローズ・取消分は含みません）。価格は税込です。
  </el-text>

  <el-alert
    v-if="loadError"
    :title="loadError"
    type="error"
    show-icon
    :closable="false"
    style="margin-bottom: 16px"
  />

  <div v-loading="loading">
    <el-row :gutter="16" style="margin-bottom: 16px">
      <el-col :span="6">
        <el-card shadow="never">
          <el-statistic title="売上合計" :value="summary?.totalSales ?? 0" :formatter="formatYen" />
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="never">
          <el-statistic title="組数" :value="summary?.sessionCount ?? 0" suffix="組" />
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="never">
          <el-statistic title="客数" :value="summary?.guestTotal ?? 0" suffix="人" />
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="never">
          <el-statistic
            title="客単価"
            :value="summary?.averageSpendPerGuest ?? 0"
            :formatter="formatYen"
          />
          <el-text type="info" size="small">売上合計 ÷ 客数（1 円未満切り捨て）</el-text>
        </el-card>
      </el-col>
    </el-row>

    <el-card shadow="never" style="margin-bottom: 16px">
      <template #header>
        <el-space :size="12">
          <span>時間帯別売上</span>
          <el-text type="info" size="small">
            会計した時刻で集計<template v-if="peakHour"
              >。最も多いのは {{ peakHour.hour }}時台</template
            >
          </el-text>
        </el-space>
      </template>
      <el-empty v-if="!peakHour" description="売上はありません" :image-size="80" />
      <template v-else>
        <HourlySalesChart :hours="hourlySales" />
        <el-collapse>
          <el-collapse-item title="表で見る">
            <el-table :data="salesHours" row-key="hour">
              <el-table-column label="時間帯">
                <template #default="{ row }">{{ row.hour }}時台</template>
              </el-table-column>
              <el-table-column label="売上" align="right">
                <template #default="{ row }">{{ formatYen(row.totalSales) }}</template>
              </el-table-column>
              <el-table-column label="組数" align="right">
                <template #default="{ row }">{{ row.sessionCount }}組</template>
              </el-table-column>
            </el-table>
            <el-text type="info" size="small">表にない時間帯の売上は 0円です。</el-text>
          </el-collapse-item>
        </el-collapse>
      </template>
    </el-card>

    <el-row :gutter="16">
      <el-col :span="12">
        <el-card shadow="never" header="人気商品（販売数量順・上位 10 品）">
          <el-table :data="popularDishes.byQuantity" row-key="dishId" empty-text="売上はありません">
            <el-table-column prop="rank" label="順位" width="70" />
            <el-table-column prop="dishName" label="商品名" />
            <el-table-column label="数量" width="100" align="right">
              <template #default="{ row }">{{ row.quantity.toLocaleString('ja-JP') }}個</template>
            </el-table-column>
            <el-table-column label="金額" width="130" align="right">
              <template #default="{ row }">{{ formatYen(row.amount) }}</template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
      <el-col :span="12">
        <el-card shadow="never" header="人気商品（売上金額順・上位 10 品）">
          <el-table :data="popularDishes.byAmount" row-key="dishId" empty-text="売上はありません">
            <el-table-column prop="rank" label="順位" width="70" />
            <el-table-column prop="dishName" label="商品名" />
            <el-table-column label="金額" width="130" align="right">
              <template #default="{ row }">{{ formatYen(row.amount) }}</template>
            </el-table-column>
            <el-table-column label="数量" width="100" align="right">
              <template #default="{ row }">{{ row.quantity.toLocaleString('ja-JP') }}個</template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>
