import React from 'react';
import {Grid} from "@material-ui/core";
import {CardElement} from "@stripe/react-stripe-js";

const cardElementOptions = {
    hidePostalCode: true, // the shipping ZIP code is sent as the billing postal code
    style: {
        base: {
            fontSize: '18px',
            color: '#282c3f',
            '::placeholder': {color: '#94969f'},
        },
        invalid: {color: '#e01a2b'},
    },
}

/**
 * Card entry rendered by Stripe Elements: the card number never touches our servers, Stripe.js sends it
 * straight to Stripe when the order is placed.
 */
export function CardPayment({onChange, error}) {
    return (
        <Grid container direction="column" style={{padding: "1.5rem 2rem"}}>
            <Grid item style={{border: "1px solid #d4d5d9", borderRadius: 4, padding: "14px 12px", backgroundColor: "white"}}>
                <CardElement options={cardElementOptions} onChange={onChange}/>
            </Grid>
            <Grid item style={{minHeight: 24, paddingTop: 8, color: "#e01a2b"}}>
                {error}
            </Grid>
            {process.env.REACT_APP_ENVIRONMENT === "dev" ?
                <Grid item style={{color: "#696b79", fontSize: "0.9rem"}}>
                    Test mode: use card 4242 4242 4242 4242, any future expiry date and any CVC.
                </Grid> : null}
        </Grid>
    )
}
