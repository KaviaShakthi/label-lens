/**
 * Single entry point for backend calls.
 * - The session lives in an HttpOnly cookie set by the server (never readable here).
 * - State-changing requests send the CSRF token from the XSRF-TOKEN cookie in X-XSRF-TOKEN.
 * - Every failure (HTTP error, timeout, network) becomes an ApiError with a readable message,
 *   status, code and optional retryAfter (seconds).
 */
const BASE_URL = import.meta.env.VITE_API_BASE_URL ?? "";
const CSRF_COOKIE = "XSRF-TOKEN";
const CSRF_HEADER = "X-XSRF-TOKEN";
const MUTATING = new Set(["POST", "PUT", "PATCH", "DELETE"]);

// Sessions used to be stored in localStorage; remove anything left from older versions.
try {
  localStorage.removeItem("labellens.session");
} catch {
  // storage unavailable (private mode)
}

export class ApiError extends Error {
  constructor({ status = 0, code = "UNKNOWN", message, retryAfter = null, fieldErrors = [] }) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.code = code;
    this.retryAfter = retryAfter;
    this.fieldErrors = fieldErrors;
  }
}

const DEFAULT_MESSAGES = {
  400: "Some of the information sent was invalid.",
  401: "Please sign in to continue.",
  403: "You don't have access to this.",
  404: "We couldn't find that.",
  410: "This item has expired.",
  413: "That upload is too large.",
  415: "That file type isn't supported.",
  422: "Please check the information and try again.",
  429: "Too many requests right now. Please wait a moment and try again.",
  500: "Something went wrong on the server.",
  502: "The AI service returned an unexpected response.",
  503: "A required service is unavailable right now.",
  504: "The request took too long.",
};

function readCookie(name) {
  return document.cookie
    .split(";")
    .map((part) => part.trim())
    .find((part) => part.startsWith(`${name}=`))
    ?.slice(name.length + 1);
}

let csrfPromise = null;
async function ensureCsrfToken(force = false) {
  const existing = readCookie(CSRF_COOKIE);
  if (existing && !force) return decodeURIComponent(existing);
  if (!csrfPromise) {
    csrfPromise = fetch(`${BASE_URL}/api/auth/csrf`, { credentials: "include", headers: { Accept: "application/json" } })
      .then(async (response) => {
        const body = await response.json().catch(() => ({}));
        return readCookie(CSRF_COOKIE) ? decodeURIComponent(readCookie(CSRF_COOKIE)) : body.token;
      })
      .finally(() => {
        csrfPromise = null;
      });
  }
  return csrfPromise;
}

export async function request(path, { method = "GET", body, formData, timeout = 30000, signal, auth = true, retryCsrf = true } = {}) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort("timeout"), timeout);
  const abortFromCaller = () => controller.abort("cancelled");
  signal?.addEventListener("abort", abortFromCaller);

  const headers = { Accept: "application/json" };
  if (body !== undefined) headers["Content-Type"] = "application/json";

  let response;
  try {
    if (MUTATING.has(method)) {
      const token = await ensureCsrfToken();
      if (token) headers[CSRF_HEADER] = token;
    }
    response = await fetch(`${BASE_URL}${path}`, {
      method,
      headers,
      credentials: "include",
      body: formData ?? (body === undefined ? undefined : JSON.stringify(body)),
      signal: controller.signal,
    });
  } catch (error) {
    if (controller.signal.aborted && controller.signal.reason === "timeout") {
      throw new ApiError({ code: "TIMEOUT", message: "The request took too long. Check your connection and try again." });
    }
    if (controller.signal.aborted) {
      throw new ApiError({ code: "CANCELLED", message: "Request cancelled." });
    }
    throw new ApiError({
      code: "NETWORK_ERROR",
      message: "Can't reach Label Lens. Check your internet connection and that the server is running.",
      cause: error,
    });
  } finally {
    clearTimeout(timer);
    signal?.removeEventListener("abort", abortFromCaller);
  }

  if (response.status === 204) return null;

  const raw = await response.text();
  let data = null;
  if (raw) {
    try {
      data = JSON.parse(raw);
    } catch {
      data = null;
    }
  }

  if (!response.ok) {
    if (response.status === 403 && data?.code === "CSRF_INVALID" && retryCsrf) {
      await ensureCsrfToken(true);
      return request(path, { method, body, formData, timeout, signal, auth, retryCsrf: false });
    }
    const retryHeader = Number(response.headers.get("Retry-After"));
    const error = new ApiError({
      status: response.status,
      code: data?.code ?? `HTTP_${response.status}`,
      message: data?.message ?? DEFAULT_MESSAGES[response.status] ?? `Request failed (HTTP ${response.status}).`,
      retryAfter: data?.retryAfterSeconds ?? (Number.isFinite(retryHeader) && retryHeader > 0 ? retryHeader : null),
      fieldErrors: data?.fieldErrors ?? [],
    });
    if (response.status === 401 && auth) {
      window.dispatchEvent(new CustomEvent("labellens:unauthorized"));
    }
    throw error;
  }

  if (raw && data === null) {
    throw new ApiError({ status: response.status, code: "INVALID_RESPONSE", message: "The server sent a response Label Lens could not read." });
  }
  return data;
}

export const authApi = {
  register: (payload) => request("/api/auth/register", { method: "POST", body: payload, auth: false }),
  login: (payload) => request("/api/auth/login", { method: "POST", body: payload, auth: false }),
  logout: () => request("/api/auth/logout", { method: "POST" }),
  me: () => request("/api/auth/me", { auth: false }),
};

export const accountApi = {
  update: (payload) => request("/api/account", { method: "PUT", body: payload }),
  changePassword: (payload) => request("/api/account/password", { method: "PUT", body: payload }),
  logoutEverywhere: () => request("/api/account/logout-all", { method: "POST" }),
  remove: (password) => request("/api/account", { method: "DELETE", body: { password } }),
};

export const profileApi = {
  get: () => request("/api/profile"),
  save: (profile) => request("/api/profile", { method: "PUT", body: profile }),
  clear: () => request("/api/profile", { method: "DELETE" }),
};

export const extractionApi = {
  /** Uploads a label photo; the server runs OCR first and an AI image reader only if OCR fails. */
  extract: (file, role = "label", signal) => {
    const formData = new FormData();
    formData.append("image", file, file.name || "label.jpg");
    return request(`/api/extractions?role=${encodeURIComponent(role)}`, { method: "POST", formData, timeout: 150000, signal });
  },
  visionRetry: (id) => request(`/api/extractions/${encodeURIComponent(id)}/vision`, { method: "POST", timeout: 120000 }),
};

export const scanApi = {
  analyze: (payload, signal) => request("/api/analyze", { method: "POST", body: payload, timeout: 200000, signal }),
  rateLimit: () => request("/api/analyze/rate-limit"),
  list: () => request("/api/scans"),
  stats: () => request("/api/scans/stats"),
  get: (id) => request(`/api/scans/${encodeURIComponent(id)}`),
  remove: (id) => request(`/api/scans/${encodeURIComponent(id)}`, { method: "DELETE" }),
  clear: () => request("/api/scans", { method: "DELETE" }),
  alternatives: (id, refresh = false) =>
    request(`/api/scans/${encodeURIComponent(id)}/alternatives?refresh=${refresh}`, { method: "POST", timeout: 90000 }),
};

export const productApi = {
  lookup: (barcode, category) =>
    request(`/api/products/lookup?barcode=${encodeURIComponent(barcode)}&category=${encodeURIComponent(category)}`, { timeout: 45000 }),
};

export const healthApi = {
  get: () => request("/api/health", { auth: false, timeout: 8000 }),
};
