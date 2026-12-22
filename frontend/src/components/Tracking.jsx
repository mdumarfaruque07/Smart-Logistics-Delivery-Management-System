import React from 'react'
import { MapPin, Truck, CheckCircle2 } from 'lucide-react'

const statuses = {
  PLACED: 'Awaiting pickup',
  ASSIGNED: 'Partner assigned',
  OUT_FOR_DELIVERY: 'Out for delivery',
  DELIVERED: 'Delivered',
  CANCELLED: 'Cancelled',
}
export function Status({ status }) {
  return <span className={'status ' + status}>{statuses[status]}</span>
}

function RoutePlot({ route, position }) {
  const nodes = [...new Map(route.stops.map((stop) => [stop.node, stop])).values()]
  const x = nodes.map(({ position: p }) => p.longitude)
  const y = nodes.map(({ position: p }) => p.latitude)
  const midX = (Math.max(...x) + Math.min(...x)) / 2
  const midY = (Math.max(...y) + Math.min(...y)) / 2
  const scale = Math.min(
    360 / (Math.max(...x) - Math.min(...x)),
    130 / (Math.max(...y) - Math.min(...y)),
    100000,
  )
  const project = (p) => [240 + (p.longitude - midX) * scale, 105 - (p.latitude - midY) * scale]
  const [cx, cy] = project(position)
  return (
    <svg
      className="plot"
      viewBox="0 0 480 210"
      role="img"
      aria-label={'Route through ' + route.stops.map((s) => s.node).join(', ')}
    >
      <polyline
        points={route.stops.map((s) => project(s.position).join(',')).join(' ')}
        fill="none"
        stroke="#3158ea"
        strokeWidth="4"
        strokeLinejoin="round"
      />
      {nodes.map(({ node, position }, index) => {
        const [x, y] = project(position)
        return (
          <g key={node}>
            <circle cx={x} cy={y} r="6" fill="white" stroke="#3158ea" strokeWidth="3" />
            <text
              x={x}
              y={y + (index % 2 ? 26 : -17)}
              textAnchor="middle"
              fontSize="13"
              fontWeight="650"
              fill="#22335c"
            >
              {node}
            </text>
          </g>
        )
      })}
      <circle cx={cx} cy={cy} r="14" fill="#ff771f" opacity=".24" />
      <circle cx={cx} cy={cy} r="9" fill="#ff771f" stroke="white" strokeWidth="3" />
    </svg>
  )
}

export default function Tracking({ trip }) {
  const delivered = trip.status === 'DELIVERED'
  return (
    <>
      <div className="row">
        <h2>Order #{trip.orderId}</h2>
        <Status status={trip.status} />
      </div>
      <p className="inline">
        <MapPin />
        {trip.deliveryAddress}
      </p>
      {trip.route ? (
        <>
          <RoutePlot route={trip.route} position={trip.position} />
          <div className="row">
            <strong className="inline">
              {delivered ? <CheckCircle2 /> : <Truck />}
              {delivered
                ? 'Delivered'
                : 'ETA ' +
                  new Date(trip.eta).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
            </strong>
            <span>{(trip.route.totalMetres / 1000).toFixed(1)} km total</span>
          </div>
          <p className="muted">{trip.route.stops.map((s) => s.node).join(' → ')}</p>
        </>
      ) : (
        trip.status === 'PLACED' && (
          <p>Waiting for an available partner with a route to your destination.</p>
        )
      )}
    </>
  )
}
