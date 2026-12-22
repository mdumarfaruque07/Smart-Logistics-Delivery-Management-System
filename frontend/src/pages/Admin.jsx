import React, { useState } from 'react'
import { Boxes, CheckCircle2, Clock3, Truck, Search, Save } from 'lucide-react'
import { api, message } from '../services/api'
import useData from '../hooks/useData'

const metrics = [
  ['total', 'Total orders', Boxes],
  ['pending', 'Awaiting pickup', Clock3],
  ['active', 'In progress', Truck],
  ['delivered', 'Delivered', CheckCircle2],
]

function StockRow({ item, onSaved }) {
  const [draft, setDraft] = useState(null)
  const [error, setError] = useState('')
  const [saving, setSaving] = useState(false)
  async function save(event) {
    event.preventDefault()
    setSaving(true)
    setError('')
    try {
      const path = '/warehouses/' + item.id + '/inventory/' + encodeURIComponent(item.sku)
      await api(path, { method: 'PUT', body: { availableQuantity: Number(draft) } })
      onSaved(item.name + ' stock updated at ' + item.warehouse + '.')
      setDraft(null)
    } catch (err) {
      setError(message(err))
    } finally {
      setSaving(false)
    }
  }
  return (
    <tr>
      <td>
        <strong>{item.name}</strong>
        <p>{item.sku}</p>
      </td>
      <td>{item.warehouse}</td>
      <td>
        <form className="inline" onSubmit={save}>
          <input
            aria-label={item.name + ' at ' + item.warehouse}
            type="number"
            min="0"
            max="2147483647"
            required
            value={draft ?? item.quantity}
            onChange={(e) => setDraft(e.target.value)}
          />
          <button className="quiet" disabled={draft === null || saving}>
            <Save />
            Save
          </button>
        </form>
        {error && <p role="alert">{error}</p>}
      </td>
    </tr>
  )
}

export default function Admin() {
  const inventory = useData('/admin/inventory', 15000)
  const analytics = useData('/admin/analytics', 8000)
  const [search, setSearch] = useState('')
  const [notice, setNotice] = useState('')
  const daily = analytics.data?.daily || []
  const max = Math.max(1, ...daily.map((day) => day.orders))
  const filtered = inventory.data?.filter((item) =>
    [item.warehouse, item.sku, item.name].join(' ').toLowerCase().includes(search.trim().toLowerCase()),
  )
  return (
    <>
      <h1>Operations overview</h1>
      {analytics.error && <p role="alert">{analytics.error}</p>}
      <div className="metrics">
        {metrics.map(([key, label, Icon]) => (
          <section key={key} className="panel">
            <div className="inline">
              <Icon />
              {label}
            </div>
            <strong>{analytics.data?.totals[key] ?? '–'}</strong>
          </section>
        ))}
      </div>
      <div className="admin columns">
        <section className="panel">
          <div className="row">
            <h2>Inventory</h2>
            <div className="field">
              <Search />
              <input
                type="search"
                aria-label="Search inventory"
                placeholder="Search inventory"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
              />
            </div>
          </div>
          {notice && <p role="status">{notice}</p>}
          {inventory.error && <p role="alert">{inventory.error}</p>}
          <div className="table">
            <table>
              <thead>
                <tr>
                  <th>Product</th>
                  <th>Warehouse</th>
                  <th>Available units</th>
                </tr>
              </thead>
              <tbody>
                {filtered?.map((item) => (
                  <StockRow
                    key={item.id + ':' + item.sku}
                    item={item}
                    onSaved={(text) => {
                      setNotice(text)
                      inventory.refresh()
                    }}
                  />
                ))}
              </tbody>
            </table>
          </div>
          {filtered?.length === 0 && <p>No matching products.</p>}
        </section>
        <section className="panel">
          <h2>Order volume</h2>
          <p>Last 7 days</p>
          <div className="chart">
            {daily.map((day) => (
              <div key={day.label}>
                <strong>{day.orders}</strong>
                <div style={{ height: (day.orders / max) * 155 + 'px' }} />
                <span>{day.label}</span>
              </div>
            ))}
          </div>
        </section>
      </div>
    </>
  )
}
