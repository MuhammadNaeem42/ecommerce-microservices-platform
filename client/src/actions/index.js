import {
    HANDLE_SIGN_IN,
    HANDLE_SIGN_UP_ERROR,
    HANDLE_SIGN_OUT,
    HANDLE_SIGN_IN_ERROR,
    LOAD_FILTER_PRODUCTS,
    LOAD_FILTER_ATTRIBUTES,
    SHIPPING_ADDRESS_CONFIRMED,
    PAYMENT_RESPONSE,
    PAYMENT_RESPONSE_ERROR, SEARCH_KEYWORD_ERROR, SEARCH_KEYWORD,
} from './types';
import {INTERNAL_SERVER_ERROR_CODE, BAD_REQUEST_ERROR_CODE} from '../constants/http_error_codes'
import {SHOPPERS_PRODUCT_INFO_COOKIE, CART_TOTAL_COOKIE, AUTH_DETAILS_COOKIE} from '../constants/cookies'
import history from "../history";
import {Base64} from 'js-base64';
import Cookies from 'js-cookie';
import log from "loglevel";
import {commonServiceAPI, authServiceAPI, searchSuggestionServiceAPI, paymentServiceAPI} from "../api/service_api";
import {
    CONFIRM_PAYMENT_API,
    CREATE_PAYMENT_INTENT_API,
    DEFAULT_SEARCH_SUGGESTION_API,
    SEARCH_SUGGESTION_API
} from "../constants/api_routes";

/** Extracts the server's error message from an axios error, falling back to a generic text. */
export const apiErrorMessage = (err, fallback) => {
    if (err && err.response && err.response.data) {
        const data = err.response.data
        if (typeof data === 'string' && data.length < 300) {
            return data
        }
        if (data.error) {
            return Array.isArray(data.details) && data.details.length > 0
                ? `${data.error}: ${data.details.join(', ')}` : data.error
        }
    }
    return fallback
}

export const setAuthDetailsFromCookie = savedResponse => {
    log.info(`[ACTION]: setTokenFromCookie savedResponse = ${savedResponse}`)
    return {
        type: HANDLE_SIGN_IN,
        payload: savedResponse
    }
}

export const setShippingAddress = payload => {
    log.info(`[ACTION]: setShippingAddress payload = ${JSON.stringify(payload)}`)
    return {
        type: SHIPPING_ADDRESS_CONFIRMED,
        payload: payload
    }
}

export const signIn = formValues => async dispatch => {
    log.info(`[ACTION]: signIn API is invoked formValues = ${formValues}`)

    const hash = Base64.encode(`${formValues.username}:${formValues.password}`);
    const response = await authServiceAPI.post('/authenticate', null, {
        headers: {Authorization: `Basic ${hash}`}
    }).catch(err => {
        log.info(`[ACTION]: dispatch HANDLE_SIGN_IN_ERROR err.message = ${err.message}`)
        dispatch({type: HANDLE_SIGN_IN_ERROR, payload: err.message});
    });

    if (response) {
        if (response.data.jwt) {
            log.info(`[ACTION]: dispatch HANDLE_SIGN_IN response.data.jwt = ${response.data.jwt}`)
            dispatch({type: HANDLE_SIGN_IN, payload: response.data});
            Cookies.set(AUTH_DETAILS_COOKIE, response.data, {expires: 2});
            history.push('/');
        } else {
            log.info(`[ACTION]: dispatch HANDLE_SIGN_IN_ERROR response.data.error = ${response.data.error}`)
            dispatch({type: HANDLE_SIGN_IN_ERROR, payload: response.data.error});
        }
    }
}

export const signOut = () => {
    log.info(`[ACTION]: signOut Cookie is removed...`)
    Cookies.remove(AUTH_DETAILS_COOKIE)
    // Stop Google from signing the user straight back in on the next visit.
    if (window.google && window.google.accounts && window.google.accounts.id) {
        window.google.accounts.id.disableAutoSelect()
    }
    return {
        type: HANDLE_SIGN_OUT
    }
}

/**
 * Signs in with the credential (ID token) from Google Identity Services. The authentication service verifies
 * the token with Google and returns our own JWT, so the rest of the app treats it like a password sign-in.
 */
export const signInWithGoogle = credential => async dispatch => {
    log.info(`[ACTION]: signInWithGoogle`)
    try {
        const response = await authServiceAPI.post('/signin-using-google-auth', {credential})
        if (response.data && response.data.jwt) {
            dispatch({type: HANDLE_SIGN_IN, payload: response.data});
            Cookies.set(AUTH_DETAILS_COOKIE, response.data, {expires: 2});
            history.push('/');
        } else {
            dispatch({type: HANDLE_SIGN_IN_ERROR, payload: (response.data && response.data.error) || "Google sign-in failed."});
        }
    } catch (err) {
        dispatch({type: HANDLE_SIGN_IN_ERROR, payload: apiErrorMessage(err, "Google sign-in failed. Please try again.")});
    }
}

export const signUp = formValues => async dispatch => {
    log.info(`[ACTION]: signUp API = ${JSON.stringify(formValues)}.`)

    const response = await authServiceAPI.post('/signup', {
        'username': formValues.username,
        'password': formValues.password,
        'firstname': formValues.firstName,
        'lastname': formValues.lastName,
        'email': formValues.email.toLowerCase(),
    }).catch(err => {
        log.info(`[ACTION]: signUp dispatch HANDLE_SIGN_UP_ERROR err.message = ${err.message}.`)
        dispatch({type: HANDLE_SIGN_UP_ERROR, payload: err.message});
    });

    if (response) {
        if (response.data.account_creation_status === 'success') {
            log.info(`[ACTION]: dispatch HANDLE_SIGN_UP account_creation_status = ${response.data.account_creation_status}.`)
            history.push("/signin");
        } else {
            console.log('response.data.error_msg = ' + response.data.error_msg);
            log.info(`[ACTION]: dispatch HANDLE_SIGN_UP_ERROR response.data.error_msg = ${response.data.error_msg}.`)
            dispatch({type: HANDLE_SIGN_UP_ERROR, payload: response.data.error_msg});
        }
    }
}

/**
 * Opens a PaymentIntent on the payment service. The server prices the cart from the catalog; the browser only
 * says which products, how many, where to ship and which shipping option.
 */
export const createPaymentIntent = async ({productQty, shippingAddress, shippingOptionKey}) => {
    const items = Object.entries(productQty).map(([id, qty]) => ({
        productId: parseInt(id), quantity: parseInt(qty)
    }))
    const response = await paymentServiceAPI.post(CREATE_PAYMENT_INTENT_API, {
        items,
        shippingOption: shippingOptionKey,
        shippingAddress: {
            firstName: shippingAddress.firstName,
            lastName: shippingAddress.lastName,
            email: shippingAddress.email,
            addressLine1: shippingAddress.addressLine1,
            addressLine2: shippingAddress.addressLine2 || null,
            city: shippingAddress.city,
            stateCode: shippingAddress.stateCode,
            zipCode: shippingAddress.zipCode,
            phoneNumber: shippingAddress.phoneNumber,
        }
    })
    return response.data
}

/**
 * Charges the card with Stripe.js against an intent from createPaymentIntent, then asks the payment service to
 * verify the result with Stripe and finalise the order.
 * Returns true when the order is finished (paid, failed for good, or processing) and false when the customer
 * can retry with the same intent (for example after a declined card).
 */
export const payForOrder = ({stripe, cardElement, intent, shippingAddress}) => async dispatch => {
    const {error} = await stripe.confirmCardPayment(intent.clientSecret, {
        payment_method: {
            card: cardElement,
            billing_details: {
                name: `${shippingAddress.firstName} ${shippingAddress.lastName}`,
                email: shippingAddress.email,
                phone: shippingAddress.phoneNumber,
                address: {
                    line1: shippingAddress.addressLine1,
                    line2: shippingAddress.addressLine2 || undefined,
                    city: shippingAddress.city,
                    state: shippingAddress.stateCode,
                    postal_code: shippingAddress.zipCode,
                    country: 'US',
                }
            }
        }
    })

    if (error) {
        log.info(`[payForOrder] Stripe error type = ${error.type}, message = ${error.message}`)
        if (error.type === 'card_error') {
            // Record the decline on the order; the customer can still retry with another card.
            paymentServiceAPI.post(CONFIRM_PAYMENT_API, {orderId: intent.orderId, paymentIntentId: intent.paymentIntentId})
                .catch(() => null)
        }
        dispatch({type: PAYMENT_RESPONSE_ERROR, payload: {errorMsg: error.message || "Your payment could not be completed."}})
        return false
    }

    let order
    try {
        const response = await paymentServiceAPI.post(CONFIRM_PAYMENT_API, {
            orderId: intent.orderId, paymentIntentId: intent.paymentIntentId
        })
        order = response.data
    } catch (err) {
        log.error(`[payForOrder] confirm failed: ${err}`)
        dispatch({
            type: PAYMENT_RESPONSE_ERROR,
            payload: {errorMsg: apiErrorMessage(err, "Your card was charged but we could not confirm the order yet. "
                    + `Please contact support with order #${intent.orderId}.`)}
        })
        return true
    }

    dispatch({type: PAYMENT_RESPONSE, payload: order})

    if (order.paymentFailed) {
        history.push(`/checkout/cancel-payment/${order.orderId}`)
    } else {
        Cookies.remove(CART_TOTAL_COOKIE)
        Cookies.remove(SHOPPERS_PRODUCT_INFO_COOKIE)
        history.push(`/checkout/success-payment/${order.orderId}`)
    }
    return true
}

export const getDataViaAPI = (type, route, query, synchronous = true) => async dispatch => {
    if (route) {
        if (query) {
            route += query
        }

        log.info(`[ACTION]: invokeAndDispatchAPIData Calling API = ${route}.`)
        const onError = () => {
            log.info(`[ACTION]: unable to fetch response for API = ${route}`)
            dispatch({type: type, payload: {isLoading: false, statusCode: INTERNAL_SERVER_ERROR_CODE}});
        }
        const request = commonServiceAPI.get(route)
            .then(response => processResponse(response, query, type, route, dispatch))
            .catch(onError);

        if (synchronous) {
            await request
        }
    }
}

export const processResponse = (response, query, type, uri, dispatch) => {
    log.debug(`[ACTION]: Data = ${JSON.parse(JSON.stringify(response.data))}.`)
    if (response.data !== null) {
        let payload = {isLoading: false, data: JSON.parse(JSON.stringify(response.data))}
        if (query) {
            dispatch({
                type: type, payload:
                    {...payload, query: query}
            });
        } else {
            dispatch({
                type: type, payload: payload
            });
        }

        if (LOAD_FILTER_PRODUCTS.localeCompare(type) === 0 &&
            window.location.search.localeCompare(uri.split("/products")[1]) !== 0) {
            history.push(uri)
        }
    } else {
        dispatch({type: type, payload: {isLoading: false, statusCode: BAD_REQUEST_ERROR_CODE}});
    }
}

export const loadFilterAttributes = filterQuery => dispatch => {
    log.info(`[ACTION]: loadFilterAttributes Calling Filter API filterQuery = ${filterQuery}`)

    if (filterQuery) {
        let uri = `/filter${filterQuery}`
        commonServiceAPI.get(uri)
            .then(response => {
                dispatch({
                    type: LOAD_FILTER_ATTRIBUTES,
                    payload: JSON.parse(JSON.stringify(
                        {
                            ...response.data,
                            "query": filterQuery.slice(3)
                        }))
                });

                return JSON.parse(JSON.stringify(response.data))
            })
            .catch(error => {
                log.info(`[ACTION]: unable to fetch response for Filter API`)
            });
    }
};

export const getSearchSuggestions = (prefix) => async dispatch => {
    log.info(`[ACTION]: getSearchSuggestions Calling API.`)

    if (prefix) {
        let responseError = false
        const uri = SEARCH_SUGGESTION_API + prefix
        const response = await searchSuggestionServiceAPI.get(uri)
            .catch(err => {
                log.info(`[ACTION]: unable to fetch response for API = ${uri}`)
                dispatch({type: SEARCH_KEYWORD_ERROR});
                responseError = true
            });

        if (responseError) {
            return
        }

        log.debug(`[ACTION]: Data = ${JSON.parse(JSON.stringify(response.data))}.`)
        dispatch({
            type: SEARCH_KEYWORD, payload: {data: JSON.parse(JSON.stringify(response.data))}
        });
    }

}

export const setDefaultSearchSuggestions = () => dispatch => {
    log.info(`[ACTION]: getSearchSuggestions Calling API.`)

    searchSuggestionServiceAPI.get(DEFAULT_SEARCH_SUGGESTION_API)
        .then(response => {
            dispatch({
                type: SEARCH_KEYWORD, payload: {data: JSON.parse(JSON.stringify(response.data))}
            });
        })
        .catch(err => {
            log.info(`[ACTION]: unable to fetch response for API = ${DEFAULT_SEARCH_SUGGESTION_API}`)
            dispatch({type: SEARCH_KEYWORD_ERROR});
        });
}
