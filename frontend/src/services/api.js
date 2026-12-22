const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

export async function api(path, { method = 'GET', body, key, allowMissing = false, signal } = {}) {
  const headers = {}
  if (method !== 'GET') {
    const { token } = await api('/auth/csrf')
    headers['X-CSRF-TOKEN'] = token
    if (body && !(body instanceof URLSearchParams)) {
      headers['Content-Type'] = 'application/json'
      body = JSON.stringify(body)
    }
  }
  if (key) headers['Idempotency-Key'] = key
  const attempts = key || method === 'GET' ? 3 : 1
  for (let attempt = 1; attempt <= attempts; attempt++) {
    try {
      const timeout = AbortSignal.timeout(12000)
      const response = await fetch('/api' + path, {
        headers,
        method,
        body,
        signal: signal ? AbortSignal.any([signal, timeout]) : timeout,
      })
      if (response.status === 204 || (allowMissing && response.status === 404)) return null
      if (!response.ok) {
        if (response.status === 401 && !path.startsWith('/auth/'))
          window.dispatchEvent(new Event('signedout'))
        const error = new Error('Request failed')
        error.status = response.status
        throw error
      }
      const text = await response.text()
      return text ? JSON.parse(text) : null
    } catch (error) {
      const temporary = !error.status || [408, 429, 500, 502, 503, 504].includes(error.status)
      if (signal?.aborted || !temporary || attempt === attempts) throw error
      await wait(350 * 2 ** (attempt - 1))
    }
  }
}

export function message(error) {
  return (
    {
      400: 'Check the details and try again.',
      401: 'Check your email and password.',
      403: 'Access denied. Refresh the page and sign in again.',
      409: 'The details have changed. Refresh and try again.',
    }[error.status] || 'Could not reach the service. Check your connection and try again.'
  )
}
