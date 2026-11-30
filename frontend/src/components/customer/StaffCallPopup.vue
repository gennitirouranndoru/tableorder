<script setup>
import { ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ApiError } from '../../api/http'
import { STAFF_CALL_TYPES, createStaffCall } from '../../api/customerCalls'
import { useClosedRedirect } from '../../composables/useClosedRedirect'

// 呼び出し（SC-C-06、US-08）。画面の下から表示し、「店員呼び出し」「お水」「お会計」から選ぶ。
// 結果（「店員が伺います」や「呼び出し済みです…」）はこの中に表示し、閉じるまで残す
const show = defineModel('show', { type: Boolean, default: false })

const props = defineProps({
  sessionToken: { type: String, default: '' },
})

const { redirectIfClosed } = useClosedRedirect(useRoute().params.tableToken)

// 送信中の種別。送信中はすべての選択肢を押せなくし、連打で何度も送らないようにする
const sendingType = ref('')
const message = ref('')
const failed = ref(false)

// 開くたびに前回の結果を消す
watch(show, (value) => {
  if (value) {
    message.value = ''
    failed.value = false
  }
})

async function call(callType) {
  if (sendingType.value) {
    return
  }
  sendingType.value = callType
  message.value = ''
  try {
    await createStaffCall(props.sessionToken, callType)
    failed.value = false
    message.value = '店員が伺います'
  } catch (error) {
    // 会計済みになっていたら、利用終了画面へ移動する（US-09）
    if (redirectIfClosed(error)) {
      show.value = false
      return
    }
    // CALL_TOO_FREQUENT のときは「呼び出し済みです。しばらくお待ちください」が返る
    failed.value = true
    message.value = error instanceof ApiError ? error.message : String(error)
  } finally {
    sendingType.value = ''
  }
}
</script>

<template>
  <van-popup v-model:show="show" position="bottom" round closeable>
    <div class="staff-call">
      <h2 class="staff-call-title">呼び出し</h2>
      <div class="staff-call-options">
        <van-button
          v-for="option in STAFF_CALL_TYPES"
          :key="option.callType"
          block
          round
          :loading="sendingType === option.callType"
          :disabled="sendingType !== '' && sendingType !== option.callType"
          @click="call(option.callType)"
        >
          {{ option.label }}
        </van-button>
      </div>
      <p
        v-if="message"
        class="staff-call-message"
        :class="{ 'staff-call-message-failed': failed }"
        role="status"
      >
        {{ message }}
      </p>
      <van-button class="staff-call-close" plain block round @click="show = false">閉じる</van-button>
    </div>
  </van-popup>
</template>

<style scoped>
.staff-call {
  padding: 24px 16px 16px;
}

.staff-call-title {
  margin: 0 0 16px;
  font-size: 18px;
  text-align: center;
}

.staff-call-options {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.staff-call-message {
  margin: 16px 0 0;
  font-weight: bold;
  color: var(--van-success-color);
  text-align: center;
}

.staff-call-message-failed {
  color: var(--van-danger-color);
}

.staff-call-close {
  margin-top: 16px;
}
</style>
