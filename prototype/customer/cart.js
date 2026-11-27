const CART_KEY = "tableorder-prototype-cart";
const ORDERS_KEY = "tableorder-prototype-orders";
const CALL_KEY = "tableorder-prototype-calls";
const CALL_INTERVAL_MS = 30 * 1000;
const MAX_QUANTITY = 20;

const tableLabel = document.querySelector("#table-label");
const cartList = document.querySelector("#cart-list");
const cartEmpty = document.querySelector("#cart-empty");
const totalAmountLabel = document.querySelector("#total-amount");
const orderButton = document.querySelector("#order-button");
const cartCount = document.querySelector("#cart-count");
const toast = document.querySelector("#toast");
const confirmDialog = document.querySelector("#confirm-dialog");
const confirmList = document.querySelector("#confirm-list");
const confirmTotal = document.querySelector("#confirm-total");
const callDialog = document.querySelector("#call-dialog");
const callMessage = document.querySelector("#call-message");

let toastTimer = null;

const params = new URLSearchParams(window.location.search);
const guestCount = Number(params.get("guestCount"));
if (guestCount >= 1 && guestCount <= 20) {
  tableLabel.textContent = `テーブル A-1　${guestCount}名`;
}

["menu-link", "cart-link", "orders-link"].forEach((id) => {
  const link = document.querySelector(`#${id}`);
  link.href = `${link.getAttribute("href")}${window.location.search}`;
});

cartList.addEventListener("click", (event) => {
  const button = event.target.closest("button");
  if (!button) {
    return;
  }
  const item = button.closest(".cart-item");
  if (!item) {
    return;
  }
  const dishId = item.dataset.dishId;
  if (button.dataset.action === "decrease") {
    changeQuantity(dishId, -1);
  } else if (button.dataset.action === "increase") {
    changeQuantity(dishId, 1);
  } else if (button.dataset.action === "delete") {
    deleteItem(dishId);
  }
});

orderButton.addEventListener("click", () => {
  const cart = readCart();
  if (cart.length === 0) {
    return;
  }
  renderConfirm(cart);
  confirmDialog.showModal();
});

document.querySelector("#place-order-button").addEventListener("click", () => {
  const cart = readCart();
  if (cart.length === 0) {
    confirmDialog.close();
    render();
    return;
  }
  appendOrder(cart);
  sessionStorage.setItem(CART_KEY, "[]");
  confirmDialog.close();
  render();
  showToast("ご注文を承りました");
});

document.querySelector("#confirm-close-button").addEventListener("click", () => {
  confirmDialog.close();
});

confirmDialog.addEventListener("click", (event) => {
  if (event.target === confirmDialog) {
    confirmDialog.close();
  }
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

function readCart() {
  const cart = readJson(CART_KEY, []);
  if (!Array.isArray(cart)) {
    return [];
  }
  return cart.filter(
    (item) =>
      item &&
      typeof item.dishId === "string" &&
      typeof item.name === "string" &&
      Number.isInteger(item.price) &&
      Number.isInteger(item.quantity) &&
      item.price >= 0 &&
      item.quantity > 0,
  );
}

function writeCart(cart) {
  sessionStorage.setItem(CART_KEY, JSON.stringify(cart));
}

function appendOrder(cart) {
  const stored = readJson(ORDERS_KEY, []);
  const orders = Array.isArray(stored) ? stored : [];
  orders.push({
    orderedAt: new Date().toISOString(),
    items: cart.map((item) => ({
      dishName: item.name,
      unitPrice: item.price,
      quantity: item.quantity,
      cancelledQuantity: 0,
    })),
  });
  sessionStorage.setItem(ORDERS_KEY, JSON.stringify(orders));
}

function changeQuantity(dishId, delta) {
  const cart = readCart();
  const item = cart.find((entry) => entry.dishId === dishId);
  if (!item) {
    return;
  }
  const nextQuantity = item.quantity + delta;
  if (nextQuantity < 1 || nextQuantity > MAX_QUANTITY) {
    return;
  }
  item.quantity = nextQuantity;
  writeCart(cart);
  render();
}

function deleteItem(dishId) {
  writeCart(readCart().filter((item) => item.dishId !== dishId));
  render();
}

function totalAmount(cart) {
  return cart.reduce((sum, item) => sum + item.price * item.quantity, 0);
}

function render() {
  const cart = readCart();
  cartEmpty.hidden = cart.length > 0;
  cartList.hidden = cart.length === 0;
  totalAmountLabel.textContent = formatPrice(totalAmount(cart));
  orderButton.disabled = cart.length === 0;
  cartList.replaceChildren(...cart.map(renderItem));
  renderCartCount(cart);
}

function renderItem(item) {
  const article = document.createElement("article");
  article.className = "cart-item";
  article.dataset.dishId = item.dishId;

  const head = document.createElement("div");
  head.className = "cart-item-head";

  const name = document.createElement("h2");
  name.className = "cart-item-name";
  name.textContent = item.name;

  const subtotal = document.createElement("p");
  subtotal.className = "cart-item-subtotal";
  const subtotalLabel = document.createElement("span");
  subtotalLabel.className = "subtotal-label";
  subtotalLabel.textContent = "小計";
  const subtotalValue = document.createElement("span");
  subtotalValue.textContent = formatPrice(item.price * item.quantity);
  subtotal.append(subtotalLabel, subtotalValue);
  head.append(name, subtotal);

  const unit = document.createElement("p");
  unit.className = "cart-item-unit";
  unit.textContent = `${formatPrice(item.price)} × ${item.quantity}`;

  const actions = document.createElement("div");
  actions.className = "cart-item-actions";

  const controls = document.createElement("div");
  controls.className = "quantity-controls";

  const decrease = document.createElement("button");
  decrease.type = "button";
  decrease.dataset.action = "decrease";
  decrease.setAttribute("aria-label", `${item.name}の数量を減らす`);
  decrease.textContent = "−";
  decrease.disabled = item.quantity <= 1;

  const value = document.createElement("span");
  value.className = "quantity-value";
  value.textContent = String(item.quantity);

  const increase = document.createElement("button");
  increase.type = "button";
  increase.dataset.action = "increase";
  increase.setAttribute("aria-label", `${item.name}の数量を増やす`);
  increase.textContent = "＋";
  increase.disabled = item.quantity >= MAX_QUANTITY;

  controls.append(decrease, value, increase);

  const remove = document.createElement("button");
  remove.type = "button";
  remove.className = "text-button";
  remove.dataset.action = "delete";
  remove.textContent = "削除";
  remove.setAttribute("aria-label", `${item.name}を削除`);

  actions.append(controls, remove);
  article.append(head, unit, actions);
  return article;
}

function renderConfirm(cart) {
  confirmList.replaceChildren(
    ...cart.map((item) => {
      const line = document.createElement("li");
      const label = document.createElement("span");
      label.textContent = `${item.name}　× ${item.quantity}`;
      const amount = document.createElement("span");
      amount.textContent = formatPrice(item.price * item.quantity);
      line.append(label, amount);
      return line;
    }),
  );
  confirmTotal.textContent = formatPrice(totalAmount(cart));
}

function renderCartCount(cart) {
  const total = cart.reduce((sum, item) => sum + item.quantity, 0);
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

function showToast(message) {
  toast.textContent = message;
  toast.hidden = false;
  window.clearTimeout(toastTimer);
  toastTimer = window.setTimeout(() => {
    toast.hidden = true;
  }, 2000);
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
