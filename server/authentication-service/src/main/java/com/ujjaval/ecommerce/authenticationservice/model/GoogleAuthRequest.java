package com.ujjaval.ecommerce.authenticationservice.model;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Body of POST /signin-using-google-auth: the credential (ID token) returned by Google Identity Services. */
@Getter
@Setter
@NoArgsConstructor
public class GoogleAuthRequest {
    private String credential;
}
