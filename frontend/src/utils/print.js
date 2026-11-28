// 伝票の印刷・PDF 保存（技術設計書 6.7）。
// ブラウザは文書のタイトルを PDF のファイル名の初期値に使うため、印刷している間だけタイトルを変える

// ファイル名に使えない文字は _ に置き換える
function toFileName(name) {
  return name.replace(/[\\/:*?"<>|]/g, '_')
}

// 印刷ダイアログを開く。ダイアログが閉じたら（印刷・PDF 保存・キャンセルのいずれでも）解決する
export function printDocument(fileName) {
  const originalTitle = document.title
  document.title = toFileName(fileName)
  return new Promise((resolve) => {
    window.addEventListener(
      'afterprint',
      () => {
        document.title = originalTitle
        resolve()
      },
      { once: true },
    )
    window.print()
  })
}
