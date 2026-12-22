import React, { useState } from 'react'
import { MapPin, Truck, Check, Navigation } from 'lucide-react'
import useData from '../hooks/useData'
import { api, message } from '../services/api'
import Tracking from '../components/Tracking'

export default function Partner() {
  const locations = useData('/locations')
  const current = useData('/partners/me/location', 5000)
  const assignment = useData('/partners/me/assignment', 3000, true)
  const trip = assignment.data
  const [node, setNode] = useState('')
  const [busy, setBusy] = useState(false)
  const [feedback, setFeedback] = useState('')
  const [error, setError] = useState('')
  async function update(path, method, body, success) {
    setBusy(true)
    setFeedback('')
    setError('')
    try {
      await api(path, { method, body })
      setFeedback(success)
      setNode('')
    } catch (err) {
      setError(err.status === 409 ? 'Your assignment changed. Check its current status.' : message(err))
    } finally {
      assignment.refresh()
      current.refresh()
      setBusy(false)
    }
  }
  const pickup = trip?.status === 'ASSIGNED'
  const problem = error || current.error || locations.error || assignment.error
  return (
    <>
      <h1>Delivery desk</h1>
      {problem && <p role="alert">{problem}</p>}
      {feedback && <p role="status">{feedback}</p>}
      <div className="columns">
        <section className="panel stack">
          <h2 className="inline">
            <Navigation />
            Partner location
          </h2>
          <p>
            {trip
              ? 'On delivery'
              : current.data?.node
                ? 'Available at ' + current.data.node
                : 'Check in to receive a delivery.'}
          </p>
          {!trip && (
            <>
              <label>
                Current area
                <select value={node} onChange={(e) => setNode(e.target.value)}>
                  <option value="">Select location</option>
                  {locations.data?.map((name) => (
                    <option key={name}>{name}</option>
                  ))}
                </select>
              </label>
              <button
                className="primary"
                disabled={!node || busy}
                onClick={() => update('/partners/me/location', 'PUT', { node }, 'Location updated.')}
              >
                <MapPin />
                Check in
              </button>
            </>
          )}
        </section>
        <section className="panel stack">
          {trip ? (
            <>
              <Tracking trip={trip} />
              <button
                className="primary"
                disabled={busy}
                onClick={() =>
                  update(
                    '/partners/me/orders/' + trip.orderId + '/status',
                    'PATCH',
                    { status: pickup ? 'OUT_FOR_DELIVERY' : 'DELIVERED' },
                    pickup ? 'Pickup confirmed.' : 'Order #' + trip.orderId + ' delivered.',
                  )
                }
              >
                <Check />
                {pickup ? 'Confirm pickup' : 'Mark delivered'}
              </button>
            </>
          ) : (
            <div className="empty">
              <Truck size={38} />
              {assignment.data === null ? 'No active delivery' : 'Checking assignment…'}
            </div>
          )}
        </section>
      </div>
    </>
  )
}
