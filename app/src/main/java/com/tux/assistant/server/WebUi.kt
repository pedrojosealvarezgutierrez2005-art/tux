package com.tux.assistant.server

/** The page another device opens: pair once, then chat with Tux. */
object WebUi {

    val page: String = """
<!doctype html>
<html lang="es">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Tux</title>
<style>
  :root { color-scheme: dark; }
  * { box-sizing: border-box; }
  body { margin: 0; font-family: system-ui, sans-serif; background: #06090c; color: #e8f3ee;
         display: flex; flex-direction: column; height: 100dvh; }
  header { padding: 14px 18px; border-bottom: 1px solid #1b2a33; display: flex; gap: 10px; align-items: center; }
  header b { font-size: 18px; letter-spacing: .5px; }
  header span { font-size: 12px; color: #7de2c3; }
  #log { flex: 1; overflow-y: auto; padding: 16px; display: flex; flex-direction: column; gap: 10px; }
  .msg { max-width: 88%; padding: 10px 14px; border-radius: 14px; line-height: 1.45; white-space: pre-wrap; }
  .me { align-self: flex-end; background: #123f36; }
  .tux { align-self: flex-start; background: #101a20; border: 1px solid #1b2a33; }
  footer { display: flex; gap: 8px; padding: 12px; border-top: 1px solid #1b2a33; }
  input { flex: 1; padding: 12px; border-radius: 12px; border: 1px solid #1b2a33; background: #0d151a; color: inherit; font-size: 16px; }
  button { padding: 12px 16px; border-radius: 12px; border: 0; background: #7de2c3; color: #05201a; font-weight: 600; font-size: 15px; }
  button:disabled { opacity: .5; }
  #pair { padding: 20px; display: none; flex-direction: column; gap: 12px; }
  #pair.show { display: flex; }
  small { color: #8ba6a1; }
</style>
</head>
<body>
<header><b>Tux</b><span id="status">conectando…</span></header>

<div id="pair">
  <small>Escribe el código de 6 dígitos que muestra el teléfono.</small>
  <input id="code" inputmode="numeric" maxlength="6" placeholder="Código">
  <input id="name" placeholder="Nombre de este dispositivo">
  <button id="pairBtn">Vincular</button>
  <small id="pairMsg"></small>
</div>

<div id="log"></div>

<footer>
  <input id="text" placeholder="Habla con Tux…" disabled>
  <button id="send" disabled>Enviar</button>
</footer>

<script>
var token = localStorage.getItem('tux_token') || '';
var log = document.getElementById('log');
var statusEl = document.getElementById('status');
var textEl = document.getElementById('text');
var sendBtn = document.getElementById('send');

function add(kind, text) {
  var div = document.createElement('div');
  div.className = 'msg ' + kind;
  div.textContent = text;
  log.appendChild(div);
  log.scrollTop = log.scrollHeight;
  return div;
}

function enableChat() {
  document.getElementById('pair').classList.remove('show');
  textEl.disabled = false;
  sendBtn.disabled = false;
  statusEl.textContent = 'vinculado';
}

if (token) enableChat(); else document.getElementById('pair').classList.add('show');

document.getElementById('pairBtn').onclick = function () {
  var code = document.getElementById('code').value.trim();
  var name = document.getElementById('name').value.trim() || 'Dispositivo';
  document.getElementById('pairMsg').textContent = 'Comprobando…';
  fetch('/api/pair', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ code: code, name: name })
  }).then(function (r) { return r.json(); }).then(function (data) {
    if (data.token) {
      token = data.token;
      localStorage.setItem('tux_token', token);
      document.getElementById('pairMsg').textContent = '';
      enableChat();
      add('tux', 'Vinculado. Ya puedes hablar conmigo.');
    } else {
      document.getElementById('pairMsg').textContent = data.error || 'Código incorrecto.';
    }
  }).catch(function () {
    document.getElementById('pairMsg').textContent = 'No pude conectar con el teléfono.';
  });
};

function send() {
  var text = textEl.value.trim();
  if (!text) return;
  textEl.value = '';
  add('me', text);
  var bubble = add('tux', '…');
  sendBtn.disabled = true;
  fetch('/api/chat', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'X-Tux-Token': token },
    body: JSON.stringify({ text: text })
  }).then(function (r) {
    if (r.status === 401) {
      localStorage.removeItem('tux_token');
      token = '';
      statusEl.textContent = 'sin vincular';
      document.getElementById('pair').classList.add('show');
      return { reply: 'Este dispositivo ya no está vinculado.' };
    }
    return r.json();
  }).then(function (data) {
    bubble.textContent = data.reply || data.error || 'Sin respuesta.';
  }).catch(function () {
    bubble.textContent = 'Error de conexión con el teléfono.';
  }).finally(function () {
    sendBtn.disabled = false;
    log.scrollTop = log.scrollHeight;
  });
}

sendBtn.onclick = send;
textEl.addEventListener('keydown', function (e) { if (e.key === 'Enter') send(); });

fetch('/api/info').then(function (r) { return r.json(); }).then(function (data) {
  statusEl.textContent = data.model || 'listo';
  if (!token) document.getElementById('pair').classList.add('show');
}).catch(function () {});
</script>
</body>
</html>
    """.trimIndent()
}
