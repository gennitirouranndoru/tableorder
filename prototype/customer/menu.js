const CART_KEY = "tableorder-prototype-cart";
const CALL_KEY = "tableorder-prototype-calls";
const CALL_INTERVAL_MS = 30 * 1000;
const MAX_QUANTITY = 20;

const categories = [
  {
    id: "burgers",
    name: "バーガー",
    dishes: [
      {
        id: "crescent-burger",
        name: "三日月バーガー",
        price: 980,
        description: "粗びきパティにチェダーチーズと三日月ソース。ピクルスとレタスを挟みました。",
        image: "burger",
        tone: "#e0a11a",
        visible: true,
        soldOut: false,
      },
      {
        id: "cheese-burger",
        name: "チーズバーガー",
        price: 880,
        description: "とろけるチーズをパティの上に重ねた、定番の一品です。",
        image: "burger",
        tone: "#d9782d",
        visible: true,
        soldOut: false,
      },
      {
        id: "teriyaki-burger",
        name: "てりやきバーガー",
        price: 920,
        description: "甘辛い照り焼きソースとオニオンを合わせました。",
        image: "burger",
        tone: "#8a4b24",
        visible: true,
        soldOut: false,
      },
      {
        id: "tsukimi-burger",
        name: "月見バーガー",
        price: 900,
        description: "半熟卵をのせたバーガーです。",
        image: "burger",
        tone: "#e6c84a",
        visible: true,
        soldOut: true,
      },
      {
        id: "black-sesame-burger",
        name: "黒ごまバーガー",
        price: 1080,
        description: "黒ごまバンズの期間限定バーガーです。",
        image: "burger",
        tone: "#3a332c",
        visible: false,
        soldOut: false,
      },
    ],
  },
  {
    id: "sides",
    name: "サイド",
    dishes: [
      {
        id: "fries",
        name: "ポテト",
        price: 380,
        description: "皮付きポテトを黄金色になるまで揚げました。",
        image: "fries",
        tone: "#e0a11a",
        visible: true,
        soldOut: false,
      },
      {
        id: "nuggets",
        name: "三日月ナゲット",
        price: 480,
        description: "5個入り。サクサクの衣で包んだチキンです。",
        image: "fries",
        tone: "#c47b2b",
        visible: true,
        soldOut: false,
      },
    ],
  },
  {
    id: "drinks",
    name: "ドリンク",
    dishes: [
      {
        id: "cola",
        name: "コーラ",
        price: 280,
        description: "氷入りのコーラです。",
        image: "drink",
        tone: "#8e1b12",
        visible: true,
        soldOut: false,
      },
      {
        id: "shake",
        name: "三日月シェイク",
        price: 520,
        description: "バニラアイスを牛乳で溶いた、濃厚なシェイクです。",
        image: "drink",
        tone: "#f0d5c4",
        visible: true,
        soldOut: false,
      },
    ],
  },
  {
    id: "desserts",
    name: "デザート",
    dishes: [
      {
        id: "soft-serve",
        name: "バニラソフト",
        price: 360,
        description: "その場で絞るバニラのソフトクリームです。",
        image: "dessert",
        tone: "#f7f1e4",
        visible: true,
        soldOut: false,
      },
    ],
  },
];

const categoryTabs = document.querySelector("#category-tabs");
const dishList = document.querySelector("#dish-list");
const tableLabel = document.querySelector("#table-label");
const cartCount = document.querySelector("#cart-count");
const toast = document.querySelector("#toast");
const dishDialog = document.querySelector("#dish-dialog");
const callDialog = document.querySelector("#call-dialog");
const callMessage = document.querySelector("#call-message");

let selectedCategoryId = categories[0].id;
let selectedDish = null;
let quantity = 1;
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

categoryTabs.addEventListener("click", (event) => {
  const tab = event.target.closest(".category-tab");
  if (!tab) {
    return;
  }
  selectedCategoryId = tab.dataset.categoryId;
  renderTabs();
  renderDishes();
});

dishList.addEventListener("click", (event) => {
  const card = event.target.closest(".dish-card");
  if (!card) {
    return;
  }
  const dish = findDish(card.dataset.dishId);
  if (dish) {
    openDish(dish);
  }
});

document.querySelector("#quantity-decrease").addEventListener("click", () => {
  quantity = Math.max(1, quantity - 1);
  renderQuantity();
});

document.querySelector("#quantity-increase").addEventListener("click", () => {
  quantity = Math.min(MAX_QUANTITY, quantity + 1);
  renderQuantity();
});

document.querySelector("#add-button").addEventListener("click", () => {
  if (!selectedDish || selectedDish.soldOut) {
    return;
  }
  addToCart(selectedDish, quantity);
  dishDialog.close();
  showToast("カートに追加しました");
});

document.querySelector("#dish-close-button").addEventListener("click", () => {
  dishDialog.close();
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

dishDialog.addEventListener("click", (event) => {
  if (event.target === dishDialog) {
    dishDialog.close();
  }
});

function findDish(dishId) {
  for (const category of categories) {
    const dish = category.dishes.find((item) => item.id === dishId);
    if (dish) {
      return dish;
    }
  }
  return null;
}

function visibleDishes(category) {
  return category.dishes.filter((dish) => dish.visible);
}

function renderTabs() {
  categoryTabs.replaceChildren(
    ...categories.map((category) => {
      const tab = document.createElement("button");
      tab.type = "button";
      tab.className = "category-tab";
      tab.dataset.categoryId = category.id;
      tab.setAttribute("role", "tab");
      tab.setAttribute("aria-selected", category.id === selectedCategoryId ? "true" : "false");
      tab.textContent = category.name;
      return tab;
    }),
  );
}

function renderDishes() {
  const category = categories.find((item) => item.id === selectedCategoryId);
  dishList.replaceChildren(
    ...visibleDishes(category).map((dish) => {
      const card = document.createElement("button");
      card.type = "button";
      card.className = dish.soldOut ? "dish-card is-sold-out" : "dish-card";
      card.dataset.dishId = dish.id;
      card.setAttribute(
        "aria-label",
        dish.soldOut ? `${dish.name}、売り切れ、${formatPrice(dish.price)}` : `${dish.name}、${formatPrice(dish.price)}`,
      );

      const image = document.createElement("span");
      image.className = "dish-image";
      image.innerHTML = dishImage(dish);

      const copy = document.createElement("span");
      const name = document.createElement("span");
      name.className = "dish-name";
      name.textContent = dish.name;
      copy.append(name);
      if (dish.soldOut) {
        const soldOut = document.createElement("span");
        soldOut.className = "sold-out-label";
        soldOut.textContent = "売り切れ";
        copy.append(soldOut);
      }

      const price = document.createElement("span");
      price.className = "dish-price";
      price.textContent = formatPrice(dish.price);

      card.append(image, copy, price);
      return card;
    }),
  );
}

function openDish(dish) {
  selectedDish = dish;
  quantity = 1;
  document.querySelector("#dish-dialog-image").innerHTML = dishImage(dish);
  document.querySelector("#dish-dialog-title").textContent = dish.name;
  document.querySelector("#dish-dialog-price").textContent = formatPrice(dish.price);
  document.querySelector("#dish-dialog-description").textContent = dish.description;
  document.querySelector("#dish-dialog-sold-out").hidden = !dish.soldOut;
  document.querySelector("#quantity-row").hidden = dish.soldOut;
  const addButton = document.querySelector("#add-button");
  addButton.disabled = dish.soldOut;
  addButton.textContent = dish.soldOut ? "売り切れ" : "カートに追加";
  renderQuantity();
  dishDialog.showModal();
}

function renderQuantity() {
  document.querySelector("#quantity-value").textContent = String(quantity);
  document.querySelector("#quantity-decrease").disabled = quantity <= 1;
  document.querySelector("#quantity-increase").disabled = quantity >= MAX_QUANTITY;
}

function addToCart(dish, count) {
  const cart = readJson(CART_KEY, []);
  const item = cart.find((entry) => entry.dishId === dish.id);
  if (item) {
    item.quantity += count;
  } else {
    cart.push({
      dishId: dish.id,
      name: dish.name,
      price: dish.price,
      quantity: count,
    });
  }
  sessionStorage.setItem(CART_KEY, JSON.stringify(cart));
  renderCartCount();
}

function renderCartCount() {
  const total = readJson(CART_KEY, []).reduce((sum, item) => sum + item.quantity, 0);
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

function dishImage(dish) {
  const shapes = {
    burger:
      '<rect x="14" y="18" width="36" height="10" rx="5" fill="#f3e0b5"/><rect x="12" y="30" width="40" height="8" rx="2" fill="#6b3a22"/><rect x="14" y="40" width="36" height="8" rx="4" fill="#e7c27a"/>',
    fries:
      '<rect x="24" y="16" width="5" height="24" rx="2" fill="#f2c14e"/><rect x="31" y="14" width="5" height="26" rx="2" fill="#e0a11a"/><rect x="38" y="18" width="5" height="22" rx="2" fill="#f2c14e"/><path d="M18 40h28l-4 10H22z" fill="#b42318"/>',
    drink:
      '<path d="M24 16h16l-2 30a6 6 0 0 1-6 4h0a6 6 0 0 1-6-4z" fill="#fffdf8" stroke="#2b241c" stroke-width="2"/><path d="M26 22h12l-1 16H27z" fill="currentColor"/>',
    dessert:
      '<path d="M32 16c6 8 10 12 10 20a10 10 0 0 1-20 0c0-8 4-12 10-20z" fill="#fffdf8" stroke="#2b241c" stroke-width="2"/><path d="M22 42h20v4a4 4 0 0 1-4 4H26a4 4 0 0 1-4-4z" fill="#e0a11a"/>',
  };
  return `<svg viewBox="0 0 64 64" aria-hidden="true"><rect width="64" height="64" rx="16" fill="${dish.tone}"></rect><g color="#2b241c">${shapes[dish.image]}</g></svg>`;
}

renderTabs();
renderDishes();
renderCartCount();
