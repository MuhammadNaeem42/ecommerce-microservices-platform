package com.ujjaval.ecommerce.authenticationservice.service;

import com.ujjaval.ecommerce.authenticationservice.entity.UserInfo;

public interface AuthDataService {

    UserInfo findByUsername(String username);

    UserInfo findByEmail(String email);

    /** Stores a new user; the raw password in userInfo is hashed before it is saved. */
    void createUserProfile(UserInfo userInfo);

    void updateEncodedPassword(String username, String encodedPassword);
}
