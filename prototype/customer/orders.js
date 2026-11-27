const CART_KEY = "tableorder-prototype-cart";
const ORDERS_KEY = "tableorder-prototype-orders";
const CALL_KEY = "tableorder-prototype-calls";
const CALL_INTERVAL_MS = 30 * 1000;

const tableLabel = document.querySelector("#table-label");
const orderList = document.querySelector("#order-list");
const ordersEmpty = document.querySelector("#orders-empty");
const totalAmountLabel = document.querySelector("#total-amount");
const cartCount = document.querySelector("#cart-count");
const callDialog = document.querySelector("#call-dialog");
const callMessage = document.querySelector("#call-message");

const params = new URLSearchParams(window.location.search);
const guestCount = Number(params.get("guestCount"));
if (guestCount >= 1 && guestCount <= 20) {
  tableLabel.textContent = `テーブル A-1　${guestCount}名`;
}

["menu-link", "cart-link", "orders-link"].forEach((id) => {
  const link = document.querySelector(`#${id}`);
  link.href = `${link.getAttribute("href")}${window.location.search}`;
});

document.querySelector("#call-button").addEventListener("click", () => {
  callMessage.textContent = "";
  callDialog.showModal();
});

document.querySelector("#call-close-button").addEventListener("click", () => {
  callDialog.close();
});

callDialog.addEventListener("click", (event) => {
  const option = event.target.closest(".call-option");
  if (option) {
    placeCall(option.dataset.callType);
    return;
  }
  if (event.target === callDialog) {
    callDialog.close();
  }
});

function sampleOrders() {
  const now = Date.now();
  return [
    {
      orderedAt: new Date(now - 25 * 60 * 1000).toISOString(),
      items: [
        { dishName: "三日月バーガー", unitPrice: 980, quantity: 1, cancelledQuantity: 0 },
        { dishName: "ポテト", unitPrice: 380, quantity: 2, cancelledQuantity: 1 },
        { dishName: "コーラ", unitPrice: 280, quantity: 1, cancelledQuantity: 1 },
      ],
    },
    {
      orderedAt: new Date(now - 8 * 60 * 1000).toISOString(),
      items: [
        { dishName: "チーズバーガー", unitPrice: 880, quantity: 1, cancelledQuantity: 0 },
        { dishName: "三日月シェイク", unitPrice: 520, quantity: 1, cancelledQuantity: 0 },
      ],
    },
  ];
}

function readOrders() {
  const stored = readJson(ORDERS_KEY, []);
  const sessionOrders = Array.isArray(stored) ? stored.filter(isOrder) : [];
  return [...sampleOrders(), ...sessionOrders].sort((left, right) => left.orderedAt.localeCompare(right.orderedAt));
}

function isOrder(order) {
  return (
    order &&
    typeof order.orderedAt === "string" &&
    !Number.isNaN(Date.parse(order.orderedAt)) &&
    Array.isArray(order.items) &&
    order.items.length > 0 &&
    order.items.every(isOrderItem)
  );
}

function isOrderItem(item) {
  return (
    item &&
    typeof item.dishName === "string" &&
    Number.isInteger(item.unitPrice) &&
    Number.isInteger(item.quantity) &&
    Number.isInteger(item.cancelledQuantity) &&
    item.unitPrice >= 0 &&
    item.quantity > 0 &&
    item.cancelledQuantity >= 0 &&
    item.cancelledQuantity <= item.quantity
  );
}

function effectiveQuantity(item) {
  return item.quantity - item.cancelledQuantity;
}

function totalAmount(orders) {
  return orders.reduce((sum, order) => sum + order.items.reduce((lineSum, item) => lineSum + item.unitPrice * effectiveQuantity(item), 0), 0);
}

function render() {
  const orders = readOrders();
  ordersEmpty.hidden = orders.length > 0;
  orderList.hidden = orders.length === 0;
  totalAmountLabel.textContent = formatPrice(totalAmount(orders));
  orderList.replaceChildren(...orders.map(renderOrder));
  renderCartCount();
}

function renderOrder(order) {
  const article = document.createElement("article");
  article.className = "order-group";

  const time = document.createElement("h2");
  time.className = "order-time";
  time.textContent = `${formatOrderedAt(order.orderedAt)} の注文`;

  const lines = document.createElement("ul");
  lines.className = "order-lines";
  lines.replaceChildren(...order.items.map(renderOrderItem));

  article.append(time, lines);
  return article;
}

function renderOrderItem(item) {
  const effective = effectiveQuantity(item);
  const line = document.createElement("li");
  line.className = effective === 0 ? "order-line is-cancelled" : "order-line";

  const copy = document.createElement("div");
  const name = document.createElement("p");
  name.className = "order-line-name";
  name.textContent = item.dishName;

  const meta = document.createElement("p");
  meta.className = "order-line-meta";
  if (item.cancelledQuantity > 0 && effective > 0) {
    meta.textContent = `${formatPrice(item.unitPrice)} × ${effective}（${item.cancelledQuantity}点取消）`;
  } else {
    meta.textContent = `${formatPrice(item.unitPrice)} × ${item.quantity}`;
  }
  copy.append(name, meta);

  const amount = document.createElement("p");
  amount.className = "order-line-amount";
  if (effective === 0) {
    const cancelled = document.createElement("span");
    cancelled.className = "cancelled-label";
    cancelled.textContent = "取消";
    amount.append(cancelled);
  } else {
    amount.textContent = formatPrice(item.unitPrice * effective);
  }

  line.append(copy, amount);
  return line;
}

function renderCartCount() {
  const cart = readJson(CART_KEY, []);
  const total = Array.isArray(cart) ? cart.reduce((sum, item) => sum + (Number.isInteger(item?.quantity) ? item.quantity : 0), 0) : 0;
  cartCount.hidden = total === 0;
  cartCount.textContent = String(total);
  document.querySelector("#cart-link").setAttribute("aria-label", total === 0 ? "カート" : `カート、${total}点`);
}

function placeCall(callType) {
  const calls = readJson(CALL_KEY, {});
  const lastCalledAt = calls[callType];
  if (typeof lastCalledAt === "number" && Date.now() - lastCalledAt < CALL_INTERVAL_MS) {
    callMessage.textContent = "呼び出し済みです。しばらくお待ちください";
    return;
  }
  calls[callType] = Date.now();
  sessionStorage.setItem(CALL_KEY, JSON.stringify(calls));
  callMessage.textContent = "店員が伺います";
}

function formatOrderedAt(iso) {
  return new Intl.DateTimeFormat("ja-JP", {
    timeZone: "Asia/Tokyo",
    month: "numeric",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
    hourCycle: "h23",
  }).format(new Date(iso));
}

function readJson(key, fallback) {
  try {
    const value = JSON.parse(sessionStorage.getItem(key));
    return value ?? fallback;
  } catch {
    return fallback;
  }
}

function formatPrice(price) {
  return `${price.toLocaleString("ja-JP")}円`;
}

render();
