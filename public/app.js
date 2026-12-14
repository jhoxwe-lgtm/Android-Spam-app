const $ = (id) => document.getElementById(id);

const el = {
  msg: $("msg"),
  phone: $("phone"),
  times: $("times"),
  every: $("every"),
  autoopen: $("autoopen"),
  vibrate: $("vibrate"),
  start: $("start"),
  stop: $("stop"),
  status: $("status"),
  round: $("round"),
  countdown: $("countdown"),
  barFill: $("barFill"),
  statusText: $("statusText"),
  again: $("again"),
  toast: $("toast"),
};

const KEY = "mensaje-repetido-v1";
let session = null;   // { start, interval, total, next, message, phone, autoOpen }
let ticker = null;
let wakeLock = null;
let lastLink = "";
let toastTimer = null;

/* ---------- utilidades ---------- */

function digits(str) {
  return (str || "").replace(/[^\d]/g, "");
}

function showToast(text) {
  el.toast.textContent = text;
  el.toast.classList.add("show");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => el.toast.classList.remove("show"), 2600);
}

function buildLink(message, phone) {
  const base = phone ? `https://wa.me/${phone}` : "https://wa.me/";
  return `${base}?text=${encodeURIComponent(message)}`;
}

function saveSettings() {
  try {
    localStorage.setItem(KEY, JSON.stringify({
      msg: el.msg.value,
      phone: el.phone.value,
      times: el.times.value,
      every: el.every.value,
      autoopen: el.autoopen.checked,
      vibrate: el.vibrate.checked,
    }));
  } catch (_) {}
}

function loadSettings() {
  let data = {};
  try { data = JSON.parse(localStorage.getItem(KEY) || "{}"); } catch (_) {}
  if (data.msg) el.msg.value = data.msg;
  if (data.phone) el.phone.value = data.phone;
  if (data.times) el.times.value = data.times;
  if (data.every) el.every.value = data.every;
  if (typeof data.autoopen === "boolean") el.autoopen.checked = data.autoopen;
  if (typeof data.vibrate === "boolean") el.vibrate.checked = data.vibrate;
}

async function requestWakeLock() {
  try {
    if ("wakeLock" in navigator && navigator.wakeLock.request) {
      wakeLock = await navigator.wakeLock.request("screen");
      wakeLock.addEventListener("release", () => { wakeLock = null; });
    }
  } catch (_) {}
}

function releaseWakeLock() {
  try { if (wakeLock) wakeLock.release(); } catch (_) {}
  wakeLock = null;
}

async function askNotifications() {
  try {
    if ("Notification" in window && Notification.permission === "default") {
      await Notification.requestPermission();
    }
  } catch (_) {}
}

function notify(title, body) {
  try {
    if ("Notification" in window && Notification.permission === "granted" && document.hidden) {
      new Notification(title, { body, icon: "icon-192.png", tag: "repetido" });
    }
  } catch (_) {}
}

/* ---------- sesión ---------- */

function readForm() {
  const message = el.msg.value.trim();
  if (!message) {
    showToast("Escribe un mensaje primero.");
    el.msg.focus();
    return null;
  }
  const total = Math.min(99, Math.max(1, parseInt(el.times.value, 10) || 1));
  const secs = Math.min(3600, Math.max(0.5, parseFloat(el.every.value) || 5));
  el.times.value = total;
  el.every.value = secs;

  return {
    message,
    phone: digits(el.phone.value),
    total,
    interval: Math.round(secs * 1000),
  };
}

function start() {
  const form = readForm();
  if (!form) return;

  saveSettings();
  askNotifications();
  requestWakeLock();

  session = {
    start: Date.now(),
    interval: form.interval,
    total: form.total,
    next: 2,
    fired: 0,
    autoOpen: el.autoopen.checked,
    vibrateOn: el.vibrate.checked,
    message: form.message,
    phone: form.phone,
  };
  lastLink = buildLink(form.message, form.phone);

  el.status.hidden = false;
  el.start.hidden = true;
  el.stop.hidden = false;
  el.again.hidden = true;
  el.statusText.textContent = form.phone
    ? "Ronda enviada. Pulsa Enviar en WhatsApp y vuelve aquí."
    : "Pulsa Enviar en WhatsApp, elige el chat y vuelve aquí.";

  fireRound(1);

  if (session && session.fired >= session.total) return;
  startTicker();
}

function startTicker() {
  clearInterval(ticker);
  ticker = setInterval(loop, 150);
  loop();
}

function loop() {
  if (!session) return;
  const now = Date.now();
  const due = Math.floor((now - session.start) / session.interval) + 1;

  if (session.next <= session.total && due >= session.next) {
    const round = session.next;
    session.next = round + 1;
    // Resincroniza desde el envío real, para no lanzar varias rondas juntas.
    session.start = now - (round - 1) * session.interval;
    fireRound(round);
    if (!session) return;
    if (session.fired >= session.total) return finish();
  }
  paintCountdown(now);
}

function fireRound(round) {
  session.fired = round;
  el.round.textContent = `Ronda ${round} de ${session.total}`;
  el.barFill.style.width = `${Math.round((round / session.total) * 100)}%`;
  el.countdown.textContent = `${(session.interval / 1000).toFixed(session.interval % 1000 ? 1 : 0)} s`;
  notify(`Ronda ${round} de ${session.total}`, "Toca el aviso para volver a la app.");

  if (session.vibrateOn && navigator.vibrate) navigator.vibrate([160, 80, 160]);

  if (session.autoOpen) {
    openWhatsApp();
  } else {
    showToast(`Ronda ${round} de ${session.total}: pulsa Enviar en WhatsApp.`);
  }
}

function openWhatsApp() {
  try { window.location.href = lastLink; } catch (_) { window.open(lastLink, "_blank"); }
}

function paintCountdown(now) {
  if (!session || session.fired >= session.total) return;
  const dueAt = session.start + (session.next - 1) * session.interval;
  const left = Math.max(0, dueAt - now);
  el.countdown.textContent = `${(left / 1000).toFixed(left < 9500 ? 1 : 0)} s`;
}

function finish() {
  const total = session.total;
  clearInterval(ticker);
  ticker = null;
  releaseWakeLock();
  el.countdown.textContent = "✓";
  el.barFill.style.width = "100%";
  el.statusText.textContent = `Listo: ${total} ${total === 1 ? "ronda" : "rondas"}.`;
  el.stop.hidden = true;
  el.start.hidden = false;
  el.start.textContent = "Empezar de nuevo";
  el.again.hidden = false;
  showToast("Secuencia terminada.");
  session = null;
  saveSettings();
}

function stop() {
  const fired = session ? session.fired : 0;
  const total = session ? session.total : 0;
  clearInterval(ticker);
  ticker = null;
  releaseWakeLock();
  session = null;
  el.stop.hidden = true;
  el.start.hidden = false;
  el.start.textContent = "Iniciar";
  el.again.hidden = true;
  el.countdown.textContent = "—";
  el.statusText.textContent = fired
    ? `Detenido en la ronda ${fired} de ${total}.`
    : "Detenido. Listo para empezar.";
  showToast("Secuencia detenida.");
}

/* ---------- eventos ---------- */

el.start.addEventListener("click", start);
el.stop.addEventListener("click", stop);
el.again.addEventListener("click", () => {
  if (!lastLink) lastLink = buildLink(el.msg.value.trim(), digits(el.phone.value));
  openWhatsApp();
});
[el.msg, el.phone, el.times, el.every, el.autoopen, el.vibrate].forEach((input) => {
  input.addEventListener("change", saveSettings);
});

document.addEventListener("visibilitychange", () => {
  if (!document.hidden && session) loop();
});

if ("serviceWorker" in navigator) {
  window.addEventListener("load", () => {
    navigator.serviceWorker.register("sw.js").catch(() => {});
  });
}

loadSettings();
