const AUTH_KEY = "tableorder-prototype-admin-auth";
const INITIAL_PASSWORD = "a1234567";
const MAX_FAILED_LOGIN_COUNT = 5;
const LOCK_DURATION_MS = 15 * 60 * 1000;

const form = document.querySelector("#login-form");
const passwordInput = document.querySelector("#password");
const loginButton = document.querySelector("#login-button");
const loginMessage = document.querySelector("#login-message");

let unlockTimer = 0;

function emptyAuth() {
  return {
    loggedIn: false,
    loggedInAt: null,
    failedLoginCount: 0,
    lockedUntil: null,
  };
}

function readAuth() {
  try {
    const value = JSON.parse(sessionStorage.getItem(AUTH_KEY));
    if (!value || typeof value !== "object") {
      return emptyAuth();
    }
    return {
      loggedIn: value.loggedIn === true,
      loggedInAt: typeof value.loggedInAt === "string" ? value.loggedInAt : null,
      failedLoginCount: Number.isInteger(value.failedLoginCount) ? value.failedLoginCount : 0,
      lockedUntil: typeof value.lockedUntil === "string" ? value.lockedUntil : null,
    };
  } catch (error) {
    return emptyAuth();
  }
}

function writeAuth(auth) {
  sessionStorage.setItem(AUTH_KEY, JSON.stringify(auth));
}

function isLocked(auth) {
  if (!auth.lockedUntil) {
    return false;
  }
  return new Date(auth.lockedUntil).getTime() > Date.now();
}

function clearExpiredLock(auth) {
  if (!auth.lockedUntil || isLocked(auth)) {
    return auth;
  }
  const next = {
    loggedIn: auth.loggedIn,
    loggedInAt: auth.loggedInAt,
    failedLoginCount: 0,
    lockedUntil: null,
  };
  writeAuth(next);
  return next;
}

function lockMessage(lockedUntil) {
  const time = new Intl.DateTimeFormat("ja-JP", {
    timeZone: "Asia/Tokyo",
    hour: "2-digit",
    minute: "2-digit",
    hourCycle: "h23",
  }).format(new Date(lockedUntil));
  return `5回連続でログインに失敗したため、15分間ログインできません。\n${time}までお待ちください。`;
}

function showMessage(text) {
  loginMessage.textContent = text;
  loginMessage.hidden = text === "";
}

function scheduleUnlock(auth) {
  window.clearTimeout(unlockTimer);
  if (!isLocked(auth)) {
    return;
  }
  const delay = new Date(auth.lockedUntil).getTime() - Date.now();
  unlockTimer = window.setTimeout(() => {
    const current = clearExpiredLock(readAuth());
    render(current);
  }, Math.max(delay, 0));
}

function render(auth, failureMessage) {
  const locked = isLocked(auth);
  passwordInput.disabled = locked;
  loginButton.disabled = locked;
  passwordInput.setAttribute("aria-invalid", failureMessage || locked ? "true" : "false");
  if (locked) {
    showMessage(lockMessage(auth.lockedUntil));
  } else {
    showMessage(failureMessage || "");
  }
  scheduleUnlock(auth);
}

let auth = clearExpiredLock(readAuth());
render(auth);

form.addEventListener("submit", (event) => {
  event.preventDefault();
  auth = clearExpiredLock(readAuth());
  if (isLocked(auth)) {
    render(auth);
    return;
  }

  const password = passwordInput.value;
  if (password === INITIAL_PASSWORD) {
    const loggedInAt = new Date().toISOString();
    auth = {
      loggedIn: true,
      loggedInAt,
      failedLoginCount: 0,
      lockedUntil: null,
    };
    writeAuth(auth);
    window.location.href = "dashboard.html";
    return;
  }

  const failedLoginCount = auth.failedLoginCount + 1;
  auth = {
    loggedIn: auth.loggedIn,
    loggedInAt: auth.loggedInAt,
    failedLoginCount,
    lockedUntil: failedLoginCount >= MAX_FAILED_LOGIN_COUNT
      ? new Date(Date.now() + LOCK_DURATION_MS).toISOString()
      : null,
  };
  writeAuth(auth);
  render(auth, "パスワードが正しくありません");
  passwordInput.focus();
});
