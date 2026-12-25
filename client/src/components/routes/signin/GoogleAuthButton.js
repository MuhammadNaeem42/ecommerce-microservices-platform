import React, {useEffect, useRef, useState} from 'react';
import {connect} from "react-redux";
import {signInWithGoogle} from "../../../actions"
import log from 'loglevel';

const GOOGLE_CLIENT_ID = process.env.REACT_APP_GOOGLE_AUTH_CLIENT_ID

export const isGoogleSignInConfigured = () => Boolean(GOOGLE_CLIENT_ID)

/**
 * Renders Google's own "Sign in with Google" button (Google Identity Services). Google returns a signed ID
 * token, which is sent to the authentication service to be verified and exchanged for our JWT.
 */
function GoogleAuthButton(props) {
    const buttonRef = useRef(null)
    const [unavailable, setUnavailable] = useState(false)

    useEffect(() => {
        if (!GOOGLE_CLIENT_ID) {
            return
        }

        let cancelled = false
        let attempts = 0

        // The GIS script is loaded async from public/index.html; wait for it.
        const init = () => {
            if (cancelled) {
                return
            }
            const gis = window.google && window.google.accounts && window.google.accounts.id
            if (!gis) {
                if (++attempts > 50) {
                    log.error('[GoogleAuthButton] Google Identity Services script did not load')
                    setUnavailable(true)
                    return
                }
                setTimeout(init, 200)
                return
            }

            gis.initialize({
                client_id: GOOGLE_CLIENT_ID,
                callback: response => {
                    log.info('[GoogleAuthButton] received Google credential')
                    if (props.loadingHandler) {
                        props.loadingHandler(true)
                    }
                    props.signInWithGoogle(response.credential)
                },
            })
            gis.renderButton(buttonRef.current, {
                theme: 'outline', size: 'large', text: 'signin_with', shape: 'rectangular', width: 240
            })
        }
        init()

        return () => {
            cancelled = true
        }
        // eslint-disable-next-line
    }, [])

    if (!GOOGLE_CLIENT_ID) {
        return null
    }

    if (unavailable) {
        return <div style={{color: "#696b79", textAlign: "center"}}>Google sign-in is unavailable right now.</div>
    }

    return <div ref={buttonRef} style={{display: "flex", justifyContent: "center"}}/>
}

export default connect(null, {signInWithGoogle})(GoogleAuthButton);
