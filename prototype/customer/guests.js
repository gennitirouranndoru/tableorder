const guestButtons = document.querySelectorAll(".guest-count");
const startButton = document.querySelector("#start-button");

let guestCount = null;

guestButtons.forEach((button) => {
  button.addEventListener("click", () => {
    guestCount = Number(button.dataset.guestCount);
    guestButtons.forEach((item) => {
      item.setAttribute("aria-pressed", item === button ? "true" : "false");
    });
    startButton.disabled = false;
  });
});

startButton.addEventListener("click", () => {
  if (guestCount === null) {
    return;
  }
  const params = new URLSearchParams({ guestCount: String(guestCount) });
  window.location.href = `menu.html?${params.toString()}`;
});
