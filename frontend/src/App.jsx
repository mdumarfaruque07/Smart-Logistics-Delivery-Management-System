import React, { useState, useEffect } from 'react'
import { Package, LogOut, ArrowRight, Mail, LockKeyhole, Eye, EyeOff } from 'lucide-react'
import illustration from './assets/delivery.png'
import { api, message } from './services/api'
import Customer from './pages/Customer'
import Partner from './pages/Partner'
import Admin from './pages/Admin'

function Brand() {
  return (
    <div className="brand">
      <span>
        <Package size={26} />
      </span>
      Parcelway
    </div>
  )
}

function Login({ onLogin, initialError }) {
  const [register, setRegister] = useState(false)
  const [visible, setVisible] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(initialError)
  const [email, setEmail] = useState(localStorage.getItem('parcelway.email') || '')
  const [remember, setRemember] = useState(Boolean(email))
  async function submit(event) {
    event.preventDefault()
    const password = event.target.elements.password.value
    setBusy(true)
    setError('')
    try {
      if (register) await api('/auth/register', { method: 'POST', body: { email, password } })
      await api('/auth/login', { method: 'POST', body: new URLSearchParams({ email, password }) })
      if (remember) localStorage.setItem('parcelway.email', email)
      else localStorage.removeItem('parcelway.email')
      onLogin(await api('/auth/me'))
    } catch (err) {
      setError(err.status === 409 ? 'This email is already registered. Sign in instead.' : message(err))
    } finally {
      setBusy(false)
    }
  }
  return (
    <main className="login">
      <section className="login-pane">
        <Brand />
        <form className="auth" onSubmit={submit}>
          <h1>{register ? 'Create account' : 'Welcome back'}</h1>
          <p>
            {register
              ? 'Create a customer account to place and track orders.'
              : 'Sign in to manage your orders and deliveries.'}
          </p>
          <label>
            Email address
            <div className="field">
              <Mail />
              <input
                type="email"
                required
                autoComplete="email"
                placeholder="you@example.com"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
              />
            </div>
          </label>
          <label htmlFor="password">Password</label>
          <div className="field">
            <LockKeyhole />
            <input
              type={visible ? 'text' : 'password'}
              id="password"
              required
              minLength={register ? 12 : 1}
              maxLength={128}
              autoComplete={register ? 'new-password' : 'current-password'}
              placeholder={register ? 'At least 12 characters' : 'Enter your password'}
            />
            <button
              type="button"
              className="icon"
              aria-label={visible ? 'Hide password' : 'Show password'}
              onClick={() => setVisible(!visible)}
            >
              {visible ? <EyeOff /> : <Eye />}
            </button>
          </div>
          <label className="remember">
            <input type="checkbox" checked={remember} onChange={(e) => setRemember(e.target.checked)} />
            Remember my email
          </label>
          {error && <p role="alert">{error}</p>}
          <button disabled={busy} className="primary wide">
            {busy ? 'Please wait…' : register ? 'Create account' : 'Sign in'}
            <ArrowRight />
          </button>
          <div className="switch">
            {register ? 'Already have an account?' : 'New to Parcelway?'}{' '}
            <button
              type="button"
              disabled={busy}
              className="link"
              onClick={() => {
                setRegister(!register)
                setError('')
                setVisible(false)
              }}
            >
              {register ? 'Sign in' : 'Create account'}
            </button>
          </div>
        </form>
      </section>
      <img className="hero" src={illustration} alt="" />
    </main>
  )
}

export default function App() {
  const [user, setUser] = useState()
  const [error, setError] = useState('')
  useEffect(() => {
    api('/auth/me')
      .then(setUser)
      .catch((err) => {
        if (err.status !== 401) setError(message(err))
        setUser(null)
      })
    function expired() {
      setError('Your session expired. Sign in again.')
      setUser(null)
    }
    window.addEventListener('signedout', expired)
    return () => window.removeEventListener('signedout', expired)
  }, [])
  async function logout() {
    try {
      await api('/auth/logout', { method: 'POST' })
      setError('')
      setUser(null)
    } catch (err) {
      setError(message(err))
    }
  }
  if (user === undefined)
    return (
      <main className="loading">
        <Brand />
        Loading…
      </main>
    )
  if (!user)
    return (
      <Login
        initialError={error}
        onLogin={(account) => {
          setError('')
          setUser(account)
        }}
      />
    )
  const Page = { CUSTOMER: Customer, PARTNER: Partner, ADMIN: Admin }[user.role]
  return (
    <>
      <header>
        <div className="shell">
          <Brand />
          <div className="account">
            <span>{user.email}</span>
            <small>{user.role}</small>
          </div>
          <button className="quiet" onClick={logout}>
            <LogOut />
            Sign out
          </button>
        </div>
      </header>
      <main className="shell content">
        {error && <p role="alert">{error}</p>}
        <Page user={user} />
      </main>
    </>
  )
}
