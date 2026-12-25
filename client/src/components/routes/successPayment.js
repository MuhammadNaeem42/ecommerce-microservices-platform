import React, {useEffect, useState} from 'react'
import log from 'loglevel'
import {Grid} from "@material-ui/core";
import {useParams} from "react-router-dom";
import {useDispatch, useSelector} from "react-redux";
import {destroy} from "redux-form";
import {BadRequest} from "../ui/error/badRequest";
import {
    RESET_ADD_TO_CART, RESET_CART_TOTAL, RESET_DELIVERY_CHARGES,
    RESET_PAYMENT_RESPONSE, RESET_SHIPPING_ADDRESS, RESET_SHIPPING_OPTION, RESET_SHOPPING_BAG_PRODUCTS,
} from "../../actions/types";
import {DocumentTitle} from "../ui/documentTitle";
import {OrderSummary} from "./orderSummary";
import {getAuthToken, paymentServiceAPI} from "../../api/service_api";
import {ORDERS_API} from "../../constants/api_routes";
import Spinner from "../ui/spinner";

const checkoutResetStates = [RESET_ADD_TO_CART, RESET_CART_TOTAL, RESET_DELIVERY_CHARGES,
    RESET_SHIPPING_ADDRESS, RESET_SHIPPING_OPTION, RESET_SHOPPING_BAG_PRODUCTS]

export const SuccessPayment = () => {
    const {id} = useParams()
    const dispatch = useDispatch()
    const paymentResponse = useSelector(state => state.paymentResponseReducer)
    const [fetched, setFetched] = useState({loading: false, order: null, failed: false})

    const order = paymentResponse.order && String(paymentResponse.order.orderId) === id ?
        paymentResponse.order : fetched.order

    useEffect(() => {
        // The order is placed: empty the bag and the checkout forms now so the navbar shows an empty bag.
        if (paymentResponse.order && String(paymentResponse.order.orderId) === id) {
            checkoutResetStates.forEach(type => dispatch({type}))
            dispatch(destroy('shippingAddressForm'))
        } else if (getAuthToken()) {
            // Page was reloaded: signed-in users can still load their order from the server.
            setFetched({loading: true, order: null, failed: false})
            paymentServiceAPI.get(`${ORDERS_API}/${id}`)
                .then(response => setFetched({loading: false, order: response.data, failed: false}))
                .catch(() => setFetched({loading: false, order: null, failed: true}))
        }

        return () => {
            log.info("[SuccessPayment] Component will unmount.")
            dispatch({type: RESET_PAYMENT_RESPONSE})
        }
        // eslint-disable-next-line
    }, [id])

    if (fetched.loading) {
        return <Spinner/>
    }

    if (!order) {
        return <BadRequest/>
    }

    const processing = order.status === "PENDING_PAYMENT"

    return (
        <Grid container justify="center">
            <Grid item xs={11} md={8} container direction="column" spacing={2} style={{
                padding: "2rem", margin: "2rem 0", border: "1px solid black", fontSize: "1.1rem"
            }}>
                <DocumentTitle title={processing ? "Payment Processing" : "Payment Success"}/>
                <Grid item style={{
                    border: `1px solid ${processing ? "#f26a10" : "green"}`, padding: "2rem",
                    fontSize: "1.8rem", fontWeight: "bold"
                }}>
                    {processing ?
                        "Your payment is being processed. We'll email your receipt once it completes." :
                        "Payment Successful. Thank You For Shopping at Shoppers."}
                </Grid>
                <Grid item style={{marginTop: "1rem", fontWeight: "bold"}}>
                    {`Your order is placed. Your order id is ${order.orderId}. A receipt was sent to ${order.email}.`}
                </Grid>
                <Grid item>
                    <OrderSummary order={order}/>
                </Grid>
            </Grid>
        </Grid>
    )
}
