import axios from 'axios';
import Cookies from 'js-cookie';
import {AUTH_DETAILS_COOKIE} from "../constants/cookies";

const env = process.env

// The browser reaches every service through its published port on REACT_APP_SERVICE_HOST
// (localhost by default), unless a full URL is configured for that service.
const serviceHost = env.REACT_APP_SERVICE_HOST || 'localhost'
const protocol = typeof window !== 'undefined' && window.location.protocol === 'https:' ? 'https' : 'http'

const serviceURL = (url, port, defaultPort) => url || `${protocol}://${serviceHost}:${port || defaultPort}`

export const authServiceAPI = axios.create({
    baseURL: serviceURL(env.REACT_APP_AUTHENTICATION_SERVICE_URL, env.REACT_APP_AUTHENTICATION_SERVICE_PORT, 7000)
})

export const commonServiceAPI = axios.create({
    baseURL: serviceURL(env.REACT_APP_COMMON_DATA_SERVICE_URL, env.REACT_APP_COMMON_DATA_SERVICE_PORT, 9000)
})

export const searchSuggestionServiceAPI = axios.create({
    baseURL: serviceURL(env.REACT_APP_SEARCH_SUGGESTION_SERVICE_URL, env.REACT_APP_SEARCH_SUGGESTION_SERVICE_PORT, 10000)
})

export const paymentServiceAPI = axios.create({
    baseURL: serviceURL(env.REACT_APP_PAYMENT_SERVICE_URL, env.REACT_APP_PAYMENT_SERVICE_PORT, 9050)
})

/** Returns the JWT of the signed-in user, or null. */
export const getAuthToken = () => {
    const saved = Cookies.get(AUTH_DETAILS_COOKIE)
    if (!saved) {
        return null
    }
    try {
        return JSON.parse(saved).jwt || null
    } catch (e) {
        return null
    }
}

// Send the user's token so orders are linked to their account (guest checkout works without it).
paymentServiceAPI.interceptors.request.use(config => {
    const token = getAuthToken()
    if (token) {
        config.headers.Authorization = `Bearer ${token}`
    }
    return config
})
