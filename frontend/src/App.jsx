import React, { useEffect, useState } from 'react'
import { login, logout, me, getReports, giveConsent } from './api.js'

const box = {
  maxWidth: 560,
  margin: '60px auto',
  fontFamily: 'system-ui, sans-serif',
  border: '1px solid #ddd',
  borderRadius: 12,
  padding: 28
}
const btn = {
  padding: '10px 18px',
  borderRadius: 8,
  border: 'none',
  background: '#1e88e5',
  color: '#fff',
  cursor: 'pointer',
  fontSize: 15
}

export default function App() {
  const [user, setUser] = useState(null)
  const [loading, setLoading] = useState(true)
  const [reports, setReports] = useState(null)
  const [error, setError] = useState(null)

  // is the browser on the /consent route after a Yandex login
  const onConsentRoute = window.location.pathname.startsWith('/consent')

  async function refresh() {
    setLoading(true)
    const m = await me()
    setUser(m)
    setLoading(false)
  }

  useEffect(() => { refresh() }, [])

  async function loadReports() {
    setError(null)
    try {
      const r = await getReports()
      setReports(r)
      // the BFF rotated the session and set a new cookie, fully transparent here
    } catch (e) {
      setError(String(e.message))
    }
  }

  async function handleConsent() {
    await giveConsent()
    window.history.replaceState({}, '', '/')
    await refresh()
  }

  async function handleLogout() {
    await logout()
    setUser(null)
    setReports(null)
  }

  if (loading) return <div style={box}>Loading...</div>

  if (!user || !user.authenticated) {
    return (
      <div style={box}>
        <h2>BionicPRO</h2>
        <p>You are not signed in. Login runs entirely on the server, the browser only gets a session cookie.</p>
        <button style={btn} onClick={login}>Sign in</button>
      </div>
    )
  }

  if (onConsentRoute && user.needsConsent) {
    return (
      <div style={box}>
        <h2>Data sharing consent</h2>
        <p>You signed in with Yandex ID. BionicPRO would like to use your Yandex profile data
           (login, name, email) to set up your prosthetics service account.</p>
        <button style={btn} onClick={handleConsent}>I agree</button>
      </div>
    )
  }

  return (
    <div style={box}>
      <h2>Welcome, {user.username}</h2>
      <p>Signed in via {user.yandexLogin ? 'Yandex ID' : 'Keycloak'}. Session is server side.</p>
      <div style={{ display: 'flex', gap: 12 }}>
        <button style={btn} onClick={loadReports}>Get my report</button>
        <button style={{ ...btn, background: '#777' }} onClick={handleLogout}>Logout</button>
      </div>
      {error && <p style={{ color: '#c62828' }}>{error}</p>}
      {reports && (
        <div style={{ marginTop: 18 }}>
          <p style={{ margin: '0 0 6px' }}>
            Processed until <b>{reports.meta.processedUntil}</b>,{' '}
            {reports.meta.cached ? 'served from S3/CDN cache' : 'generated and stored in S3'}
          </p>
          <p style={{ margin: '0 0 8px', wordBreak: 'break-all' }}>
            CDN link: <a href={reports.meta.cdnUrl} target="_blank" rel="noreferrer">{reports.meta.cdnUrl}</a>
          </p>
          <pre style={{ background: '#f5f5f5', padding: 14, borderRadius: 8 }}>
            {JSON.stringify(reports.report || reports.meta, null, 2)}
          </pre>
        </div>
      )}
    </div>
  )
}
