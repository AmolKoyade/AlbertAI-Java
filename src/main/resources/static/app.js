const messagesEl = document.getElementById('messages');
const emptyState = document.getElementById('emptyState');
const promptInput = document.getElementById('promptInput');
const sendBtn = document.getElementById('sendBtn');
const fileInput = document.getElementById('fileInput');
const fileChip = document.getElementById('fileChip');
const fileNameEl = document.getElementById('fileName');
const fileInfoEl = document.getElementById('fileInfo');
const removeFileBtn = document.getElementById('removeFileBtn');
const summarizeBtn = document.getElementById('summarizeBtn');
const newChatBtn = document.getElementById('newChatBtn');
const logoutBtn = document.getElementById('logoutBtn');
const userBadge = document.getElementById('userBadge');
const statusLine = document.getElementById('statusLine');
const chatArea = document.getElementById('chatArea');

let currentUpload = null; // {name,size,image,ext}
let busy = false;

function esc(s) {
  return String(s ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

const LANG_LINE = /^(java|python|py|javascript|js|typescript|ts|c|cpp|c\+\+|c#|csharp|bash|sh|shell|html|css|sql|json|xml|go|rust|ruby|php|kotlin|swift)$/i;
const CODE_LINE = /(^\s*(import |package |public |private |protected |class |interface |def |function |const |let |var |#include|#import|using |return |if ?\(|for ?\(|while ?\(|print\(|System\.out|cout ?<<|echo |SELECT |FROM |WHERE )|\/\/|[{};]|=>|\(\)\s*\{)/;

function makeCodeBlock(lang, code) {
  const clean = String(code || '').replace(/\n$/, '');
  const label = (lang || 'code').slice(0, 20);
  return `<div class="code-block">` +
    `<div class="code-head"><span class="code-lang">${esc(label)}</span>` +
    `<button type="button" class="copy-btn" title="Copy code" aria-label="Copy code">` +
    `<svg class="icon-copy" width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="9" width="13" height="13" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/></svg>` +
    `<svg class="icon-check" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"><path d="M20 6L9 17l-5-5"/></svg>` +
    `<span class="copy-label">Copy</span></button></div>` +
    `<pre><code>${clean}</code></pre></div>`;
}

function detectPlainCode(text, addBlock) {
  const lines = text.split('\n');
  const out = [];
  let i = 0;
  while (i < lines.length) {
    // Case 1: a language label line (e.g. "java") followed by code lines
    if (LANG_LINE.test(lines[i].trim()) && i + 1 < lines.length && CODE_LINE.test(lines[i + 1])) {
      const lang = lines[i].trim();
      const buf = [];
      let j = i + 1;
      while (j < lines.length && (CODE_LINE.test(lines[j]) || lines[j].trim() === '')) {
        if (lines[j].trim() === '' && (j + 1 >= lines.length || !CODE_LINE.test(lines[j + 1]))) break;
        buf.push(lines[j]);
        j++;
      }
      while (buf.length && buf[buf.length - 1].trim() === '') buf.pop();
      if (buf.length) {
        out.push(`\u0000CODEBLOCK${addBlock(makeCodeBlock(lang, buf.join('\n')))}\u0000`);
        i = j;
        continue;
      }
    }
    // Case 2: 2+ consecutive code-like lines with no language label
    if (CODE_LINE.test(lines[i])) {
      const buf = [];
      let j = i;
      while (j < lines.length && CODE_LINE.test(lines[j])) { buf.push(lines[j]); j++; }
      if (buf.length >= 2) {
        out.push(`\u0000CODEBLOCK${addBlock(makeCodeBlock('code', buf.join('\n')))}\u0000`);
        i = j;
        continue;
      }
    }
    out.push(lines[i]);
    i++;
  }
  return out.join('\n');
}

function inlineFormat(s) {
  return s.replace(/`([^`]+)`/g, '<code>$1</code>')
          .replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>')
          .replace(/\*([^*\n]+)\*/g, '<em>$1</em>');
}

const SEPARATOR_ROW = /^\s*\|?\s*:?-{1,}:?\s*(\|\s*:?-{1,}:?\s*)+\|?\s*$/;

function splitTableRow(line) {
  let t = line.trim();
  if (t.startsWith('|')) t = t.slice(1);
  if (t.endsWith('|')) t = t.slice(0, -1);
  return t.split(/(?<!\\)\|/).map(c => c.replace(/\\\|/g, '|'));
}

function parseTables(text, addBlock) {
  const lines = text.split('\n');
  const out = [];
  let i = 0;
  while (i < lines.length) {
    if (lines[i].includes('|') && i + 1 < lines.length && SEPARATOR_ROW.test(lines[i + 1])) {
      const headers = splitTableRow(lines[i]);
      const aligns = splitTableRow(lines[i + 1]).map(c => {
        const t = c.trim();
        if (t.startsWith(':') && t.endsWith(':')) return 'center';
        if (t.endsWith(':')) return 'right';
        if (t.startsWith(':')) return 'left';
        return '';
      });
      const rows = [];
      let j = i + 2;
      while (j < lines.length && lines[j].includes('|') && lines[j].trim() !== '' && !SEPARATOR_ROW.test(lines[j])) {
        rows.push(splitTableRow(lines[j]));
        j++;
      }
      let html = '<div class="table-wrap"><table><thead><tr>';
      headers.forEach((h, c) => {
        html += `<th${aligns[c] ? ` style="text-align:${aligns[c]}"` : ''}>${inlineFormat(h.trim())}</th>`;
      });
      html += '</tr></thead><tbody>';
      rows.forEach(r => {
        html += '<tr>';
        headers.forEach((_, c) => {
          html += `<td${aligns[c] ? ` style="text-align:${aligns[c]}"` : ''}>${inlineFormat((r[c] || '').trim())}</td>`;
        });
        html += '</tr>';
      });
      html += '</tbody></table></div>';
      out.push(`\u0000CODEBLOCK${addBlock(html)}\u0000`);
      i = j;
      continue;
    }
    out.push(lines[i]);
    i++;
  }
  return out.join('\n');
}

function renderMarkdown(text) {
  if (text == null) return '';
  let s = esc(text);
  const codeBlocks = [];
  const addBlock = (html) => codeBlocks.push(html) - 1;
  // fenced code -> protected placeholder with header + Copy button
  s = s.replace(/```([A-Za-z0-9_+#.-]*)\s*\n?([\s\S]*?)```/g, (_, lang, code) =>
    `\u0000CODEBLOCK${addBlock(makeCodeBlock(lang || 'code', code))}\u0000`);
  // markdown tables -> protected placeholder (before code heuristics)
  s = parseTables(s, addBlock);
  // unfenced / plain code blocks
  s = detectPlainCode(s, addBlock);
  // inline code / bold / italic
  s = inlineFormat(s);
  // headings
  s = s.replace(/^### (.*)$/gm, '<h3>$1</h3>');
  s = s.replace(/^## (.*)$/gm, '<h2>$1</h2>');
  s = s.replace(/^# (.*)$/gm, '<h1>$1</h1>');
  // bullets
  s = s.replace(/(?:^|\n)- (.*?)(?=\n(?!- )|\n?$)/g, '\n<li>$1</li>');
  s = s.replace(/(<li>[\s\S]*?<\/li>)/g, (m) => `<ul>${m}</ul>`);
  s = s.replace(/<\/ul>\s*<ul>/g, '');
  // paragraphs / line breaks
  const blocks = s.split(/\n\n+/).map(b => b.trim()).filter(Boolean).map(b => {
    if (/^\u0000CODEBLOCK\d+\u0000$/.test(b) || b.startsWith('<ul>') || b.startsWith('<h1') || b.startsWith('<h2') || b.startsWith('<h3')) return b;
    return `<p>${b.replace(/\n/g, '<br>')}</p>`;
  });
  return blocks.join('').replace(/\u0000CODEBLOCK(\d+)\u0000/g, (_, i) => codeBlocks[Number(i)]);
}

async function copyText(text) {
  try {
    if (navigator.clipboard && window.isSecureContext) {
      await navigator.clipboard.writeText(text);
      return true;
    }
  } catch (_) {}
  try {
    const ta = document.createElement('textarea');
    ta.value = text;
    ta.style.position = 'fixed';
    ta.style.left = '-9999px';
    document.body.appendChild(ta);
    ta.select();
    const ok = document.execCommand('copy');
    ta.remove();
    return ok;
  } catch (_) { return false; }
}

function scrollToBottom() {
  requestAnimationFrame(() => { chatArea.scrollTop = chatArea.scrollHeight; window.scrollTo(0, document.body.scrollHeight); });
}

function setEmptyState() {
  const hasMsgs = messagesEl.children.length > 0;
  emptyState.classList.toggle('hidden', hasMsgs);
}

function addMessage(role, content, opts = {}) {
  const div = document.createElement('div');
  div.className = `msg ${role}`;
  if (opts.imageBase64) {
    const img = document.createElement('img');
    img.className = 'generated';
    img.src = `data:image/png;base64,${opts.imageBase64}`;
    img.alt = opts.caption || 'Generated image';
    div.appendChild(img);
    if (opts.caption) {
      const cap = document.createElement('div');
      cap.className = 'caption';
      cap.textContent = opts.caption;
      div.appendChild(cap);
    }
    if (content) {
      const t = document.createElement('div');
      t.className = 'caption';
      t.textContent = content;
      div.appendChild(t);
    }
  } else {
    const md = document.createElement('div');
    md.className = 'md';
    md.innerHTML = renderMarkdown(content);
    div.appendChild(md);
  }
  messagesEl.appendChild(div);
  setEmptyState();
  scrollToBottom();
  return div;
}

function updateAssistantMessage(div, content) {
  let md = div.querySelector('.md');
  if (!md) { md = document.createElement('div'); md.className = 'md'; div.appendChild(md); }
  md.innerHTML = renderMarkdown(content);
  scrollToBottom();
}

function setStatus(text) { statusLine.textContent = text || ''; }

function setBusy(v) {
  busy = v;
  sendBtn.disabled = v;
  promptInput.disabled = v;
  newChatBtn.disabled = v;
  summarizeBtn.disabled = v;
  removeFileBtn.disabled = v;
  fileInput.disabled = v;
}

function formatSize(bytes) {
  const kb = Math.round((bytes || 0) / 1024);
  return kb < 1024 ? `${kb} KB` : `${(kb / 1024).toFixed(1)} MB`;
}

function showUpload(upload) {
  currentUpload = upload;
  if (!upload) {
    fileChip.classList.add('hidden');
    summarizeBtn.classList.add('hidden');
    return;
  }
  fileNameEl.textContent = upload.name || 'file';
  fileInfoEl.textContent = `${upload.ext || 'FILE'} • ${formatSize(upload.size)} • Ready for questions`;
  fileChip.classList.remove('hidden');
  summarizeBtn.classList.toggle('hidden', !!upload.image);
}

async function loadState() {
  try {
    const res = await fetch('/api/state', { credentials: 'same-origin' });
    if (res.status === 401) { window.location.replace('/login.html'); return; }
    const data = await res.json();
    if (data && data.username) {
      userBadge.textContent = data.username;
      userBadge.title = 'Signed in as ' + data.username;
      userBadge.classList.remove('hidden');
    }
    messagesEl.innerHTML = '';
    (data.messages || []).forEach(m => {
      if (m.kind === 'image' && m.imageBase64) addMessage(m.role, m.content || '', { imageBase64: m.imageBase64, caption: m.caption || '' });
      else addMessage(m.role, m.content || '');
    });
    showUpload(data.upload || null);
    setEmptyState();
  } catch (e) {
    console.error(e);
  }
}

async function uploadFile(file) {
  const fd = new FormData();
  fd.append('file', file);
  setStatus('Uploading file...');
  try {
    const res = await fetch('/api/upload', { method: 'POST', body: fd, credentials: 'same-origin' });
    if (res.status === 401) { window.location.replace('/login.html'); return null; }
    const data = await res.json();
    if (!res.ok) throw new Error(data.error || 'Upload failed');
    showUpload(data);
    setStatus('📎 Attached: ' + (data.name || 'file') + ' — ready for questions');
    return data;
  } catch (e) {
    setStatus('Upload failed: ' + (e.message || 'unknown error'));
    alert(e.message || 'Upload failed');
    return null;
  } finally {
    fileInput.value = '';
  }
}

async function removeUpload() {
  await fetch('/api/remove-upload', { method: 'POST', credentials: 'same-origin' });
  showUpload(null);
  setStatus('File removed');
}

async function newChat() {
  await fetch('/api/new-chat', { method: 'POST', credentials: 'same-origin' });
  messagesEl.innerHTML = '';
  showUpload(null);
  setStatus('');
  setEmptyState();
  promptInput.value = '';
  autoResize();
}

async function logout() {
  try { await fetch('/api/logout', { method: 'POST', credentials: 'same-origin' }); } catch (_) {}
  window.location.replace('/login.html');
}

function autoResize() {
  promptInput.style.height = 'auto';
  promptInput.style.height = Math.min(promptInput.scrollHeight, 180) + 'px';
}

async function sendChat(prompt, opts = {}) {
  if (busy) return;
  const payload = { prompt: prompt || '', summarize: !!opts.summarize };
  if (opts.uploadName) payload.uploadName = opts.uploadName;

  // For summarize, display is handled by server event? server sends "user" event.
  // For normal send we also rely on server "user" event.
  setBusy(true);
  setStatus('');
  let assistantDiv = null;
  let assistantText = '';

  try {
    const res = await fetch('/api/chat', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      credentials: 'same-origin',
      body: JSON.stringify(payload)
    });

    if (res.status === 401) { window.location.replace('/login.html'); return; }

    if (!res.ok || !res.body) {
      const err = await res.text();
      addMessage('assistant', 'Sorry, I ran into an issue. Please try again.');
      setStatus(err || 'Request failed');
      return;
    }

    const reader = res.body.getReader();
    const decoder = new TextDecoder();
    let buffer = '';

    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, { stream: true });
      const parts = buffer.split(/\r?\n\r?\n/);
      buffer = parts.pop() || '';
      for (const part of parts) {
        handleSsePart(part);
      }
    }
    if (buffer.trim()) handleSsePart(buffer);

  } catch (e) {
    if (!assistantDiv) addMessage('assistant', 'Sorry, I ran into an issue. Please try again.');
    setStatus(String(e.message || e));
  } finally {
    setBusy(false);
    setStatus('');
    promptInput.focus();
  }

  function handleSsePart(part) {
    const lines = part.split(/\r?\n/);
    let event = 'message';
    const dataLines = [];
    for (const line of lines) {
      // Spring's SseEmitter writes "data:<value>" with NO space after the colon.
      // Preserve leading/trailing whitespace: streamed tokens can be just " ".
      if (line.startsWith('event:')) event = line.slice(6).trim();
      else if (line.startsWith('data:')) dataLines.push(line.slice(5));
    }
    const data = dataLines.join('\n');
    if (event === 'user') {
      addMessage('user', data);
    } else if (event === 'status') {
      setStatus(data);
    } else if (event === 'delta') {
      if (!assistantDiv) { assistantDiv = addMessage('assistant', ''); assistantText = ''; }
      assistantText += data;
      updateAssistantMessage(assistantDiv, assistantText);
    } else if (event === 'image') {
      try {
        const obj = JSON.parse(data);
        addMessage('assistant', obj.content || '', { imageBase64: obj.imageBase64, caption: obj.caption || '' });
      } catch {
        addMessage('assistant', data);
      }
    } else if (event === 'error') {
      if (!assistantDiv) {
        addMessage('assistant', data || 'Sorry, I ran into an issue. Please try again.');
      } else if (!assistantText) {
        updateAssistantMessage(assistantDiv, data || 'Sorry, I ran into an issue. Please try again.');
      }
      setStatus('');
    } else if (event === 'upload_cleared') {
      showUpload(null);
    } else if (event === 'done') {
      // no-op
    }
  }
}

fileInput.addEventListener('change', async (e) => {
  const file = e.target.files && e.target.files[0];
  if (file) await uploadFile(file);
});

removeFileBtn.addEventListener('click', async () => { await removeUpload(); });
newChatBtn.addEventListener('click', async () => { await newChat(); });
logoutBtn.addEventListener('click', async () => { await logout(); });

summarizeBtn.addEventListener('click', async () => {
  if (!currentUpload || currentUpload.image) return;
  await sendChat('', { summarize: true, uploadName: currentUpload.name });
});

sendBtn.addEventListener('click', async () => {
  const text = promptInput.value.trim();
  if (!text && !currentUpload) return;
  promptInput.value = '';
  autoResize();
  await sendChat(text, { uploadName: currentUpload ? currentUpload.name : null });
});

promptInput.addEventListener('keydown', (e) => {
  if (e.key === 'Enter' && !e.shiftKey) {
    e.preventDefault();
    sendBtn.click();
  }
});
promptInput.addEventListener('input', autoResize);

// Event delegation: code blocks are re-rendered while streaming, so listen on the parent.
messagesEl.addEventListener('click', async (e) => {
  const btn = e.target.closest('.copy-btn');
  if (!btn) return;
  const block = btn.closest('.code-block');
  const code = block ? (block.querySelector('code')?.textContent || '') : '';
  const ok = await copyText(code);
  const label = btn.querySelector('.copy-label');
  btn.classList.toggle('copied', ok);
  btn.classList.toggle('failed', !ok);
  if (label) label.textContent = ok ? 'Copied!' : 'Failed';
  btn.setAttribute('aria-label', ok ? 'Copied' : 'Copy failed');
  clearTimeout(btn._copyTimer);
  btn._copyTimer = setTimeout(() => {
    btn.classList.remove('copied', 'failed');
    if (label) label.textContent = 'Copy';
    btn.setAttribute('aria-label', 'Copy code');
  }, 1800);
});

loadState();
autoResize();
