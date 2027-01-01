const form = document.getElementById('loginForm');
const usernameInput = document.getElementById('username');
const passwordInput = document.getElementById('password');
const usernameError = document.getElementById('usernameError');
const passwordError = document.getElementById('passwordError');
const formError = document.getElementById('formError');
const loginBtn = document.getElementById('loginBtn');
const loginBtnText = document.getElementById('loginBtnText');
const togglePassword = document.getElementById('togglePassword');

const USERNAME_RE = /^[A-Za-z0-9]{3,30}$/;
const HAS_LETTER = /[A-Za-z]/;
const HAS_DIGIT = /\d/;
const HAS_SPECIAL = /[^A-Za-z0-9]/;

function setFieldError(el, msg) { el.textContent = msg || ''; }
function clearErrors() {
  setFieldError(usernameError, '');
  setFieldError(passwordError, '');
  formError.textContent = '';
}

function validateUsername(username) {
  if (!username) return 'Username is required.';
  if (!USERNAME_RE.test(username)) return 'Use 3-30 letters/numbers only (no special characters).';
  return '';
}

function validatePassword(password) {
  if (!password) return 'Password is required.';
  if (password.length < 8) return 'Password must be at least 8 characters long.';
  if (!HAS_LETTER.test(password)) return 'Password must include at least one letter.';
  if (!HAS_DIGIT.test(password)) return 'Password must include at least one number.';
  if (!HAS_SPECIAL.test(password)) return 'Password must include at least one special character.';
  return '';
}

togglePassword.addEventListener('click', () => {
  const show = passwordInput.type === 'password';
  passwordInput.type = show ? 'text' : 'password';
  togglePassword.textContent = show ? 'Hide' : 'Show';
  togglePassword.setAttribute('aria-label', show ? 'Hide password' : 'Show password');
});

usernameInput.addEventListener('input', () => setFieldError(usernameError, validateUsername(usernameInput.value.trim())));
passwordInput.addEventListener('input', () => setFieldError(passwordError, validatePassword(passwordInput.value)));

async function checkAlreadyLoggedIn() {
  try {
    const res = await fetch('/api/auth', { credentials: 'same-origin' });
    const data = await res.json();
    if (data && data.loggedIn) window.location.replace('/');
  } catch (_) {}
}

form.addEventListener('submit', async (e) => {
  e.preventDefault();
  clearErrors();

  const username = usernameInput.value.trim();
  const password = passwordInput.value;

  const uErr = validateUsername(username);
  const pErr = validatePassword(password);
  setFieldError(usernameError, uErr);
  setFieldError(passwordError, pErr);
  if (uErr || pErr) return;

  loginBtn.disabled = true;
  loginBtnText.textContent = 'Signing in...';
  try {
    const res = await fetch('/api/login', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      credentials: 'same-origin',
      body: JSON.stringify({ username, password })
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok || !data.ok) {
      const errors = data.errors || {};
      setFieldError(usernameError, errors.username || '');
      setFieldError(passwordError, errors.password || '');
      formError.textContent = data.error || (!errors.username && !errors.password ? 'Login failed. Please check your details.' : '');
      return;
    }
    window.location.replace('/');
  } catch (err) {
    formError.textContent = 'Could not connect. Please try again.';
  } finally {
    loginBtn.disabled = false;
    loginBtnText.textContent = 'Sign in';
  }
});

checkAlreadyLoggedIn();
