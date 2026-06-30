// All calls go to bionicpro-auth (the BFF). We never touch Keycloak directly and we never
// hold an access or refresh token in the browser. The session cookie is HTTP-only, so this
// code cannot even read it. credentials: 'include' makes the browser send the cookie.

const AUTH_BASE = import.meta.env.VITE_AUTH_BASE || 'http://localhost:8081'

export function login() {
  // full page redirect, the whole OAuth handshake happens on the server
  window.location.href = `${AUTH_BASE}/auth/login`
}

export async function me() {
  const res = await fetch(`${AUTH_BASE}/auth/me`, { credentials: 'include' })
  if (res.status === 401) return null
  return res.json()
}

export async function getReports() {
  // The BFF returns a CDN link. The OLAP base is not queried again for an already
  // prepared report. We then download the report body from the CDN.
  const res = await fetch(`${AUTH_BASE}/api/reports/me`, { credentials: 'include' })
  if (!res.ok) throw new Error('reports request failed: ' + res.status)
  const meta = await res.json()

  let report = null
  try {
    const cdnRes = await fetch(meta.cdnUrl)
    if (cdnRes.ok) report = await cdnRes.json()
  } catch (e) {
    // CDN fetch is best effort, the link is still returned to the user
  }
  return { meta, report }
}

export async function giveConsent() {
  const res = await fetch(`${AUTH_BASE}/auth/consent`, {
    method: 'POST',
    credentials: 'include'
  })
  return res.ok
}

export async function logout() {
  await fetch(`${AUTH_BASE}/auth/logout`, { method: 'POST', credentials: 'include' })
}
