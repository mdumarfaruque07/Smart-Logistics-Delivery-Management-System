import React, { useState } from 'react'
import { PackagePlus, Plus, Trash2, ArrowRight, ChevronRight, PackageOpen } from 'lucide-react'
import { api, message } from '../services/api'
import useData from '../hooks/useData'
import Tracking, { Status } from '../components/Tracking'

function Checkout({ user, onPlaced }) {
  const products = useData('/products')
  const locations = useData('/locations')
  const [items, setItems] = useState([{ sku: '', quantity: 1 }])
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  function change(index, values) {
    setItems(items.map((item, i) => (i === index ? { ...item, ...values } : item)))
  }
  async function submit(event) {
    event.preventDefault()
    const form = new FormData(event.target)
    const body = {
      items: items.map(({ sku, quantity }) => ({ sku, quantity: Number(quantity) })),
      deliveryAddress: form.get('address').trim(),
      destinationNode: form.get('destination'),
      priority: form.get('priority'),
    }
    const storageKey = 'checkout:' + user.email
    const previous = JSON.parse(sessionStorage.getItem(storageKey) || 'null')
    const payload = JSON.stringify(body)
    const key = previous?.payload === payload ? previous.key : crypto.randomUUID()
    sessionStorage.setItem(storageKey, JSON.stringify({ payload, key }))
    setBusy(true)
    setError('')
    try {
      const order = await api('/orders', { method: 'POST', body, key })
      sessionStorage.removeItem(storageKey)
      onPlaced(order.orderId)
    } catch (err) {
      setError(
        err.status === 409
          ? 'No single warehouse can fill this order. Adjust the quantities.'
          : message(err),
      )
      products.refresh()
    } finally {
      setBusy(false)
    }
  }
  const problem = error || products.error || locations.error
  return (
    <form className="panel stack" onSubmit={submit}>
      <h2 className="inline">
        <PackagePlus />
        New order
      </h2>
      {products.data?.length === 0 && <p>No products yet. Ask the warehouse admin to add stock.</p>}
      {items.map((item, i) => {
        const product = products.data?.find((p) => p.sku === item.sku)
        return (
          <div className="line-item" key={i}>
            <label>
              Product
              <select required value={item.sku} onChange={(e) => change(i, { sku: e.target.value })}>
                <option value="">Select product</option>
                {products.data?.map((p) => (
                  <option
                    key={p.sku}
                    value={p.sku}
                    disabled={!p.available || items.some((it, j) => j !== i && it.sku === p.sku)}
                  >
                    {p.name} · {p.available} available
                  </option>
                ))}
              </select>
            </label>
            <label>
              Qty
              <input
                required
                type="number"
                min="1"
                max={product?.available}
                value={item.quantity}
                onChange={(e) => change(i, { quantity: e.target.value })}
              />
            </label>
            {items.length > 1 && (
              <button
                type="button"
                className="icon"
                aria-label="Remove item"
                onClick={() => setItems(items.filter((_, j) => j !== i))}
              >
                <Trash2 />
              </button>
            )}
          </div>
        )
      })}
      {items.length < products.data?.length && (
        <button
          className="link inline"
          type="button"
          onClick={() => setItems([...items, { sku: '', quantity: 1 }])}
        >
          <Plus />
          Add item
        </button>
      )}
      <label>
        Delivery address
        <input
          name="address"
          required
          placeholder="House number and street"
          autoComplete="street-address"
        />
      </label>
      <div className="two">
        <label>
          Delivery area
          <select name="destination" required defaultValue="">
            <option value="">Select area</option>
            {locations.data?.map((node) => (
              <option key={node}>{node}</option>
            ))}
          </select>
        </label>
        <label>
          Priority
          <select name="priority">
            <option value="STANDARD">Standard</option>
            <option value="EXPRESS">Express</option>
          </select>
        </label>
      </div>
      {problem && <p role="alert">{problem}</p>}
      <button className="primary" disabled={busy || !products.data?.length || !locations.data}>
        {busy ? 'Placing order…' : 'Place order'}
        <ArrowRight />
      </button>
    </form>
  )
}

function CancelOrder({ trip, onRefresh }) {
  const [confirm, setConfirm] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  if (trip.status === 'CANCELLED') return <p>This order was cancelled. Stock is available again.</p>
  if (trip.status !== 'PLACED' && trip.status !== 'ASSIGNED') return null

  async function cancel() {
    setBusy(true)
    setError('')
    try {
      await api('/orders/' + trip.orderId + '/cancel', { method: 'POST' })
    } catch (err) {
      setError(err.status === 409 ? 'Pickup has started. Cancellation is closed.' : message(err))
    } finally {
      setBusy(false)
      setConfirm(false)
      onRefresh()
    }
  }
  return (
    <div className="cancel-order">
      {confirm ? (
        <>
          <p>Cancel order #{trip.orderId}? This will release the reserved items.</p>
          <div className="inline">
            <button className="quiet" disabled={busy} onClick={() => setConfirm(false)}>Keep order</button>
            <button className="quiet danger" disabled={busy} onClick={cancel}>
              {busy ? 'Cancelling…' : 'Yes, cancel'}
            </button>
          </div>
        </>
      ) : (
        <button className="quiet danger" onClick={() => setConfirm(true)}>Cancel order</button>
      )}
      {error && <p role="alert">{error}</p>}
    </div>
  )
}

export default function Customer({ user }) {
  const orders = useData('/orders', 5000)
  const [selected, setSelected] = useState(null)
  const trip = useData(selected ? '/orders/' + selected + '/tracking' : null, 3000)
  function placed(id) {
    setSelected(id)
    orders.refresh()
  }
  return (
    <>
      <div className="row title">
        <h1>My orders</h1>
        {selected && (
          <button className="primary" onClick={() => setSelected(null)}>
            <Plus />
            New order
          </button>
        )}
      </div>
      <div className="columns">
        {selected ? (
          <section className="panel">
            {trip.data ? (
              <>
                <Tracking trip={trip.data} />
                <CancelOrder key={selected} trip={trip.data} onRefresh={() => {
                  trip.refresh()
                  orders.refresh()
                }} />
              </>
            ) : <p>{trip.error || 'Loading tracking…'}</p>}
          </section>
        ) : (
          <Checkout user={user} onPlaced={placed} />
        )}
        <section className="panel">
          <h2>Order history</h2>
          {orders.error && <p role="alert">{orders.error}</p>}
          {orders.data?.length === 0 && (
            <div className="empty">
              <PackageOpen size={38} />
              <strong>No orders yet</strong>
              <span>Placed orders will appear here.</span>
            </div>
          )}
          {orders.data?.map((order) => (
            <button
              className={'order ' + (order.id === selected ? 'selected' : '')}
              key={order.id}
              onClick={() => setSelected(order.id)}
            >
              <div>
                <strong>
                  #{order.id} · {order.address}
                </strong>
                <p>{order.items}</p>
                <small>
                  {new Date(order.created).toLocaleDateString()} · {order.priority}
                </small>
              </div>
              <Status status={order.status} />
              <ChevronRight />
            </button>
          ))}
        </section>
      </div>
    </>
  )
}
