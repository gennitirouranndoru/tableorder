import { readonly, ref } from 'vue'

// 通知音（新規注文・呼び出し時）。音声ファイルは使わず Web Audio API で短い音を鳴らす。
// ブラウザは操作なしの音声再生を止めることがあるため、止められている間は
// 「通知音を有効にする」ボタンを出し、押されたら再生を許可する（US-13 受け入れ条件 3）。

let audioContext = null
const enabled = ref(false)

function getAudioContext() {
  if (audioContext || typeof window.AudioContext !== 'function') {
    return audioContext
  }
  audioContext = new window.AudioContext()
  enabled.value = audioContext.state === 'running'
  audioContext.addEventListener('statechange', () => {
    enabled.value = audioContext.state === 'running'
  })
  return audioContext
}

function playTone(context, frequency, startTime, duration) {
  const oscillator = context.createOscillator()
  const gain = context.createGain()
  oscillator.type = 'sine'
  oscillator.frequency.value = frequency
  gain.gain.setValueAtTime(0.0001, startTime)
  gain.gain.exponentialRampToValueAtTime(0.3, startTime + 0.02)
  gain.gain.exponentialRampToValueAtTime(0.0001, startTime + duration)
  oscillator.connect(gain).connect(context.destination)
  oscillator.start(startTime)
  oscillator.stop(startTime + duration)
}

export function useNotificationSound() {
  const context = getAudioContext()

  // ボタンの操作から呼ぶ
  async function enable() {
    await context?.resume()
  }

  function play() {
    if (!context || context.state !== 'running') {
      return
    }
    const now = context.currentTime
    playTone(context, 880, now, 0.18)
    playTone(context, 1320, now + 0.2, 0.25)
  }

  return { supported: context !== null, enabled: readonly(enabled), enable, play }
}
