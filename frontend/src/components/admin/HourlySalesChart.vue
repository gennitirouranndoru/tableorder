<script setup>
import { computed } from 'vue'
import { formatYen } from '../../utils/format'

// 時間帯別売上の棒グラフ（US-29）。グラフライブラリを使わず SVG で描く。
// hours は 0〜23 時の 24 件（API 詳細仕様 5.31）。棒にマウスを乗せると金額と組数を表示する

const props = defineProps({
  hours: { type: Array, required: true },
})

// 描画領域（viewBox の座標）。左は目盛りの文字、下は時刻の文字の分を空ける
const WIDTH = 960
const HEIGHT = 280
const PLOT_LEFT = 64
const PLOT_RIGHT = WIDTH - 12
const PLOT_TOP = 16
const PLOT_BOTTOM = HEIGHT - 32
const PLOT_HEIGHT = PLOT_BOTTOM - PLOT_TOP
const SLOT_WIDTH = (PLOT_RIGHT - PLOT_LEFT) / 24
const BAR_WIDTH = SLOT_WIDTH * 0.75
const TICK_COUNT = 3

const maxSales = computed(() => Math.max(0, ...props.hours.map((hour) => hour.totalSales)))

// 目盛りの間隔。最大値を 3 分割した値を 1・2・5 × 10 の累乗に切り上げる
const tickStep = computed(() => {
  const rough = Math.max(1, maxSales.value / TICK_COUNT)
  const power = 10 ** Math.floor(Math.log10(rough))
  const step = [1, 2, 5, 10].find((factor) => factor * power >= rough)
  return step * power
})

const axisMax = computed(
  () => tickStep.value * Math.ceil(Math.max(1, maxSales.value) / tickStep.value),
)

function yOf(value) {
  return PLOT_BOTTOM - (value / axisMax.value) * PLOT_HEIGHT
}

// 目盛りの文字。1 万円単位で割り切れるときは「10万」の形にする
function formatTick(value) {
  return value >= 10000 && value % 10000 === 0
    ? `${value / 10000}万`
    : value.toLocaleString('ja-JP')
}

const ticks = computed(() => {
  const count = Math.round(axisMax.value / tickStep.value)
  return Array.from({ length: count + 1 }, (_, index) => {
    const value = index * tickStep.value
    return { value, y: yOf(value), label: formatTick(value) }
  })
})

const bars = computed(() =>
  props.hours.map((hour) => {
    const x = PLOT_LEFT + hour.hour * SLOT_WIDTH
    const y = yOf(hour.totalSales)
    return {
      ...hour,
      slotX: x,
      barX: x + (SLOT_WIDTH - BAR_WIDTH) / 2,
      barY: y,
      barHeight: PLOT_BOTTOM - y,
      centerX: x + SLOT_WIDTH / 2,
      tooltip: `${hour.hour}時台 ${formatYen(hour.totalSales)}（${hour.sessionCount}組）`,
    }
  }),
)

// 時刻の文字は 3 時間ごとに出す
const hourLabels = computed(() => bars.value.filter((bar) => bar.hour % 3 === 0))
</script>

<template>
  <svg
    :viewBox="`0 0 ${WIDTH} ${HEIGHT}`"
    role="img"
    aria-label="時間帯別売上の棒グラフ"
    style="display: block; width: 100%; height: auto"
  >
    <g v-for="tick in ticks" :key="tick.value">
      <line
        :x1="PLOT_LEFT"
        :x2="PLOT_RIGHT"
        :y1="tick.y"
        :y2="tick.y"
        stroke="var(--el-border-color-lighter)"
      />
      <text
        :x="PLOT_LEFT - 10"
        :y="tick.y + 4"
        text-anchor="end"
        font-size="12"
        fill="var(--el-text-color-secondary)"
      >
        {{ tick.label }}
      </text>
    </g>
    <text
      v-for="bar in hourLabels"
      :key="`label-${bar.hour}`"
      :x="bar.centerX"
      :y="HEIGHT - 10"
      text-anchor="middle"
      font-size="12"
      fill="var(--el-text-color-secondary)"
    >
      {{ bar.hour }}時
    </text>
    <g v-for="bar in bars" :key="bar.hour">
      <title>{{ bar.tooltip }}</title>
      <!-- 売上が小さい棒でもマウスを乗せやすいよう、透明な四角を縦いっぱいに置く -->
      <rect
        :x="bar.slotX"
        :y="PLOT_TOP"
        :width="SLOT_WIDTH"
        :height="PLOT_HEIGHT"
        fill="transparent"
      />
      <rect
        v-if="bar.barHeight > 0"
        :x="bar.barX"
        :y="bar.barY"
        :width="BAR_WIDTH"
        :height="bar.barHeight"
        rx="3"
        fill="var(--el-color-primary)"
      />
    </g>
  </svg>
</template>
