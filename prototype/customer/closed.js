const params = new URLSearchParams(window.location.search);
const heading = document.querySelector("#closed-heading");
const lead = document.querySelector("#closed-lead");
const tableLabel = document.querySelector("#table-label");

if (params.get("reason") === "invalid") {
  document.title = "QRコードが無効 | 三日月ハンバーガー";
  const lineBreak = document.createElement("br");
  heading.replaceChildren(document.createTextNode("この QR コードは無効です。"), lineBreak, document.createTextNode("店員にお声がけください"));
  lead.textContent = "注文はできません。";
  tableLabel.hidden = true;
} else {
  const guestCount = Number(params.get("guestCount"));
  if (guestCount >= 1 && guestCount <= 20) {
    tableLabel.textContent = `テーブル A-1　${guestCount}名`;
  }
}
