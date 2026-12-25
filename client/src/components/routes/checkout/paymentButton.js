import React, {useEffect, useRef, useState} from 'react'
import {Button, Grid} from "@material-ui/core";
import {useDispatch, useSelector} from "react-redux";
import {CardElement, useElements, useStripe} from "@stripe/react-stripe-js";
import {apiErrorMessage, createPaymentIntent, payForOrder} from "../../../actions"
import {PAYMENT_RESPONSE_ERROR} from "../../../actions/types";
import log from 'loglevel';
import AlertModal from "../../ui/alertModal";

/**
 * Places the order: opens a PaymentIntent on the payment service (which prices the cart itself), confirms the
 * card with Stripe.js, then has the payment service verify the payment and store the order.
 */
export default function PaymentButton({disabled, loadingHandler}) {
    const stripe = useStripe()
    const elements = useElements()
    const dispatch = useDispatch()
    const addToCart = useSelector(state => state.addToCartReducer)
    const shippingAddress = useSelector(state => state.form.shippingAddressForm ?
        state.form.shippingAddressForm.values : null)
    const shippingOption = useSelector(state => state.shippingOptionReducer)
    const paymentResponse = useSelector(state => state.paymentResponseReducer)
    const [processing, setProcessing] = useState(false)
    const mounted = useRef(true)

    // Reused when the customer retries after a declined card, so one checkout = one order.
    const pendingIntent = useRef(null)

    useEffect(() => () => {
        mounted.current = false
    }, [])

    const placeOrder = async () => {
        if (!stripe || !elements || !shippingAddress || processing) {
            return
        }
        setProcessing(true)
        loadingHandler(true)

        const signature = JSON.stringify({
            items: addToCart.productQty, address: shippingAddress, option: shippingOption.key
        })

        try {
            let intent = pendingIntent.current && pendingIntent.current.signature === signature ?
                pendingIntent.current.intent : null
            if (!intent) {
                intent = await createPaymentIntent({
                    productQty: addToCart.productQty,
                    shippingAddress,
                    shippingOptionKey: shippingOption.key
                })
                pendingIntent.current = {signature, intent}
                log.info(`[PaymentButton] created order ${intent.orderId} for $${intent.total}`)
            }

            const finished = await dispatch(payForOrder({
                stripe, cardElement: elements.getElement(CardElement), intent, shippingAddress
            }))
            if (finished) {
                pendingIntent.current = null
            }
        } catch (err) {
            log.error(`[PaymentButton] ${err}`)
            dispatch({
                type: PAYMENT_RESPONSE_ERROR,
                payload: {errorMsg: apiErrorMessage(err, "Unable to start the payment. Please try again.")}
            })
        } finally {
            if (mounted.current) {
                setProcessing(false)
            }
        }
    }

    return (
        <>
            <AlertModal title="Payment Error"
                        question={paymentResponse.errorMsg || "Something went wrong. Please try again later."}
                        enable={paymentResponse.error}
                        timestamp={paymentResponse.timestamp}
            />

            <Grid container justify="center" style={{padding: "2rem 0 2rem 0"}}>
                <Grid item lg={9}>
                    <Button variant="contained" size="medium"
                            disabled={disabled || !stripe || processing}
                            onClick={placeOrder}
                            style={{
                                width: '100%', height: 50, color: 'white',
                                fontWeight: "bold", backgroundColor: "#e01a2b",
                                fontSize: "1rem", opacity: disabled || !stripe || processing ? 0.5 : 1
                            }}>
                        {processing ? "PROCESSING..." : "PLACE ORDER"}
                    </Button>
                </Grid>
            </Grid>
        </>
    )
}
