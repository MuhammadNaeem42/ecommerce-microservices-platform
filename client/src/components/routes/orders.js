import React, {useEffect, useState} from 'react'
import {Grid, Paper} from "@material-ui/core";
import {useSelector} from "react-redux";
import {Link} from "react-router-dom";
import {getAuthToken, paymentServiceAPI} from "../../api/service_api";
import {ORDERS_API} from "../../constants/api_routes";
import {DocumentTitle} from "../ui/documentTitle";
import Spinner from "../ui/spinner";
import {OrderStatus, OrderSummary} from "./orderSummary";
import history from "../../history";

/** Order history of the signed-in user, read from the payment service. */
export default function Orders() {
    const {isSignedIn} = useSelector(state => state.signInReducer)
    const [state, setState] = useState({loading: true, orders: [], error: null})
    const [expanded, setExpanded] = useState(null)

    useEffect(() => {
        if (!getAuthToken()) {
            history.push("/signin")
            return
        }
        paymentServiceAPI.get(ORDERS_API)
            .then(response => setState({loading: false, orders: response.data, error: null}))
            .catch(err => {
                if (err.response && err.response.status === 401) {
                    history.push("/signin")
                    return
                }
                setState({loading: false, orders: [], error: "Could not load your orders. Please try again later."})
            })
    }, [isSignedIn])

    if (state.loading) {
        return <Spinner/>
    }

    return (
        <Grid container justify="center" style={{paddingBottom: "3rem"}}>
            <DocumentTitle title="My Orders"/>
            <Grid item xs={11} md={8}>
                <h1 style={{fontSize: "2rem", padding: "1rem 0"}}>My Orders</h1>
                {state.error ? <div style={{color: "#e01a2b"}}>{state.error}</div> : null}
                {!state.error && state.orders.length === 0 ?
                    <div>You have no orders yet. <Link to="/">Start shopping</Link>.</div> : null}
                {state.orders.map(order => (
                    <Paper key={order.orderId} square style={{marginBottom: "1rem", padding: "1rem 1.5rem"}}>
                        <Grid container alignItems="center" spacing={2} style={{cursor: "pointer"}}
                              onClick={() => setExpanded(expanded === order.orderId ? null : order.orderId)}>
                            <Grid item xs={12} sm={3} style={{fontWeight: "bold"}}>Order #{order.orderId}</Grid>
                            <Grid item xs={6} sm={3}>{new Date(order.createdAt).toLocaleDateString()}</Grid>
                            <Grid item xs={6} sm={3}><OrderStatus status={order.status}/></Grid>
                            <Grid item xs={12} sm={3} style={{fontWeight: "bold", textAlign: "right"}}>
                                ${Number(order.total).toFixed(2)} · {order.items.reduce((n, i) => n + i.quantity, 0)} item(s)
                            </Grid>
                        </Grid>
                        {expanded === order.orderId ?
                            <div style={{paddingTop: "1rem"}}><OrderSummary order={order}/></div> : null}
                    </Paper>
                ))}
            </Grid>
        </Grid>
    )
}
