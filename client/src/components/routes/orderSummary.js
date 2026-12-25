import React from 'react'
import {Grid} from "@material-ui/core";

const money = value => `$${Number(value).toFixed(2)}`

const statusLabels = {
    PAID: {text: "Paid", color: "green"},
    PENDING_PAYMENT: {text: "Payment processing", color: "#f26a10"},
    PAYMENT_FAILED: {text: "Payment failed", color: "#e01a2b"},
}

export const OrderStatus = ({status}) => {
    const label = statusLabels[status] || {text: status, color: "black"}
    return <span style={{color: label.color, fontWeight: "bold"}}>{label.text}</span>
}

const Row = ({label, children}) => (
    <Grid item container spacing={2}>
        <Grid item xs={4} sm={3} style={{color: "#696b79"}}>{label}</Grid>
        <Grid item xs={8} sm={9} style={{fontWeight: "bold"}}>{children}</Grid>
    </Grid>
)

/** Full details of one order as returned by the payment service. */
export function OrderSummary({order}) {
    const address = order.shippingAddress
    const phone = address.phoneNumber && address.phoneNumber.length === 10 ?
        `(${address.phoneNumber.slice(0, 3)}) ${address.phoneNumber.slice(3, 6)}-${address.phoneNumber.slice(6)}`
        : address.phoneNumber

    return (
        <Grid container direction="column" spacing={2}>
            <Row label="Order">#{order.orderId} · <OrderStatus status={order.status}/></Row>
            <Row label="Placed">{new Date(order.createdAt).toLocaleString()}</Row>
            {order.failureReason ? <Row label="Reason">{order.failureReason}</Row> : null}
            {order.receiptUrl ?
                <Row label="Receipt">
                    <a href={order.receiptUrl} target="_blank" rel="noopener noreferrer">View Stripe receipt</a>
                </Row> : null}
            <Row label="Delivery address">
                <div>{address.firstName} {address.lastName}</div>
                <div>{address.addressLine1}</div>
                {address.addressLine2 ? <div>{address.addressLine2}</div> : null}
                <div>{address.city}, {address.stateCode} {address.zipCode}</div>
                <div>{phone}</div>
                <div>{order.email}</div>
            </Row>
            {order.card ?
                <Row label="Payment">
                    <div>{order.card.brand.toUpperCase()} ending in {order.card.last4}</div>
                    <div>Exp: {order.card.expMonth}/{order.card.expYear}</div>
                </Row> : null}
            <Row label="Delivery">{order.deliveryType}</Row>
            <Row label="Items">
                {order.items.map(item => (
                    <Grid key={item.productId} container spacing={2} style={{paddingBottom: "1rem"}}>
                        <Grid item>
                            <img src={item.imageURL} alt={item.productName} style={{height: 100, width: 80, objectFit: "cover"}}/>
                        </Grid>
                        <Grid item xs container direction="column">
                            <Grid item>{item.productName}</Grid>
                            <Grid item style={{fontWeight: 400}}>{item.brand}</Grid>
                            <Grid item style={{fontWeight: 400}}>
                                {`Qty: ${item.quantity} x ${money(item.unitPrice)} = ${money(item.lineTotal)}`}
                            </Grid>
                        </Grid>
                    </Grid>
                ))}
            </Row>
            <Row label="Bag total">{money(order.subtotal)}</Row>
            <Row label="Shipping">{money(order.deliveryCharge)}</Row>
            <Row label="Order total">{money(order.total)}</Row>
        </Grid>
    )
}
