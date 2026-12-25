import React from 'react'
import log from 'loglevel'
import {Grid} from "@material-ui/core";
import {Link, useParams} from "react-router-dom";
import {useSelector} from "react-redux";
import {CHECKOUT_ROUTE} from "../../constants/react_routes";
import {DocumentTitle} from "../ui/documentTitle";

export const CancelPayment = () => {
    const {id} = useParams()
    const {order} = useSelector(state => state.paymentResponseReducer)
    const reason = order && String(order.orderId) === id ? order.failureReason : null

    log.info('[CancelPayment] Rendering CancelPayment Component')
    return (
        <Grid item xs={8} container style={{padding: "2rem", margin: "2rem", border: "1px solid black",
            fontSize: "1.2rem"}}>

            <DocumentTitle title="Payment Failed"/>

            <Grid item xs={12}
                  style={{border: "1px solid red", padding: "2rem", fontSize: "2rem", fontWeight: "bold"}}>
                Payment Failed. Your order #{id} was not paid.
            </Grid>
            {reason ?
                <Grid item xs={12} style={{marginTop: "2rem"}}>
                    Reason: {reason}
                </Grid> : null}
            <Grid item xs={12} style={{marginTop: "2rem", fontWeight: "bold"}}>
                You have not been charged. Try again or use a different payment method.
            </Grid>

            <Grid item xs={12} style={{marginTop: "2rem", fontWeight: "bold"}}>
                Go back to <Link to={CHECKOUT_ROUTE}>Checkout</Link>.
            </Grid>
        </Grid>
    )
}
